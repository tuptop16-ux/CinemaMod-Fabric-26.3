package com.cinemamod.fabric.screen;

import com.cinemamod.fabric.CinemaMod;
import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.VideoSettings;
import com.cinemamod.fabric.buffer.FriendlyByteBufSerializable;
import com.cinemamod.fabric.cef.CefBrowserCinema;
import com.cinemamod.fabric.cef.CefUtil;
import com.cinemamod.fabric.gui.CinemaUiManager;
import com.cinemamod.fabric.service.VideoService;
import com.cinemamod.fabric.util.NtpTimeSync;
import com.cinemamod.fabric.video.Video;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import org.cef.browser.CefFrame;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

public class Screen implements FriendlyByteBufSerializable<Screen> {

    public enum PlaybackState {
        IDLE,
        LOADING,
        PLAYING,
        BUFFERING,
        PAUSED,
        SOFT_SUSPENDED,
        RECOVERING,
        ERROR
    }

    private static final long[] RECOVERY_BACKOFF_MS = {2000L, 5000L, 10000L};
    private static final int BACKGROUND_LOW_FPS = 5;

    private int x;
    private int y;
    private int z;
    private String facing;
    private float width;
    private float height;
    private boolean visible;
    private boolean muted;

    private transient List<PreviewScreen> previewScreens;
    private transient volatile CefBrowserCinema browser;
    private transient volatile Video video;
    private transient volatile BlockPos blockPos;
    private transient volatile String loadedServiceName;
    private transient volatile boolean browserLoaded;
    private transient volatile boolean suspendedByRange;
    private transient volatile boolean softSuspended;
    private transient volatile boolean paused;
    private transient volatile long pausedAtSeconds;
    private transient volatile PlaybackState playbackState = PlaybackState.IDLE;
    private transient volatile String lastErrorMessage = "";
    private transient volatile int recoveryAttempts;
    private transient volatile long nextRetryAtMs;
    private transient volatile long loadStartedAtMs;
    private transient volatile long lastActiveAccessMs;
    private transient volatile boolean rendererTerminated;
    private transient volatile float lastAppliedVolume = -1f;
    private transient volatile float lastDistanceFactor = 1.0f;
    private transient volatile boolean jsReloadRetryDone;
    private transient volatile long jsRetryGraceUntilMs;
    private transient volatile long lastTelemetryAtMs;
    private transient volatile String lastTelemetryState = "";

    private static final String RESET_GUARD_STATE_JS =
            "(function(){"
                    + "window.__cinemaInitialSeekDone=false;"
                    + "window.__cinemaPendingSeek=null;"
                    + "window.__cinemaLastSeekMs=0;"
                    + "window.__cinemaPaused=false;"
                    + "window.__cinemaLastPlayMs=0;"
                    + "window.__cinemaBufferingEndedMs=0;"
                    + "})();";

    private static final String PLAYBACK_GUARD_JS =
            "(function(){"
                    + "if(window.__cinemaGuardInstalled)return;"
                    + "window.__cinemaGuardInstalled=true;"
                    + "window.__cinemaUserSeek=false;"
                    + "window.__cinemaPaused=Boolean(window.__cinemaPaused);"
                    + "window.__cinemaInitialSeekDone=Boolean(window.__cinemaInitialSeekDone);"
                    + "window.__cinemaLastSeekMs=window.__cinemaLastSeekMs||0;"
                    + "window.__cinemaLastPlayMs=window.__cinemaLastPlayMs||0;"
                    + "window.__cinemaBufferingEndedMs=window.__cinemaBufferingEndedMs||0;"
                    + "if(typeof window.__cinemaPendingSeek==='undefined')window.__cinemaPendingSeek=null;"
                    + "var wrapPlayer=function(){"
                    + "if(typeof player==='undefined'||!player)return false;"
                    + "if(player.__cinemaWrapped)return true;"
                    + "if(typeof player.seekTo!=='function')return false;"
                    + "player.__cinemaWrapped=true;"
                    + "var origSeekTo=player.seekTo.bind(player);"
                    + "var origPlayVideo=typeof player.playVideo==='function'?player.playVideo.bind(player):null;"
                    + "var origLoadVideoById=typeof player.loadVideoById==='function'?player.loadVideoById.bind(player):null;"
                    + "var lastState=-1;"
                    + "var tryApplyInitial=function(){"
                    + "if(window.__cinemaInitialSeekDone)return;"
                    + "try{"
                    + "var st=typeof player.getPlayerState==='function'?player.getPlayerState():-1;"
                    + "if(st===1){"
                    + "window.__cinemaInitialSeekDone=true;"
                    + "var pending=window.__cinemaPendingSeek;"
                    + "window.__cinemaPendingSeek=null;"
                    + "if(typeof pending==='number'&&!isNaN(pending)){"
                    + "var cur=typeof player.getCurrentTime==='function'?player.getCurrentTime():0;"
                    + "if(Math.abs(cur-pending)>2.0){"
                    + "window.__cinemaLastSeekMs=Date.now();"
                    + "origSeekTo(pending,true);"
                    + "}"
                    + "}"
                    + "}"
                    + "}catch(e){}"
                    + "};"
                    + "var onPlayerState=function(evt){"
                    + "var nextState=(evt&&typeof evt.data==='number')?evt.data:(typeof player.getPlayerState==='function'?player.getPlayerState():-1);"
                    + "if(lastState===3&&nextState!==3){"
                    + "window.__cinemaBufferingEndedMs=Date.now();"
                    + "}"
                    + "lastState=nextState;"
                    + "tryApplyInitial();"
                    + "};"
                    + "if(typeof player.addEventListener==='function'){"
                    + "try{player.addEventListener('onStateChange',onPlayerState);}catch(e){}"
                    + "}"
                    + "if(origLoadVideoById){"
                    + "player.loadVideoById=function(){"
                    + "window.__cinemaInitialSeekDone=false;"
                    + "window.__cinemaLastSeekMs=0;"
                    + "window.__cinemaLastPlayMs=0;"
                    + "window.__cinemaBufferingEndedMs=Date.now();"
                    + "lastState=-1;"
                    + "return origLoadVideoById.apply(player,arguments);"
                    + "};"
                    + "}"
                    + "if(origPlayVideo){"
                    + "player.playVideo=function(){"
                    + "if(window.__cinemaPaused)return;"
                    + "var st=typeof player.getPlayerState==='function'?player.getPlayerState():-1;"
                    + "if(st===1||st===3)return;"
                    + "var now=Date.now();"
                    + "if(now-window.__cinemaLastPlayMs<1000)return;"
                    + "window.__cinemaLastPlayMs=now;"
                    + "tryApplyInitial();"
                    + "return origPlayVideo();"
                    + "};"
                    + "}"
                    + "player.seekTo=function(sec,allowSeekAhead){"
                    + "if(window.__cinemaUserSeek){"
                    + "window.__cinemaInitialSeekDone=true;"
                    + "window.__cinemaPendingSeek=null;"
                    + "window.__cinemaLastSeekMs=Date.now();"
                    + "return origSeekTo(sec,allowSeekAhead!==false);"
                    + "}"
                    + "try{"
                    + "var st=typeof player.getPlayerState==='function'?player.getPlayerState():-1;"
                    + "if(!window.__cinemaInitialSeekDone){"
                    + "if(st!==1){"
                    + "window.__cinemaPendingSeek=Number(sec);"
                    + "return;"
                    + "}"
                    + "window.__cinemaInitialSeekDone=true;"
                    + "window.__cinemaPendingSeek=null;"
                    + "window.__cinemaLastSeekMs=Date.now();"
                    + "return origSeekTo(sec,allowSeekAhead!==false);"
                    + "}"
                    + "if(st!==1)return;"
                    + "var now=Date.now();"
                    + "if(window.__cinemaBufferingEndedMs>0&&(now-window.__cinemaBufferingEndedMs)<3000)return;"
                    + "if(now-window.__cinemaLastSeekMs<4000)return;"
                    + "var cur=typeof player.getCurrentTime==='function'?player.getCurrentTime():0;"
                    + "if(Math.abs(cur-Number(sec))<=5.0)return;"
                    + "window.__cinemaLastSeekMs=now;"
                    + "return origSeekTo(sec,allowSeekAhead!==false);"
                    + "}catch(e){return origSeekTo(sec,allowSeekAhead!==false);}"
                    + "};"
                    + "return true;"
                    + "};"
                    + "var attempts=0;"
                    + "var poll=function(){"
                    + "if(wrapPlayer())return;"
                    + "if(attempts++<150)setTimeout(poll,100);"
                    + "};"
                    + "poll();"
                    + "})();";

    private static final String PLAYBACK_CONTROLLER_JS =
            "(function(){"
                    + "window.__cinemaLoadGen=(window.__cinemaLoadGen||0)+1;"
                    + "var gen=window.__cinemaLoadGen;"
                    + "window.__cinemaInitialSeekDone=false;"
                    + "window.__cinemaPendingSeek=__PENDING_SEEK__;"
                    + "window.__cinemaPaused=false;"
                    + "window.__cinemaStallNudged=false;"
                    + "if(window.__cinemaStallTimer){clearTimeout(window.__cinemaStallTimer);window.__cinemaStallTimer=null;}"
                    + "var emit=function(obj){try{console.log('[CINEMA_STATE]'+JSON.stringify(obj));}catch(e){}};"
                    + "var isStale=function(){return gen!==window.__cinemaLoadGen;};"
                    + "var findVideoEl=function(){"
                    + "var el=document.getElementById('player');"
                    + "if(el&&el.tagName==='VIDEO')return el;"
                    + "return document.querySelector('video');"
                    + "};"
                    + "var isYtPlayer=function(){"
                    + "return typeof player!=='undefined'&&player&&typeof player.getPlayerState==='function';"
                    + "};"
                    + "var applyInitialSeek=function(){"
                    + "if(isStale()||window.__cinemaInitialSeekDone)return;"
                    + "var target=window.__cinemaPendingSeek;"
                    + "if(typeof target!=='number'||!isFinite(target)||target<=2){"
                    + "window.__cinemaInitialSeekDone=true;window.__cinemaPendingSeek=null;return;"
                    + "}"
                    + "var v=findVideoEl();"
                    + "if(v){"
                    + "try{"
                    + "if(v.readyState>=1||(isFinite(v.duration)&&v.duration>0)){"
                    + "window.__cinemaInitialSeekDone=true;window.__cinemaPendingSeek=null;"
                    + "if(Math.abs((v.currentTime||0)-target)>2.0){v.currentTime=target;}"
                    + "return;"
                    + "}"
                    + "}catch(e){}"
                    + "}"
                    + "if(isYtPlayer()){"
                    + "try{"
                    + "var st=player.getPlayerState();"
                    + "if(st===1){"
                    + "window.__cinemaInitialSeekDone=true;window.__cinemaPendingSeek=null;"
                    + "var cur=typeof player.getCurrentTime==='function'?player.getCurrentTime():0;"
                    + "if(Math.abs(cur-target)>2.0&&typeof player.seekTo==='function'){"
                    + "window.__cinemaUserSeek=true;"
                    + "try{player.seekTo(target,true);}finally{window.__cinemaUserSeek=false;}"
                    + "}"
                    + "}"
                    + "}catch(e){}"
                    + "}"
                    + "};"
                    + "var attachTelemetry=function(){"
                    + "var v=findVideoEl();"
                    + "if(v&&!v.__cinemaTelemetryAttached){"
                    + "v.__cinemaTelemetryAttached=true;"
                    + "window.__cinemaTelemetryAttached=true;"
                    + "var clearStall=function(){"
                    + "if(window.__cinemaStallTimer){clearTimeout(window.__cinemaStallTimer);window.__cinemaStallTimer=null;}"
                    + "window.__cinemaStallNudged=false;"
                    + "};"
                    + "v.addEventListener('loadedmetadata',function(){applyInitialSeek();});"
                    + "v.addEventListener('playing',function(){clearStall();applyInitialSeek();emit({state:'playing'});});"
                    + "v.addEventListener('pause',function(){clearStall();if(!v.ended)emit({state:'paused'});});"
                    + "var onBuffer=function(){"
                    + "if(v.paused||v.ended)return;"
                    + "emit({state:'buffering'});"
                    + "if(window.__cinemaStallTimer)return;"
                    + "var bufGen=window.__cinemaLoadGen;"
                    + "window.__cinemaStallTimer=setTimeout(function(){"
                    + "window.__cinemaStallTimer=null;"
                    + "if(bufGen!==window.__cinemaLoadGen||v.paused||v.ended)return;"
                    + "if(!window.__cinemaStallNudged){"
                    + "window.__cinemaStallNudged=true;"
                    + "try{"
                    + "if(isFinite(v.currentTime))v.currentTime=v.currentTime+0.01;"
                    + "var p=v.play();"
                    + "if(p&&typeof p.catch==='function'){p.catch(function(){emit({state:'stalled'});});}"
                    + "setTimeout(function(){"
                    + "if(bufGen===window.__cinemaLoadGen&&!v.paused&&!v.ended&&v.readyState<3){emit({state:'stalled'});}"
                    + "},4000);"
                    + "}catch(e){emit({state:'stalled'});}"
                    + "}else{emit({state:'stalled'});}"
                    + "},8000);"
                    + "};"
                    + "v.addEventListener('waiting',onBuffer);"
                    + "v.addEventListener('stalled',onBuffer);"
                    + "v.addEventListener('error',function(){clearStall();emit({state:'error',detail:'media_error'});});"
                    + "v.addEventListener('ended',function(){"
                    + "clearStall();"
                    + "if(isFinite(v.duration)&&v.duration>10&&v.currentTime<v.duration-3){"
                    + "emit({state:'premature_ended',t:v.currentTime});"
                    + "}"
                    + "});"
                    + "}"
                    + "if(isYtPlayer()&&!player.__cinemaTelemetryAttached){"
                    + "player.__cinemaTelemetryAttached=true;"
                    + "window.__cinemaTelemetryAttached=true;"
                    + "if(typeof player.addEventListener==='function'){"
                    + "try{"
                    + "player.addEventListener('onStateChange',function(e){"
                    + "var d=e&&typeof e.data==='number'?e.data:-1;"
                    + "if(d===1){applyInitialSeek();emit({state:'playing'});}"
                    + "else if(d===3){emit({state:'buffering'});}"
                    + "else if(d===2){emit({state:'paused'});}"
                    + "});"
                    + "player.addEventListener('onError',function(e){"
                    + "var code=e&&typeof e.data!=='undefined'?e.data:'unknown';"
                    + "emit({state:'error',detail:'yt_err_'+code});"
                    + "});"
                    + "}catch(e){}"
                    + "}"
                    + "}"
                    + "};"
                    + "var startAttempts=0;"
                    + "var pollAttach=0;"
                    + "var pollForPlayer=function(){"
                    + "if(isStale())return;"
                    + "attachTelemetry();"
                    + "applyInitialSeek();"
                    + "if((!findVideoEl()&&!isYtPlayer())&&pollAttach++<40){setTimeout(pollForPlayer,250);}"
                    + "};"
                    + "var runStart=function(){"
                    + "if(isStale())return;"
                    + "attachTelemetry();"
                    + "try{"
                    + "if(!(__READY_EXPR__)){"
                    + "if(startAttempts++<75){setTimeout(runStart,200);}"
                    + "else{emit({state:'error',detail:'player_init_timeout'});}"
                    + "return;"
                    + "}"
                    + "__START_JS__;"
                    + "setTimeout(pollForPlayer,50);"
                    + "setTimeout(function(){if(!isStale()){attachTelemetry();applyInitialSeek();}},400);"
                    + "}catch(e){"
                    + "if(startAttempts++<75){setTimeout(runStart,200);}"
                    + "else{emit({state:'error',detail:'start_js_error'});}"
                    + "}"
                    + "};"
                    + "runStart();"
                    + "})();";

    public Screen(int x, int y, int z, String facing, int width, int height, boolean visible, boolean muted) {
        this(x, y, z, facing, (float) width, (float) height, visible, muted);
    }

    public Screen(int x, int y, int z, String facing, float width, float height, boolean visible, boolean muted) {
        this();
        this.x = x;
        this.y = y;
        this.z = z;
        this.facing = facing;
        this.width = width;
        this.height = height;
        this.visible = visible;
        this.muted = muted;
        this.blockPos = new BlockPos(x, y, z);
    }

    public Screen() {
        previewScreens = new ArrayList<>();
        playbackState = PlaybackState.IDLE;
        lastErrorMessage = "";
        lastAppliedVolume = -1f;
        lastDistanceFactor = 1.0f;
        lastTelemetryState = "";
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
        String f = facing != null ? facing : "SOUTH";
        return switch (f) {
            case "NORTH" -> x + 1.0 - width * 0.5;
            case "WEST", "EAST" -> x + 0.5;
            default -> x + width * 0.5;
        };
    }

    public double getCenterY() {
        return y + 1.0 - height * 0.5;
    }

    public double getCenterZ() {
        String f = facing != null ? facing : "SOUTH";
        return switch (f) {
            case "WEST" -> z + width * 0.5;
            case "EAST" -> z + 1.0 - width * 0.5;
            default -> z + 0.5;
        };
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

    public PlaybackState getPlaybackState() {
        PlaybackState state = playbackState;
        return state != null ? state : PlaybackState.IDLE;
    }

    public String getLastErrorMessage() {
        String msg = lastErrorMessage;
        return msg != null ? msg : "";
    }

    public int getRecoveryAttempts() {
        return recoveryAttempts;
    }

    public boolean isSoftSuspended() {
        return softSuspended;
    }

    public long getLastActiveAccessMs() {
        return lastActiveAccessMs;
    }

    public boolean isRendererTerminated() {
        return rendererTerminated;
    }

    public float getLastAppliedVolume() {
        return lastAppliedVolume;
    }

    public float getLastDistanceFactor() {
        return lastDistanceFactor;
    }

    private int getConfiguredRefreshRate() {
        CinemaModClient modClient = CinemaModClient.getInstance();
        if (modClient != null && modClient.getVideoSettings() != null) {
            return modClient.getVideoSettings().getBrowserRefreshRate();
        }
        return 30;
    }

    public float computeEffectiveVolume(boolean windowFocused, double distance, int maxDist) {
        CinemaModClient modClient = CinemaModClient.getInstance();
        VideoSettings settings = modClient != null ? modClient.getVideoSettings() : null;
        boolean globalQuickMute = modClient != null
                && modClient.getScreenManager() != null
                && modClient.getScreenManager().isQuickMuted();

        float baseVolume = settings != null ? settings.getVolume() : 0.5f;
        String outOfRangeMode = settings != null ? settings.getOutOfRangeMode() : "mute_keep";
        String unfocusedMode = settings != null ? settings.getUnfocusedAudioMode() : "keep";
        float unfocusedScale = settings != null ? settings.getUnfocusedVolumeScale() : 0.35f;
        boolean distAtten = settings != null && settings.isDistanceAudioAttenuation();

        double distFactor = computeDistanceAttenuationFactor(distAtten, distance, maxDist);
        this.lastDistanceFactor = (float) distFactor;

        return computeEffectiveVolume(
                baseVolume,
                muted || globalQuickMute,
                softSuspended,
                outOfRangeMode,
                windowFocused,
                unfocusedMode,
                unfocusedScale,
                distAtten,
                distance,
                maxDist
        );
    }

    public static double computeDistanceAttenuationFactor(boolean distanceAttenuation, double distance, int maxDist) {
        if (!distanceAttenuation || maxDist <= 0 || distance < 0.0 || Double.isNaN(distance)) {
            return 1.0;
        }
        double ratio = Math.min(1.0, distance / (double) maxDist);
        return Math.max(0.0, 1.0 - Math.pow(ratio, 1.5));
    }

    public static float computeEffectiveVolume(
            float baseVolume,
            boolean screenMuted,
            boolean softSuspended,
            String outOfRangeMode,
            boolean windowFocused,
            String unfocusedAudioMode,
            float unfocusedVolumeScale,
            boolean distanceAttenuation,
            double distance,
            int maxDist
    ) {
        if (screenMuted) {
            return 0.0f;
        }
        if (softSuspended && !"keep".equalsIgnoreCase(outOfRangeMode)) {
            return 0.0f;
        }

        float focusFactor = 1.0f;
        if (!windowFocused) {
            String mode = unfocusedAudioMode != null ? unfocusedAudioMode.toLowerCase(Locale.ROOT) : "keep";
            focusFactor = switch (mode) {
                case "mute" -> 0.0f;
                case "attenuate" -> Math.max(0.0f, Math.min(1.0f, unfocusedVolumeScale));
                default -> 1.0f;
            };
        }

        double distFactor = computeDistanceAttenuationFactor(distanceAttenuation, distance, maxDist);
        float raw = (float) (Math.max(0.0f, Math.min(1.0f, baseVolume)) * focusFactor * distFactor);
        return Math.max(0.0f, Math.min(1.0f, raw));
    }

    public void applySavedVolume() {
        Minecraft mc = Minecraft.getInstance();
        boolean windowFocused = mc == null || mc.isWindowActive();
        CinemaModClient modClient = CinemaModClient.getInstance();
        VideoSettings settings = modClient != null ? modClient.getVideoSettings() : null;
        int maxDist = settings != null ? settings.getMaxAudioDistance() : 64;
        double distance = -1.0;
        if (mc != null && mc.player != null) {
            double dx = mc.player.getX() - getCenterX();
            double dy = mc.player.getY() - getCenterY();
            double dz = mc.player.getZ() - getCenterZ();
            distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
        applySavedVolume(windowFocused, distance, maxDist);
    }

    public void applySavedVolume(boolean windowFocused, double distance, int maxDist) {
        float target = computeEffectiveVolume(windowFocused, distance, maxDist);
        float prev = lastAppliedVolume;
        boolean muteBoundary = (prev <= 0.001f && target > 0.001f) || (prev > 0.001f && target <= 0.001f);
        if (prev < 0.0f || muteBoundary || Math.abs(target - prev) >= 0.02f) {
            setVideoVolume(target);
        }
    }

    public void updateWindowFocusState(boolean focused, double distance, int maxDist) {
        if (browser != null) {
            CinemaModClient modClient = CinemaModClient.getInstance();
            VideoSettings settings = modClient != null ? modClient.getVideoSettings() : null;
            boolean bgLowFps = settings == null || (settings.isBackgroundPlayback() && settings.isBackgroundLowFpsMode());
            if (!focused && !softSuspended && bgLowFps) {
                browser.setWindowlessFrameRate(BACKGROUND_LOW_FPS);
            } else if (focused && !softSuspended) {
                browser.setWindowlessFrameRate(getConfiguredRefreshRate());
            }
        }
        applySavedVolume(focused, distance, maxDist);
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
        reloadInternal(true);
    }

    private void reloadInternal(boolean resetAttempts) {
        if (video == null) {
            return;
        }
        Video v = video;
        if (resetAttempts) {
            recoveryAttempts = 0;
            lastErrorMessage = "";
            nextRetryAtMs = 0L;
        }
        jsReloadRetryDone = false;
        jsRetryGraceUntilMs = 0L;
        closeBrowserInternal(false);
        loadVideoInternal(v, resetAttempts);
    }

    public void replaceVideoMetadata(Video updated) {
        if (updated != null && updated.getVideoInfo() != null) {
            this.video = updated;
            if (updated.getVideoInfo().getVideoService() != null) {
                this.loadedServiceName = updated.getVideoInfo().getVideoService().getName();
            }
        }
    }

    public boolean isBrowserOnExpectedServiceUrl(VideoService service) {
        if (browser == null || service == null || service.getUrl() == null || service.getUrl().isBlank()) {
            return false;
        }
        String currentUrl = browser.getURL();
        if (currentUrl == null || currentUrl.isBlank()) {
            return false;
        }
        String lower = currentUrl.toLowerCase(Locale.ROOT);
        if (lower.startsWith("about:blank") || lower.startsWith("chrome-error://") || lower.startsWith("data:")) {
            return false;
        }
        try {
            URI expected = URI.create(service.getUrl());
            URI actual = URI.create(currentUrl);
            String expHost = expected.getHost();
            String actHost = actual.getHost();
            if (expHost == null || actHost == null || !expHost.equalsIgnoreCase(actHost)) {
                return false;
            }
            String expPath = expected.getPath() != null ? expected.getPath() : "";
            String actPath = actual.getPath() != null ? actual.getPath() : "";
            return actPath.equals(expPath) || actPath.startsWith(expPath);
        } catch (Exception e) {
            return false;
        }
    }

    public void loadVideo(Video video) {
        loadVideoInternal(video, true);
    }

    private void loadVideoInternal(Video video, boolean resetRecovery) {
        if (video == null || video.getVideoInfo() == null || video.getVideoInfo().getVideoService() == null) {
            return;
        }
        observeServerClockSkew(video.getStartedAt());
        this.suspendedByRange = false;
        this.softSuspended = false;
        this.paused = false;
        this.pausedAtSeconds = 0L;
        this.lastActiveAccessMs = System.currentTimeMillis();

        VideoService targetService = video.getVideoInfo().getVideoService();
        String serviceName = targetService.getName();

        boolean sameId = this.video != null
                && this.video.getVideoInfo() != null
                && Objects.equals(this.video.getVideoInfo().getId(), video.getVideoInfo().getId())
                && Objects.equals(serviceName, this.loadedServiceName);

        if (sameId
                && playbackState != PlaybackState.ERROR
                && playbackState != PlaybackState.RECOVERING
                && browser != null
                && browserLoaded
                && !rendererTerminated) {
            long oldStartedAt = this.video.getStartedAt();
            this.video = video;
            browser.setWindowVisibility(true);
            browser.setWindowlessFrameRate(getConfiguredRefreshRate());
            if (!video.getVideoInfo().isLivestream() && Math.abs(oldStartedAt - video.getStartedAt()) > 2500L) {
                long targetSec = Math.max(0L, (NtpTimeSync.nowMillis() - video.getStartedAt()) / 1000L);
                seekToSeconds(targetSec);
            }
            applySavedVolume();
            playbackState = paused ? PlaybackState.PAUSED : PlaybackState.PLAYING;
            CinemaUiManager.notifyStateChanged();
            return;
        }

        if (browser != null
                && browserLoaded
                && !rendererTerminated
                && playbackState != PlaybackState.ERROR
                && playbackState != PlaybackState.RECOVERING
                && Objects.equals(serviceName, loadedServiceName)
                && isBrowserOnExpectedServiceUrl(targetService)) {
            this.video = video;
            this.loadStartedAtMs = System.currentTimeMillis();
            this.jsReloadRetryDone = false;
            this.jsRetryGraceUntilMs = 0L;
            this.lastTelemetryAtMs = 0L;
            this.lastTelemetryState = "";
            if (resetRecovery) {
                this.recoveryAttempts = 0;
                this.lastErrorMessage = "";
                this.nextRetryAtMs = 0L;
            }
            this.playbackState = PlaybackState.LOADING;
            this.lastAppliedVolume = -1f;
            try {
                browser.renderer.resetFrameMilestones();
            } catch (Throwable ignored) {
            }
            browser.setWindowVisibility(true);
            browser.setFocus(true);
            browser.setWindowlessFrameRate(getConfiguredRefreshRate());
            applySavedVolume();
            startVideo();
            applySavedVolume();
            CinemaUiManager.notifyStateChanged();
            return;
        }

        closeBrowserInternal(false);
        this.video = video;
        this.browserLoaded = false;
        this.rendererTerminated = false;
        this.loadedServiceName = serviceName;
        this.loadStartedAtMs = System.currentTimeMillis();
        this.jsReloadRetryDone = false;
        this.jsRetryGraceUntilMs = 0L;
        this.lastTelemetryAtMs = 0L;
        this.lastTelemetryState = "";
        this.lastAppliedVolume = -1f;
        if (resetRecovery) {
            this.recoveryAttempts = 0;
            this.lastErrorMessage = "";
            this.nextRetryAtMs = 0L;
            this.playbackState = PlaybackState.LOADING;
        } else if (this.playbackState != PlaybackState.RECOVERING) {
            this.playbackState = PlaybackState.LOADING;
        }

        String baseUrl = targetService.getUrl();
        int volPercent = Math.round(computeInitialVolume() * 100f);
        String separator = baseUrl.contains("?") ? "&" : "?";
        String urlWithVol = baseUrl + separator + "vol=" + volPercent;
        CefBrowserCinema created = CefUtil.createBrowser(urlWithVol, this);
        this.browser = created;
        if (created != null) {
            created.setWindowVisibility(true);
            created.setFocus(true);
            created.setWindowlessFrameRate(getConfiguredRefreshRate());
        }
        CinemaUiManager.notifyStateChanged();
    }

    private float computeInitialVolume() {
        Minecraft mc = Minecraft.getInstance();
        boolean focused = mc == null || mc.isWindowActive();
        CinemaModClient modClient = CinemaModClient.getInstance();
        VideoSettings settings = modClient != null ? modClient.getVideoSettings() : null;
        int maxDist = settings != null ? settings.getMaxAudioDistance() : 64;
        double dist = -1.0;
        if (mc != null && mc.player != null) {
            double dx = mc.player.getX() - getCenterX();
            double dy = mc.player.getY() - getCenterY();
            double dz = mc.player.getZ() - getCenterZ();
            dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
        return computeEffectiveVolume(focused, dist, maxDist);
    }

    public void onMainFrameLoadStart(String url) {
        if (url != null && url.equalsIgnoreCase("about:blank")) {
            return;
        }
        if (playbackState != PlaybackState.RECOVERING && playbackState != PlaybackState.SOFT_SUSPENDED) {
            playbackState = PlaybackState.LOADING;
        }
        loadStartedAtMs = System.currentTimeMillis();
        jsReloadRetryDone = false;
        jsRetryGraceUntilMs = 0L;
        CinemaUiManager.notifyStateChanged();
    }

    public void onLoadingStateChange(boolean isLoading) {
        if (browser == null || video == null) {
            return;
        }
        if (isLoading && playbackState == PlaybackState.IDLE) {
            playbackState = PlaybackState.LOADING;
            if (loadStartedAtMs == 0L) {
                loadStartedAtMs = System.currentTimeMillis();
            }
        }
    }

    public void onMainFrameLoaded(String url) {
        if (browser == null || video == null) {
            return;
        }
        this.browserLoaded = true;
        this.rendererTerminated = false;
        if (!softSuspended && !paused && playbackState != PlaybackState.ERROR) {
            playbackState = PlaybackState.LOADING;
        }
        injectPlaybackGuard();
        applySavedVolume();
        startVideo();
        applySavedVolume();
        CinemaUiManager.notifyStateChanged();
    }

    public void onLoadFailure(String errorCode, String errorText, String failedUrl) {
        String code = errorCode != null ? errorCode : "ERR_LOAD";
        String detail = (errorText != null && !errorText.isBlank()) ? code + ": " + errorText : code;
        CinemaMod.LOGGER.warning("[CinemaMod] Screen load failure (" + detail + ") on " + getPos() + " [" + failedUrl + "]");
        scheduleRecovery(detail, System.currentTimeMillis());
    }

    public void onRendererTerminated(String status, int errorCode, String errorString) {
        this.rendererTerminated = true;
        String reason = "renderer_" + (status != null ? status : "terminated");
        if (errorString != null && !errorString.isBlank()) {
            reason += " (" + errorString + ")";
        }
        CinemaMod.LOGGER.warning("[CinemaMod] Renderer terminated (" + reason + ", code=" + errorCode + ") on " + getPos());
        scheduleRecovery(reason, System.currentTimeMillis());
    }

    public void onJsPlaybackTelemetry(String jsonPayload) {
        if (jsonPayload == null || jsonPayload.isBlank()) {
            return;
        }
        try {
            JsonElement parsed = JsonParser.parseString(jsonPayload);
            if (!parsed.isJsonObject()) {
                return;
            }
            JsonObject obj = parsed.getAsJsonObject();
            if (!obj.has("state") || obj.get("state").isJsonNull()) {
                return;
            }
            String state = obj.get("state").getAsString().trim().toLowerCase(Locale.ROOT);
            String detail = obj.has("detail") && !obj.get("detail").isJsonNull()
                    ? obj.get("detail").getAsString().trim()
                    : state;
            long now = System.currentTimeMillis();
            this.lastTelemetryAtMs = now;
            this.lastTelemetryState = state;

            switch (state) {
                case "playing" -> {
                    this.recoveryAttempts = 0;
                    this.nextRetryAtMs = 0L;
                    this.lastErrorMessage = "";
                    this.jsReloadRetryDone = false;
                    this.jsRetryGraceUntilMs = 0L;
                    if (!softSuspended && !paused) {
                        this.playbackState = PlaybackState.PLAYING;
                    }
                }
                case "buffering" -> {
                    if (!softSuspended && !paused) {
                        this.playbackState = PlaybackState.BUFFERING;
                    }
                }
                case "paused" -> {
                    if (!softSuspended) {
                        this.playbackState = PlaybackState.PAUSED;
                    }
                }
                case "stalled", "premature_ended", "error" -> scheduleRecovery(detail, now);
                default -> {
                }
            }
            CinemaUiManager.notifyStateChanged();
        } catch (Throwable t) {
            CinemaMod.LOGGER.warning("[CinemaMod] Failed to parse JS playback telemetry: " + t.getMessage());
        }
    }

    private void scheduleRecovery(String reason, long nowMs) {
        if (video == null || suspendedByRange) {
            return;
        }
        if (playbackState == PlaybackState.ERROR && nextRetryAtMs == 0L) {
            return;
        }
        if (nextRetryAtMs > nowMs) {
            return;
        }
        String safeReason = (reason != null && !reason.isBlank()) ? reason : "unknown";
        this.lastErrorMessage = safeReason;

        if (recoveryAttempts >= RECOVERY_BACKOFF_MS.length) {
            this.playbackState = PlaybackState.ERROR;
            this.nextRetryAtMs = 0L;
            CinemaMod.LOGGER.warning("[CinemaMod] Screen " + getPos() + " entered ERROR after "
                    + recoveryAttempts + " recovery attempts (" + safeReason + ")");
            CinemaUiManager.notifyStateChanged();
            return;
        }

        long backoff = RECOVERY_BACKOFF_MS[recoveryAttempts];
        this.recoveryAttempts++;
        this.playbackState = PlaybackState.RECOVERING;
        this.nextRetryAtMs = nowMs + backoff;
        CinemaMod.LOGGER.info("[CinemaMod] Scheduling screen recovery #" + recoveryAttempts
                + " in " + backoff + "ms (" + safeReason + ") on " + getPos());
        CinemaUiManager.notifyStateChanged();
    }

    public void tickWatchdog(long nowMs) {
        if (video == null || suspendedByRange) {
            return;
        }
        PlaybackState state = getPlaybackState();
        if (state == PlaybackState.ERROR) {
            return;
        }

        if (nextRetryAtMs > 0L && nowMs >= nextRetryAtMs) {
            nextRetryAtMs = 0L;
            reloadInternal(false);
            return;
        }

        if (softSuspended || paused) {
            return;
        }

        if (state == PlaybackState.LOADING && browser != null && loadStartedAtMs > 0L) {
            if (jsRetryGraceUntilMs > 0L && nowMs < jsRetryGraceUntilMs) {
                return;
            }
            long elapsed = nowMs - loadStartedAtMs;
            long paints = browser.renderer.getTotalPaints();
            boolean nonBlack = browser.renderer.hasUploadedNonBlackFrame();
            if ((elapsed > 10_000L && paints == 0L) || (elapsed > 14_000L && !nonBlack)) {
                if (!jsReloadRetryDone) {
                    jsReloadRetryDone = true;
                    jsRetryGraceUntilMs = nowMs + 6_000L;
                    CinemaMod.LOGGER.info("[CinemaMod] Watchdog re-injecting startVideo() on " + getPos()
                            + " (paints=" + paints + ", nonBlack=" + nonBlack + ")");
                    startVideo();
                } else {
                    scheduleRecovery("black_screen", nowMs);
                }
            }
            return;
        }

        if ((state == PlaybackState.PLAYING || state == PlaybackState.BUFFERING) && lastTelemetryAtMs > 0L) {
            long sinceTelemetry = nowMs - lastTelemetryAtMs;
            if (sinceTelemetry >= 20_000L) {
                if ("stalled".equals(lastTelemetryState)
                        || "premature_ended".equals(lastTelemetryState)
                        || "error".equals(lastTelemetryState)) {
                    scheduleRecovery(lastTelemetryState, nowMs);
                } else if (state == PlaybackState.BUFFERING) {
                    scheduleRecovery("buffering_timeout", nowMs);
                }
            }
        }
    }

    private void observeServerClockSkew(long startedAtMillis) {
        boolean loopback = false;
        boolean lan = false;
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getCurrentServer() != null && mc.getCurrentServer().ip != null) {
                String raw = mc.getCurrentServer().ip.trim().toLowerCase(Locale.ROOT);
                String host = raw.startsWith("[") && raw.contains("]")
                        ? raw.substring(1, raw.indexOf(']'))
                        : (raw.contains(":") ? raw.substring(0, raw.indexOf(':')) : raw);
                loopback = "localhost".equals(host) || "127.0.0.1".equals(host) || "::1".equals(host);
                lan = loopback || NtpTimeSync.isPrivateLanHost(host);
            }
        } catch (Throwable ignored) {
        }
        NtpTimeSync.observeServerTimestamp(startedAtMillis, loopback, lan);
    }

    private void injectPlaybackGuard() {
        if (browser == null || video == null || video.getVideoInfo() == null || video.getVideoInfo().getVideoService() == null) {
            return;
        }
        String serviceName = video.getVideoInfo().getVideoService().getName();
        if (serviceName == null || !serviceName.equalsIgnoreCase("YOUTUBE")) {
            return;
        }
        CefFrame mainFrame = browser.getMainFrame();
        if (mainFrame != null) {
            mainFrame.executeJavaScript(RESET_GUARD_STATE_JS, browser.getURL(), 0);
            mainFrame.executeJavaScript(PLAYBACK_GUARD_JS, browser.getURL(), 0);
        }
    }

    /**
     * Keeps the CEF browser alive in background while throttling FPS and optionally muting audio.
     * Never hides the window (setWindowVisibility stays true) so Chromium keeps decoding & playing.
     */
    public void softSuspend(String outOfRangeMode) {
        if (browser == null) {
            return;
        }
        this.softSuspended = true;
        this.playbackState = PlaybackState.SOFT_SUSPENDED;
        this.lastActiveAccessMs = System.currentTimeMillis();

        CinemaModClient modClient = CinemaModClient.getInstance();
        VideoSettings settings = modClient != null ? modClient.getVideoSettings() : null;
        if (settings == null || settings.isBackgroundLowFpsMode()) {
            browser.setWindowlessFrameRate(BACKGROUND_LOW_FPS);
        }

        if ("keep".equalsIgnoreCase(outOfRangeMode)) {
            applySavedVolume();
        } else {
            setVideoVolume(0.0f);
        }
        CinemaUiManager.notifyStateChanged();
    }

    public void resumeFromSoftSuspend() {
        if (!softSuspended) {
            return;
        }
        this.softSuspended = false;
        this.lastActiveAccessMs = System.currentTimeMillis();
        if (browser != null) {
            browser.setWindowVisibility(true);
            browser.setWindowlessFrameRate(getConfiguredRefreshRate());
        }
        this.playbackState = paused
                ? PlaybackState.PAUSED
                : (browserLoaded ? PlaybackState.PLAYING : PlaybackState.LOADING);
        this.lastAppliedVolume = -1f;
        applySavedVolume();
        CinemaUiManager.notifyStateChanged();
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
                this.playbackState = PlaybackState.IDLE;
                CinemaUiManager.notifyStateChanged();
            }
        }
    }

    public void resumeFromRangeIfValid() {
        if (!suspendedByRange || browser != null || video == null || video.getVideoInfo() == null) {
            return;
        }
        if (!video.getVideoInfo().isLivestream()) {
            long elapsedSec = (NtpTimeSync.nowMillis() - video.getStartedAt()) / 1000L;
            if (elapsedSec >= video.getVideoInfo().getDurationSeconds() + 5L) {
                // Video already ended while player was away
                this.video = null;
                this.suspendedByRange = false;
                this.softSuspended = false;
                this.paused = false;
                this.pausedAtSeconds = 0L;
                this.playbackState = PlaybackState.IDLE;
                return;
            }
        }
        Video pending = this.video;
        this.suspendedByRange = false;
        this.softSuspended = false;
        this.paused = false;
        this.pausedAtSeconds = 0L;
        loadVideoInternal(pending, true);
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
        softSuspended = false;
        rendererTerminated = false;
        lastAppliedVolume = -1f;
        jsReloadRetryDone = false;
        jsRetryGraceUntilMs = 0L;
        if (clearVideo) {
            video = null;
            suspendedByRange = false;
            paused = false;
            pausedAtSeconds = 0L;
            playbackState = PlaybackState.IDLE;
            lastErrorMessage = "";
            recoveryAttempts = 0;
            nextRetryAtMs = 0L;
            loadStartedAtMs = 0L;
            lastTelemetryAtMs = 0L;
            lastTelemetryState = "";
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
                StringBuilder sb = new StringBuilder("(function(){window.__cinemaUserSeek=true;try{");
                if (seekJs != null && !seekJs.isBlank() && seekJs.contains("%d")) {
                    sb.append(String.format(Locale.US, seekJs, clamped));
                }
                sb.append("if(typeof player!=='undefined'&&player&&typeof player.seekTo==='function'){player.seekTo(")
                        .append(clamped).append(",true);}");
                sb.append("document.querySelectorAll('video,audio').forEach(function(m){try{m.currentTime=")
                        .append(clamped).append(";}catch(e){}});");
                sb.append("}catch(e){}finally{window.__cinemaUserSeek=false;}})();");
                mainFrame.executeJavaScript(sb.toString(), browser.getURL(), 0);
            }
        }
        CinemaUiManager.notifyStateChanged();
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
            if (!softSuspended) {
                playbackState = PlaybackState.PAUSED;
            }
            if (browser != null) {
                CefFrame mainFrame = browser.getMainFrame();
                if (mainFrame != null) {
                    String js = "(function(){try{window.__cinemaPaused=true;"
                            + "if(typeof player!=='undefined'&&player&&typeof player.pauseVideo==='function'){player.pauseVideo();}"
                            + "document.querySelectorAll('video,audio').forEach(function(m){try{m.pause();}catch(e){}});"
                            + "}catch(e){}})();";
                    mainFrame.executeJavaScript(js, browser.getURL(), 0);
                }
            }
        } else {
            long resumeSec = pausedAtSeconds;
            paused = false;
            if (!softSuspended) {
                playbackState = browserLoaded ? PlaybackState.PLAYING : PlaybackState.LOADING;
            }
            if (!video.getVideoInfo().isLivestream()) {
                video.setStartedAt(NtpTimeSync.nowMillis() - resumeSec * 1000L);
            }
            if (browser != null) {
                CefFrame mainFrame = browser.getMainFrame();
                if (mainFrame != null) {
                    String js = "(function(){try{window.__cinemaPaused=false;window.__cinemaLastPlayMs=0;"
                            + "if(typeof player!=='undefined'&&player&&typeof player.playVideo==='function'){player.playVideo();}"
                            + "document.querySelectorAll('video,audio').forEach(function(m){try{m.play();}catch(e){}});"
                            + "}catch(e){}})();";
                    mainFrame.executeJavaScript(js, browser.getURL(), 0);
                }
            }
        }
        CinemaUiManager.notifyStateChanged();
    }

    public Video getVideo() {
        return video;
    }

    public void setVideoVolume(float volume) {
        if (browser != null && video != null) {
            float clamped = Math.max(0.0f, Math.min(1.0f, volume));
            lastAppliedVolume = clamped;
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
        if (browser != null && video != null && video.getVideoInfo() != null && video.getVideoInfo().getVideoService() != null) {
            CefFrame mainFrame = browser.getMainFrame();
            if (mainFrame == null) {
                return;
            }
            injectPlaybackGuard();

            String safeId = escapeJsSingleQuoted(video.getVideoInfo().getId());
            String startJs = video.getVideoInfo().getVideoService().getStartJs();
            String formattedStartJs = "";
            if (startJs != null && !startJs.isBlank()) {
                if (startJs.contains("%s") && startJs.contains("%b")) {
                    formattedStartJs = String.format(Locale.US, startJs, safeId, video.getVideoInfo().isLivestream());
                } else if (startJs.contains("%s")) {
                    formattedStartJs = String.format(Locale.US, startJs, safeId);
                } else {
                    formattedStartJs = startJs;
                }
            }

            String pendingSeekLiteral = "null";
            if (!video.getVideoInfo().isLivestream()) {
                long millisSinceStart = NtpTimeSync.nowMillis() - video.getStartedAt();
                long secondsSinceStart = Math.max(0L, millisSinceStart / 1000L);
                if (secondsSinceStart > 2L && secondsSinceStart < video.getVideoInfo().getDurationSeconds()) {
                    pendingSeekLiteral = String.valueOf(secondsSinceStart);
                }
            }

            String readyExpr = formattedStartJs.contains("th_video") ? "(typeof th_video==='function')" : "true";
            String controllerScript = PLAYBACK_CONTROLLER_JS
                    .replace("__PENDING_SEEK__", pendingSeekLiteral)
                    .replace("__READY_EXPR__", readyExpr)
                    .replace("__START_JS__", formattedStartJs);
            mainFrame.executeJavaScript(controllerScript, browser.getURL(), 0);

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
                .replace("\n", "")
                .replace("\u2028", "\\u2028")
                .replace("\u2029", "\\u2029");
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
