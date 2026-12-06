package com.cinemamod.fabric.screen;

import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.block.ScreenBlock;
import com.cinemamod.fabric.buffer.FriendlyByteBufSerializable;
import com.cinemamod.fabric.cef.CefBrowserCinema;
import com.cinemamod.fabric.cef.CefUtil;
import com.cinemamod.fabric.video.Video;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.Blocks;
import org.cef.browser.CefFrame;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

public class Screen implements FriendlyByteBufSerializable<Screen> {

    private int x;
    private int y;
    private int z;
    private String facing;
    private float width;
    private float height;
    private boolean visible;
    private boolean muted;

    private transient List<PreviewScreen> previewScreens;
    private transient CefBrowserCinema browser;
    private transient Video video;
    private transient BlockPos blockPos;
    private transient String loadedServiceName;
    private transient boolean browserLoaded;

    public Screen(int x, int y, int z, String facing, int width, int height, boolean visible, boolean muted) {
        this();
        this.x = x;
        this.y = y;
        this.z = z;
        this.facing = facing;
        this.width = width;
        this.height = height;
        this.visible = visible;
        this.muted = muted;
    }

    public Screen() {
        previewScreens = new ArrayList<>();
    }

    public int getX() {
        return x;
    }

    public int getY() {
        return y;
    }

    public int getZ() {
        return z;
    }

    public BlockPos getPos() {
        if (blockPos == null) {
            blockPos = new BlockPos(x, y, z);
        }
        return blockPos;
    }

    public BlockPos getBlockPos() {
        return getPos();
    }

    public String getFacing() {
        return facing;
    }

    public float getWidth() {
        return width;
    }

    public float getHeight() {
        return height;
    }

    public boolean isVisible() {
        return visible;
    }

    public boolean isMuted() {
        return muted;
    }

    public void setMuted(boolean muted) {
        this.muted = muted;
    }

    public void markBrowserLoaded(boolean loaded) {
        this.browserLoaded = loaded;
    }

    private float computeTargetVolume() {
        CinemaModClient modClient = CinemaModClient.getInstance();
        if (modClient == null || modClient.getVideoSettings() == null) {
            return muted ? 0f : 0.5f;
        }
        Minecraft mc = Minecraft.getInstance();
        boolean unfocusedMuted = modClient.getVideoSettings().isMuteWhenAltTabbed()
                && mc != null && !mc.isWindowActive();
        return (muted || unfocusedMuted) ? 0f : modClient.getVideoSettings().getVolume();
    }

    public void applySavedVolume() {
        setVideoVolume(computeTargetVolume());
    }

    public void updateFrom(Screen incoming) {
        if (incoming == null) {
            return;
        }
        boolean muteChanged = this.muted != incoming.muted;
        this.muted = incoming.muted;
        if (muteChanged && hasBrowser()) {
            applySavedVolume();
        }
    }

    public List<PreviewScreen> getPreviewScreens() {
        return previewScreens;
    }

    public void addPreviewScreen(PreviewScreen previewScreen) {
        previewScreens.add(previewScreen);
    }

    public CefBrowserCinema getBrowser() {
        return browser;
    }

    public boolean hasBrowser() {
        return browser != null;
    }

    public void reload() {
        if (video != null) {
            loadVideo(video);
        }
    }

    public void loadVideo(Video video) {
        if (video == null || video.getVideoInfo() == null || video.getVideoInfo().getVideoService() == null) {
            return;
        }
        String serviceName = video.getVideoInfo().getVideoService().getName();
        if (this.video != null && browser != null
                && Objects.equals(this.video.getVideoInfo().getId(), video.getVideoInfo().getId())
                && Math.abs(this.video.getStartedAt() - video.getStartedAt()) <= 2000L) {
            this.video = video;
            if (browserLoaded) {
                applySavedVolume();
            }
            return;
        }
        if (browser != null && browserLoaded && Objects.equals(serviceName, loadedServiceName)) {
            this.video = video;
            applySavedVolume();
            startVideo();
            applySavedVolume();
            return;
        }

        closeBrowser();
        this.video = video;
        this.browserLoaded = false;
        this.loadedServiceName = serviceName;

        String baseUrl = video.getVideoInfo().getVideoService().getUrl();
        int volPercent = Math.round(computeTargetVolume() * 100f);
        String separator = baseUrl.contains("?") ? "&" : "?";
        String urlWithVol = baseUrl + separator + "vol=" + volPercent;
        browser = CefUtil.createBrowser(urlWithVol, this);
    }

    public void closeBrowser() {
        if (browser != null) {
            browser.close();
            browser = null;
        }
        browserLoaded = false;
        loadedServiceName = null;
    }

    public Video getVideo() {
        return video;
    }

    public void setVideoVolume(float volume) {
        if (browser != null && video != null) {
            CefFrame mainFrame = browser.getMainFrame();
            if (mainFrame == null) {
                return;
            }
            String js = video.getVideoInfo().getVideoService().getSetVolumeJs();
            if (js.contains("%d")) {
                js = String.format(Locale.US, js, Math.round(volume * 100f));
            } else if (js.contains("%f")) {
                js = String.format(Locale.US, js, volume);
            }
            mainFrame.executeJavaScript(js, browser.getURL(), 0);
        }
    }

    public void startVideo() {
        if (browser != null && video != null) {
            CefFrame mainFrame = browser.getMainFrame();
            if (mainFrame == null) {
                return;
            }
            String safeId = escapeJsSingleQuoted(video.getVideoInfo().getId());
            String startJs = video.getVideoInfo().getVideoService().getStartJs();
            if (startJs.contains("%s") && startJs.contains("%b")) {
                startJs = String.format(Locale.US, startJs, safeId, video.getVideoInfo().isLivestream());
            } else if (startJs.contains("%s")) {
                startJs = String.format(Locale.US, startJs, safeId);
            }
            mainFrame.executeJavaScript(startJs, browser.getURL(), 0);

            if (!video.getVideoInfo().isLivestream()) {
                long millisSinceStart = System.currentTimeMillis() - video.getStartedAt();
                long secondsSinceStart = Math.max(0L, millisSinceStart / 1000L);
                if (secondsSinceStart < video.getVideoInfo().getDurationSeconds()) {
                    String seekJs = video.getVideoInfo().getVideoService().getSeekJs();
                    if (seekJs.contains("%d")) {
                        seekJs = String.format(Locale.US, seekJs, secondsSinceStart);
                    }
                    mainFrame.executeJavaScript(seekJs, browser.getURL(), 0);
                }
            }
        }
    }

    private static String escapeJsSingleQuoted(String raw) {
        if (raw == null) return "";
        return raw.replace("\\", "\\\\")
                .replace("'", "\\'")
                .replace("\r", "")
                .replace("\n", "");
    }

    public void placeBlockIfLoaded() {
        // Rendered directly via WorldScreenRenderer without overwriting world blocks
    }

    public void unregister() {
        // Rendered directly via WorldScreenRenderer without overwriting world blocks
    }

    @Override
    public Screen fromBytes(FriendlyByteBuf buf) {
        x = buf.readInt();
        y = buf.readInt();
        z = buf.readInt();
        facing = buf.readUtf(32767);
        width = buf.readFloat();
        height = buf.readFloat();
        visible = buf.readBoolean();
        muted = buf.readBoolean();
        blockPos = new BlockPos(x, y, z);
        return this;
    }

    @Override
    public void toBytes(FriendlyByteBuf buf) {
        throw new UnsupportedOperationException("Not implemented on client");
    }

}
