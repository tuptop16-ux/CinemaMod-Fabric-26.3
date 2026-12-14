package com.cinemamod.fabric.screen;

import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.VideoSettings;
import com.cinemamod.fabric.buffer.FriendlyByteBufSerializable;
import com.cinemamod.fabric.cef.CefBrowserCinema;
import com.cinemamod.fabric.cef.CefUtil;
import com.cinemamod.fabric.util.NtpTimeSync;
import com.cinemamod.fabric.video.Video;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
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
    private transient boolean suspendedByRange;
    private transient boolean paused;
    private transient long pausedAtSeconds;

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

    public double getCenterX() {
        return x + 0.5;
    }

    public double getCenterY() {
        return y + height * 0.5;
    }

    public double getCenterZ() {
        return z + 0.5;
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

    public boolean isSuspendedByRange() {
        return suspendedByRange;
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
            Video v = video;
            closeBrowserInternal(false);
            loadVideo(v);
        }
    }

    public void loadVideo(Video video) {
        if (video == null || video.getVideoInfo() == null || video.getVideoInfo().getVideoService() == null) {
            return;
        }
        this.suspendedByRange = false;
        this.paused = false;
        this.pausedAtSeconds = 0L;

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

        closeBrowserInternal(false);
        this.video = video;
        this.browserLoaded = false;
        this.loadedServiceName = serviceName;

        String baseUrl = video.getVideoInfo().getVideoService().getUrl();
        int volPercent = Math.round(computeTargetVolume() * 100f);
        String separator = baseUrl.contains("?") ? "&" : "?";
        String urlWithVol = baseUrl + separator + "vol=" + volPercent;
        browser = CefUtil.createBrowser(urlWithVol, this);
    }

    /**
     * Suspends browser and kills audio immediately when player leaves chunk/distance range,
     * while remembering video metadata so walking back in range resumes smoothly if still playing.
     */
    public void suspendForRange() {
        if (browser != null) {
            closeBrowserInternal(false);
            if (this.video != null) {
                this.suspendedByRange = true;
            }
        }
    }

    public void resumeFromRangeIfValid() {
        if (!suspendedByRange || browser != null || video == null || video.getVideoInfo() == null) {
            return;
        }
        if (!video.getVideoInfo().isLivestream()) {
            long elapsedSec = (NtpTimeSync.nowMillis() - video.getStartedAt()) / 1000L;
            if (elapsedSec >= video.getVideoInfo().getDurationSeconds()) {
                // Video already ended while player was away
                this.video = null;
                this.suspendedByRange = false;
        this.paused = false;
        this.pausedAtSeconds = 0L;
                return;
            }
        }
        Video pending = this.video;
        this.suspendedByRange = false;
        this.paused = false;
        this.pausedAtSeconds = 0L;
        loadVideo(pending);
    }

    /**
     * Explicit unload (server unload_screen / disconnect / removal). Clears video state completely.
     */
    public void closeBrowser() {
        closeBrowserInternal(true);
    }

    private void closeBrowserInternal(boolean clearVideo) {
        if (browser != null) {
            browser.close();
            browser = null;
        }
        browserLoaded = false;
        loadedServiceName = null;
        if (clearVideo) {
            video = null;
            suspendedByRange = false;
            paused = false;
            pausedAtSeconds = 0L;
        }
    }

    public boolean isPaused() {
        return paused;
    }

    public long getElapsedSeconds() {
        if (video == null || video.getVideoInfo() == null) {
            return 0L;
        }
        if (video.getVideoInfo().isLivestream()) {
            return 0L;
        }
        long dur = Math.max(0L, video.getVideoInfo().getDurationSeconds());
        long raw = paused
                ? pausedAtSeconds
                : Math.max(0L, (NtpTimeSync.nowMillis() - video.getStartedAt()) / 1000L);
        return dur > 0 ? Math.min(raw, dur) : raw;
    }

    public void seekToSeconds(long targetSeconds) {
        if (video == null || video.getVideoInfo() == null || video.getVideoInfo().isLivestream()) {
            return;
        }
        long dur = Math.max(0L, video.getVideoInfo().getDurationSeconds());
        long clamped = Math.max(0L, dur > 0 ? Math.min(targetSeconds, dur) : targetSeconds);
        video.setStartedAt(NtpTimeSync.nowMillis() - clamped * 1000L);
        if (paused) {
            pausedAtSeconds = clamped;
        }
        if (browser != null) {
            CefFrame mainFrame = browser.getMainFrame();
            if (mainFrame != null) {
                String seekJs = video.getVideoInfo().getVideoService() != null
                        ? video.getVideoInfo().getVideoService().getSeekJs()
                        : null;
                StringBuilder sb = new StringBuilder("(function(){try{");
                if (seekJs != null && !seekJs.isBlank() && seekJs.contains("%d")) {
                    sb.append(String.format(Locale.US, seekJs, clamped));
                }
                sb.append("if(typeof player!=='undefined'&&player&&typeof player.seekTo==='function'){player.seekTo(")
                        .append(clamped).append(",true);}");
                sb.append("document.querySelectorAll('video,audio').forEach(function(m){try{m.currentTime=")
                        .append(clamped).append(";}catch(e){}});");
                sb.append("}catch(e){}})();");
                mainFrame.executeJavaScript(sb.toString(), browser.getURL(), 0);
            }
        }
    }

    public void seekRelativeSeconds(long deltaSeconds) {
        seekToSeconds(getElapsedSeconds() + deltaSeconds);
    }

    public boolean togglePaused() {
        setPaused(!paused);
        return paused;
    }

    public void setPaused(boolean shouldPause) {
        if (video == null || video.getVideoInfo() == null) {
            return;
        }
        if (shouldPause) {
            pausedAtSeconds = getElapsedSeconds();
            paused = true;
            if (browser != null) {
                CefFrame mainFrame = browser.getMainFrame();
                if (mainFrame != null) {
                    String js = "(function(){try{"
                            + "if(typeof player!=='undefined'&&player&&typeof player.pauseVideo==='function'){player.pauseVideo();}"
                            + "document.querySelectorAll('video,audio').forEach(function(m){try{m.pause();}catch(e){}});"
                            + "}catch(e){}})();";
                    mainFrame.executeJavaScript(js, browser.getURL(), 0);
                }
            }
        } else {
            long resumeSec = pausedAtSeconds;
            paused = false;
            if (!video.getVideoInfo().isLivestream()) {
                video.setStartedAt(NtpTimeSync.nowMillis() - resumeSec * 1000L);
            }
            if (browser != null) {
                CefFrame mainFrame = browser.getMainFrame();
                if (mainFrame != null) {
                    String js = "(function(){try{"
                            + "if(typeof player!=='undefined'&&player&&typeof player.playVideo==='function'){player.playVideo();}"
                            + "document.querySelectorAll('video,audio').forEach(function(m){try{m.play();}catch(e){}});"
                            + "}catch(e){}})();";
                    mainFrame.executeJavaScript(js, browser.getURL(), 0);
                }
            }
        }
    }

    public Video getVideo() {
        return video;
    }

    public void setVideoVolume(float volume) {
        if (browser != null && video != null) {
            float clamped = Math.max(0.0f, Math.min(1.0f, volume));
            browser.setAudioMuted(clamped <= 0.001f);
            CefFrame mainFrame = browser.getMainFrame();
            if (mainFrame == null) {
                return;
            }
            String js = video.getVideoInfo().getVideoService().getSetVolumeJs();
            if (js == null || js.isBlank()) {
                return;
            }
            if (js.contains("%d")) {
                js = String.format(Locale.US, js, Math.round(clamped * 100f));
            } else if (js.contains("%f")) {
                js = String.format(Locale.US, js, clamped);
            }
            // Generation-guarded retry wrapper so early calls before player init are never lost
            String wrapped = "(function(){window.__thVolGen=(window.__thVolGen||0)+1;var g=window.__thVolGen;var t=0;"
                    + "var f=function(){if(g!==window.__thVolGen)return;try{" + js
                    + "}catch(e){if(t++<25)setTimeout(f,200);}};f();})();";
            mainFrame.executeJavaScript(wrapped, browser.getURL(), 0);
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
            if (startJs != null && !startJs.isBlank()) {
                if (startJs.contains("%s") && startJs.contains("%b")) {
                    startJs = String.format(Locale.US, startJs, safeId, video.getVideoInfo().isLivestream());
                } else if (startJs.contains("%s")) {
                    startJs = String.format(Locale.US, startJs, safeId);
                }
                String wrappedStart = "(function(){var t=0;var f=function(){try{" + startJs
                        + "}catch(e){if(t++<25)setTimeout(f,200);}};f();})();";
                mainFrame.executeJavaScript(wrappedStart, browser.getURL(), 0);
            }

            if (!video.getVideoInfo().isLivestream()) {
                long millisSinceStart = NtpTimeSync.nowMillis() - video.getStartedAt();
                long secondsSinceStart = Math.max(0L, millisSinceStart / 1000L);
                if (secondsSinceStart < video.getVideoInfo().getDurationSeconds()) {
                    String seekJs = video.getVideoInfo().getVideoService().getSeekJs();
                    if (seekJs != null && !seekJs.isBlank()) {
                        if (seekJs.contains("%d")) {
                            seekJs = String.format(Locale.US, seekJs, secondsSinceStart);
                        }
                        String wrappedSeek = "(function(){var t=0;var f=function(){try{" + seekJs
                                + "}catch(e){if(t++<25)setTimeout(f,200);}};f();})();";
                        mainFrame.executeJavaScript(wrappedSeek, browser.getURL(), 0);
                    }
                }
            }

            CinemaModClient modClient = CinemaModClient.getInstance();
            if (modClient != null && modClient.getVideoSettings() != null && modClient.getVideoSettings().isSubtitlesEnabled()) {
                applySubtitles(true, true);
            }
        }
    }

    public void applySubtitles(boolean enabled) {
        applySubtitles(enabled, false);
    }

    private void applySubtitles(boolean enabled, boolean delayed) {
        if (browser == null || video == null || video.getVideoInfo() == null || video.getVideoInfo().getVideoService() == null) {
            return;
        }
        String serviceName = video.getVideoInfo().getVideoService().getName();
        if (serviceName == null || !serviceName.equalsIgnoreCase("YOUTUBE")) {
            return;
        }
        CefFrame mainFrame = browser.getMainFrame();
        if (mainFrame == null) {
            return;
        }
        CinemaModClient modClient = CinemaModClient.getInstance();
        VideoSettings settings = modClient != null ? modClient.getVideoSettings() : null;
        String lang = settings != null ? settings.getBrowserLanguage() : "ko-KR";
        String langCode = lang.contains("-") ? lang.substring(0, lang.indexOf('-')) : lang;
        String safeLang = escapeJsSingleQuoted(langCode.toLowerCase(Locale.ROOT));

        String body;
        if (enabled) {
            body = "if(typeof player!=='undefined'&&player&&player.loadModule){"
                    + "player.loadModule('captions');"
                    + "player.setOption('captions','track',{'languageCode':'" + safeLang + "'});"
                    + "}";
        } else {
            body = "if(typeof player!=='undefined'&&player&&player.unloadModule){"
                    + "player.unloadModule('captions');"
                    + "}";
        }
        String js = delayed
                ? "setTimeout(function(){" + body + "}, 1000);"
                : "(function(){try{" + body + "}catch(e){}})();";
        mainFrame.executeJavaScript(js, browser.getURL(), 0);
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
