package com.cinemamod.fabric.screen;

import com.cinemamod.fabric.block.ScreenBlock;
import com.cinemamod.fabric.buffer.FriendlyByteBufSerializable;
import com.cinemamod.fabric.cef.CefBrowserCinema;
import com.cinemamod.fabric.cef.CefUtil;
import com.cinemamod.fabric.video.Video;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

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
        this.video = video;
        closeBrowser();
        browser = CefUtil.createBrowser(video.getVideoInfo().getVideoService().getUrl(), this);
    }

    public void closeBrowser() {
        if (browser != null) {
            browser.close();
            browser = null;
        }
    }

    public Video getVideo() {
        return video;
    }

    public void setVideoVolume(float volume) {
        if (browser != null && video != null) {
            String js = video.getVideoInfo().getVideoService().getSetVolumeJs();
            if (js.contains("%d")) {
                js = String.format(Locale.US, js, Math.round(volume * 100f));
            } else if (js.contains("%f")) {
                js = String.format(Locale.US, js, volume);
            }
            browser.getMainFrame().executeJavaScript(js, browser.getURL(), 0);
        }
    }

    public void startVideo() {
        if (browser != null && video != null) {
            String startJs = video.getVideoInfo().getVideoService().getStartJs();
            if (startJs.contains("%s") && startJs.contains("%b")) {
                startJs = String.format(Locale.US, startJs, video.getVideoInfo().getId(), video.getVideoInfo().isLivestream());
            } else if (startJs.contains("%s")) {
                startJs = String.format(Locale.US, startJs, video.getVideoInfo().getId());
            }
            browser.getMainFrame().executeJavaScript(startJs, browser.getURL(), 0);

            if (!video.getVideoInfo().isLivestream()) {
                long millisSinceStart = System.currentTimeMillis() - video.getStartedAt();
                long secondsSinceStart = Math.max(0L, millisSinceStart / 1000L);
                if (secondsSinceStart < video.getVideoInfo().getDurationSeconds()) {
                    String seekJs = video.getVideoInfo().getVideoService().getSeekJs();
                    if (seekJs.contains("%d")) {
                        seekJs = String.format(Locale.US, seekJs, secondsSinceStart);
                    }
                    browser.getMainFrame().executeJavaScript(seekJs, browser.getURL(), 0);
                }
            }
        }
    }

    public void placeBlockIfLoaded() {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.level == null) {
            return;
        }
        int chunkX = x >> 4;
        int chunkZ = z >> 4;
        if (client.level.hasChunk(chunkX, chunkZ)) {
            client.level.setBlock(getPos(), ScreenBlock.SCREEN_BLOCK.defaultBlockState(), 3);
        }
    }

    public void unregister() {
        Minecraft client = Minecraft.getInstance();
        if (client != null && client.level != null) {
            BlockPos pos = getPos();
            if (client.level.getBlockState(pos).is(ScreenBlock.SCREEN_BLOCK)) {
                client.level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            }
        }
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
