package com.cinemamod.fabric.gui;

import com.cinemamod.fabric.CinemaMod;
import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.VideoSettings;
import com.cinemamod.fabric.cef.CefBrowserUi;
import com.cinemamod.fabric.screen.Screen;
import com.cinemamod.fabric.util.NetworkUtil;
import com.cinemamod.fabric.util.OwnedVideoTracker;
import com.cinemamod.fabric.util.UpdateChecker;
import com.cinemamod.fabric.video.Video;
import com.cinemamod.fabric.video.VideoInfo;
import com.cinemamod.fabric.video.list.VideoListEntry;
import com.cinemamod.fabric.video.queue.QueuedVideo;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.callback.CefQueryCallback;
import org.cef.handler.CefMessageRouterHandlerAdapter;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Bidirectional Java <-> JS RPC bridge for CinemaMod's HTML5 UI SPA.
 * Handles every action in contract #16 via CefMessageRouter (`window.cinemaQuery`)
 * with strict Minecraft main-thread marshaling and 100ms diff pushes to `window.__cinemaPush`.
 */
public final class CinemaUiBridge extends CefMessageRouterHandlerAdapter {

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final long MIN_PUSH_INTERVAL_MS = 100L;
    private static final String[] PRESET_KEYS = {
            "teto", "obsidian", "neo", "peach", "emerald", "violet", "sakura", "light"
    };

    private volatile String lastPushedJson = "";
    private volatile String lastFingerprint = "";
    private volatile long lastPushAtMs = 0L;
    private volatile boolean forceNextPush = false;

    void resetPushCache() {
        lastPushedJson = "";
        lastFingerprint = "";
        lastPushAtMs = 0L;
        forceNextPush = false;
    }

    void requestImmediatePush() {
        forceNextPush = true;
    }

    void tickPush(@Nullable CefBrowserUi browser) {
        if (browser == null || browser.isClosedSafe() || !CinemaUiManager.isPageReady() || !CinemaUiManager.isScreenOpen()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (!forceNextPush && (now - lastPushAtMs) < MIN_PUSH_INTERVAL_MS) {
            return;
        }
        lastPushAtMs = now;

        boolean forced = forceNextPush;
        forceNextPush = false;

        // Cheap fingerprint check avoids building & serializing full JSON every 100ms while idle
        String fp = computeStateFingerprint(CinemaUiManager.getCurrentRoute());
        if (!forced && fp.equals(lastFingerprint)) {
            return;
        }
        lastFingerprint = fp;

        String json = buildStateJson(CinemaUiManager.getCurrentRoute());
        if (!forced && json.equals(lastPushedJson)) {
            return;
        }
        lastPushedJson = json;
        browser.executeJs("if(typeof window.__cinemaPush==='function'){window.__cinemaPush(" + json + ");}");
    }

    void sendOpen(@Nullable CefBrowserUi browser, String route) {
        if (browser == null || browser.isClosedSafe()) {
            return;
        }
        String safeRoute = normalizeRoute(route);
        String json = buildStateJson(safeRoute);
        lastFingerprint = computeStateFingerprint(safeRoute);
        lastPushedJson = json;
        lastPushAtMs = System.currentTimeMillis();
        forceNextPush = false;
        browser.executeJs("if(typeof window.__cinemaOpen==='function'){window.__cinemaOpen("
                + GSON.toJson(safeRoute) + "," + json + ");}");
    }

    private String computeStateFingerprint(String route) {
        Minecraft mc = Minecraft.getInstance();
        CinemaModClient modClient = CinemaModClient.getInstance();
        VideoSettings settings = modClient != null ? modClient.getVideoSettings() : null;
        boolean connected = mc != null && mc.level != null && mc.player != null && mc.getConnection() != null;
        Screen active = activeScreen();
        Video video = active != null ? active.getVideo() : null;
        VideoInfo npInfo = video != null ? video.getVideoInfo() : null;
        StringBuilder qHash = new StringBuilder();
        if (modClient != null && modClient.getVideoQueue() != null) {
            List<QueuedVideo> qList = modClient.getVideoQueue().getVideos();
            for (QueuedVideo qv : qList) {
                VideoInfo qi = qv.getVideoInfo();
                if (qi == null) continue;
                qHash.append(qi.getId()).append(':').append(qv.getScore()).append(':').append(qv.getClientState()).append(',');
            }
        }
        int hSize = (modClient != null && modClient.getVideoListManager() != null && modClient.getVideoListManager().getHistory() != null)
                ? modClient.getVideoListManager().getHistory().getVideos().size() : 0;
        int screenCount = modClient != null ? modClient.getScreenCount() : 0;
        boolean screensRecv = modClient != null && modClient.hasReceivedScreens();
        int activeCount = 0;
        if (modClient != null && modClient.getScreenManager() != null) {
            for (Screen sc : modClient.getScreenManager().getScreens()) {
                if (sc.hasBrowser()) activeCount++;
            }
        }
        String npState = active != null ? active.getPlaybackState().name() : "IDLE";
        String npErr = active != null ? safeStr(active.getLastErrorMessage()) : "";
        int npRec = active != null ? active.getRecoveryAttempts() : 0;
        boolean npSoft = active != null && active.isSoftSuspended();
        String settingsFp = settings != null
                ? (Math.round(settings.getVolume() * 100)
                + ":" + settings.isSubtitlesEnabled()
                + ":" + settings.getBrowserResolution()
                + ":" + settings.getBrowserRefreshRate()
                + ":" + settings.getMaxAudioDistance()
                + ":" + settings.isBackgroundPlayback()
                + ":" + settings.getUnfocusedAudioMode()
                + ":" + Math.round(settings.getUnfocusedVolumeScale() * 100)
                + ":" + settings.getOutOfRangeMode()
                + ":" + settings.isDistanceAudioAttenuation()
                + ":" + settings.isBackgroundLowFpsMode()
                + ":" + settings.getMaxBackgroundBrowsers()
                + ":" + settings.getUiTheme()
                + ":" + settings.getUiFontScale()
                + ":" + settings.getUiCornerRadius()
                + ":" + settings.getUiScaleWidth()
                + ":" + settings.getUiPanelAlpha()
                + ":" + settings.isUiCompactMode()
                + ":" + settings.isUiShowNowPlaying()
                + ":" + settings.isUiAccentBar())
                : "";
        return route
                + "|" + getLocale(mc)
                + "|" + formatKeybind(VideoQueueScreen.getKeyBinding(), "R")
                + ":" + formatKeybind(VideoRequestBrowser.getKeyBinding(), "G")
                + "|" + connected
                + "|" + screensRecv
                + "|" + screenCount
                + "|" + activeCount
                + "|" + (modClient != null ? safeStr(modClient.getScreenSyncStatus()) : "")
                + "|" + (UpdateChecker.isUpdateAvailable() ? UpdateChecker.getLatestVersion() : "")
                + ":" + UpdateChecker.getAutoUpdateStatus().name()
                + ":" + Math.round(UpdateChecker.getDownloadProgress() * 100f)
                + ":" + safeStr(UpdateChecker.getAutoUpdateError())
                + "|" + npState + ":" + npErr + ":" + npRec + ":" + npSoft
                + "|" + (npInfo != null ? (npInfo.getId() + ":" + safeStr(npInfo.getTitle()) + ":" + OwnedVideoTracker.isOwnedByLocalPlayer(npInfo) + ":" + active.getElapsedSeconds() + ":" + active.isPaused()) : "none")
                + "|" + qHash
                + "|" + hSize
                + "|" + settingsFp;
    }

    @Override
    public boolean onQuery(
            CefBrowser browser,
            CefFrame frame,
            long queryId,
            String request,
            boolean persistent,
            CefQueryCallback callback
    ) {
        if (request == null || request.isBlank()) {
            safeFail(callback, -1, "Empty request");
            return true;
        }

        final JsonObject payload;
        final String action;
        try {
            JsonElement parsed = JsonParser.parseString(request);
            if (!parsed.isJsonObject()) {
                safeFail(callback, -1, "Invalid JSON payload");
                return true;
            }
            payload = parsed.getAsJsonObject();
            action = getString(payload, "action", "");
        } catch (Throwable t) {
            safeFail(callback, -1, "JSON parse error: " + t.getMessage());
            return true;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            safeFail(callback, -1, "Minecraft client unavailable");
            return true;
        }

        mc.execute(() -> {
            try {
                String response = handleActionOnClientThread(mc, action, payload);
                safeSuccess(callback, response);
            } catch (Throwable t) {
                CinemaMod.LOGGER.warning("[CinemaMod-UI] RPC '" + action + "' failed: " + t.getMessage());
                safeSuccess(callback, errorJson(t.getMessage() != null ? t.getMessage() : "internal error"));
            }
        });
        return true;
    }

    private String handleActionOnClientThread(Minecraft mc, String action, JsonObject payload) {
        CinemaModClient modClient = CinemaModClient.getInstance();
        VideoSettings settings = modClient != null ? modClient.getVideoSettings() : null;

        return switch (action) {
            case "getState" -> buildStateJson(CinemaUiManager.getCurrentRoute());

            case "close" -> {
                CinemaUiManager.closeCurrentScreen();
                yield okJson();
            }

            case "openBrowser" -> {
                CinemaUiManager.openVideoRequestBrowser();
                yield okJson();
            }

            case "openUpdate" -> {
                UpdateChecker.openReleasePage();
                yield okJson();
            }

            case "startAutoUpdate" -> {
                UpdateChecker.startAutoUpdate();
                requestImmediatePush();
                yield okJson();
            }

            case "restartToApplyUpdate" -> {
                UpdateChecker.requestExitAndApplyUpdate();
                yield okJson();
            }

            case "reloadVideo" -> {
                Screen active = activeScreen();
                if (active == null) {
                    yield errorJson("No active screen");
                }
                active.reload();
                requestImmediatePush();
                yield okJson();
            }

            case "applySettingsNow" -> {
                CinemaUiManager.consumeReloadScreens();
                if (modClient != null && modClient.getScreenManager() != null) {
                    modClient.getScreenManager().reloadAll();
                }
                requestImmediatePush();
                yield okJson();
            }

            case "resyncScreens" -> {
                if (modClient != null) {
                    modClient.resyncScreens();
                    requestImmediatePush();
                }
                yield okJson();
            }

            case "inputFocused" -> {
                boolean focused = getBoolean(payload, "focused", false);
                CinemaUiManager.setInputFocused(focused);
                yield okJson();
            }

            case "playback" -> handlePlayback(mc, payload);

            case "queueVote" -> {
                String service = getString(payload, "service", "");
                String id = getString(payload, "id", "");
                int vote = getInt(payload, "vote", 0);
                if (vote != 1 && vote != -1) {
                    yield errorJson("Invalid vote");
                }
                VideoInfo info = findQueuedVideoInfo(modClient, service, id);
                if (info == null) {
                    yield errorJson("Queued video not found");
                }
                NetworkUtil.sendVideoQueueVotePacket(info, vote);
                requestImmediatePush();
                yield okJson();
            }

            case "queueRemove" -> {
                String service = getString(payload, "service", "");
                String id = getString(payload, "id", "");
                VideoInfo info = findQueuedVideoInfo(modClient, service, id);
                if (info == null) {
                    yield errorJson("Queued video not found");
                }
                NetworkUtil.sendVideoQueueRemovePacket(info);
                requestImmediatePush();
                yield okJson();
            }

            case "historyRequest" -> {
                String service = getString(payload, "service", "");
                String id = getString(payload, "id", "");
                VideoInfo info = findHistoryVideoInfo(modClient, service, id);
                if (info == null) {
                    yield errorJson("History video not found");
                }
                OwnedVideoTracker.markOwnedId(info.getId());
                NetworkUtil.sendVideoRequestPacket(info);
                CinemaUiManager.closeToGame();
                yield okJson();
            }

            case "historyDelete" -> {
                String service = getString(payload, "service", "");
                String id = getString(payload, "id", "");
                VideoInfo info = findHistoryVideoInfo(modClient, service, id);
                if (info == null) {
                    yield errorJson("History video not found");
                }
                NetworkUtil.sendDeleteHistoryPacket(info);
                if (modClient != null && modClient.getVideoListManager() != null) {
                    modClient.getVideoListManager().getHistory().remove(info);
                }
                requestImmediatePush();
                yield okJson();
            }

            case "setSetting" -> handleSetSetting(modClient, settings, payload);

            case "applyPreset" -> {
                if (settings == null) {
                    yield errorJson("Settings unavailable");
                }
                String preset = getString(payload, "preset", "teto");
                settings.applyUiThemePreset(preset);
                settings.saveAsync();
                requestImmediatePush();
                yield okJson();
            }

            case "resetTheme" -> {
                if (settings == null) {
                    yield errorJson("Settings unavailable");
                }
                settings.applyUiThemePreset("teto");
                settings.setUiFontStyle("modern");
                settings.setUiFontScale(1.0f);
                settings.setUiCornerRadius(8);
                settings.setUiTextMode("auto");
                settings.setUiScaleWidth(1.0f);
                settings.setUiAccentBar(true);
                settings.setUiShowNowPlaying(true);
                settings.setUiCompactMode(false);
                settings.setUiOffsetX(0);
                settings.setUiOffsetY(0);
                settings.saveAsync();
                requestImmediatePush();
                yield okJson();
            }

            case "dragOffset" -> {
                if (settings == null) {
                    yield errorJson("Settings unavailable");
                }
                int x = Math.max(-2000, Math.min(2000, getInt(payload, "x", 0)));
                int y = Math.max(-2000, Math.min(2000, getInt(payload, "y", 0)));
                boolean save = getBoolean(payload, "save", true);
                settings.setUiOffsetX(x);
                settings.setUiOffsetY(y);
                if (save) {
                    settings.saveAsync();
                }
                yield okJson();
            }

            default -> errorJson("Unknown action: " + action);
        };
    }

    private String handlePlayback(Minecraft mc, JsonObject payload) {
        String op = getString(payload, "op", "");
        Screen s = activeScreen();
        switch (op) {
            case "skip" -> {
                sendCommand(mc, "voteskip");
                requestImmediatePush();
                return okJson();
            }
            case "togglePause" -> {
                if (s == null || s.getVideo() == null || s.getVideo().getVideoInfo() == null) {
                    return errorJson("No active video");
                }
                if (!OwnedVideoTracker.isOwnedByLocalPlayer(s.getVideo().getVideoInfo())) {
                    return errorJson("Owner only");
                }
                boolean nowPaused = s.togglePaused();
                sendCommand(mc, nowPaused ? "pause" : "resume");
                requestImmediatePush();
                return okJson();
            }
            case "seekRel" -> {
                if (s == null || s.getVideo() == null || s.getVideo().getVideoInfo() == null) {
                    return errorJson("No active video");
                }
                VideoInfo info = s.getVideo().getVideoInfo();
                if (!OwnedVideoTracker.isOwnedByLocalPlayer(info) || info.isLivestream()) {
                    return errorJson("Not seekable");
                }
                long delta = Math.round(getDouble(payload, "value", 0.0));
                s.seekRelativeSeconds(delta);
                sendCommand(mc, "seek " + (delta >= 0 ? "+" + delta : String.valueOf(delta)));
                requestImmediatePush();
                return okJson();
            }
            case "seekAbs" -> {
                if (s == null || s.getVideo() == null || s.getVideo().getVideoInfo() == null) {
                    return errorJson("No active video");
                }
                VideoInfo info = s.getVideo().getVideoInfo();
                if (!OwnedVideoTracker.isOwnedByLocalPlayer(info) || info.isLivestream()) {
                    return errorJson("Not seekable");
                }
                long target = Math.round(getDouble(payload, "value", 0.0));
                long dur = Math.max(0L, info.getDurationSeconds());
                long clamped = Math.max(0L, dur > 0 ? Math.min(target, dur) : target);
                s.seekToSeconds(clamped);
                sendCommand(mc, "seek " + clamped);
                requestImmediatePush();
                return okJson();
            }
            case "replay" -> {
                if (s == null || s.getVideo() == null || s.getVideo().getVideoInfo() == null) {
                    return errorJson("No active video");
                }
                if (!OwnedVideoTracker.isOwnedByLocalPlayer(s.getVideo().getVideoInfo())) {
                    return errorJson("Owner only");
                }
                s.setPaused(false);
                s.seekToSeconds(0L);
                sendCommand(mc, "replay");
                requestImmediatePush();
                return okJson();
            }
            default -> {
                return errorJson("Unknown playback op: " + op);
            }
        }
    }

    private String handleSetSetting(@Nullable CinemaModClient modClient, @Nullable VideoSettings settings, JsonObject payload) {
        if (settings == null) {
            return errorJson("Settings unavailable");
        }
        String key = getString(payload, "key", "");
        JsonElement val = payload.get("value");
        boolean save = getBoolean(payload, "save", true);
        if (val == null || val.isJsonNull()) {
            return errorJson("Missing value");
        }

        switch (key) {
            case "volume" -> {
                settings.setVolume(val.getAsFloat());
                if (modClient != null && modClient.getScreenManager() != null) {
                    modClient.getScreenManager().applyVolumeToAll();
                }
            }
            case "muteWhenAltTabbed" -> {
                settings.setMuteWhenAltTabbed(asBool(val));
                if (modClient != null && modClient.getScreenManager() != null) {
                    modClient.getScreenManager().applyVolumeToAll();
                }
            }
            case "hideCrosshair" -> settings.setHideCrosshair(asBool(val));
            case "browserResolution" -> {
                settings.setBrowserResolution(val.getAsInt());
                CinemaUiManager.markScreensDirty();
            }
            case "browserRefreshRate" -> {
                settings.setBrowserRefreshRate(val.getAsInt());
                CinemaUiManager.markScreensDirty();
            }
            case "ambientEnabled" -> settings.setAmbientEnabled(asBool(val));
            case "ambientIntensity" -> settings.setAmbientIntensity(val.getAsFloat());
            case "ambientSpread" -> settings.setAmbientSpread(val.getAsFloat());
            case "ambientSidebars" -> settings.setAmbientSidebars(asBool(val));
            case "hardwareAcceleration" -> settings.setHardwareAcceleration(asBool(val));
            case "adguardDns" -> settings.setAdguardDns(asBool(val));
            case "subtitlesEnabled" -> {
                boolean enabled = asBool(val);
                settings.setSubtitlesEnabled(enabled);
                if (modClient != null && modClient.getScreenManager() != null) {
                    modClient.getScreenManager().applySubtitlesToAll(enabled);
                }
            }
            case "browserLanguage" -> settings.setBrowserLanguage(val.getAsString());
            case "maxAudioDistance" -> {
                settings.setMaxAudioDistance(val.getAsInt());
                if (modClient != null && modClient.getScreenManager() != null) {
                    modClient.getScreenManager().applyVolumeToAll();
                }
            }
            case "backgroundPlayback" -> {
                settings.setBackgroundPlayback(asBool(val));
                if (modClient != null && modClient.getScreenManager() != null) {
                    modClient.getScreenManager().applyVolumeToAll();
                }
            }
            case "unfocusedAudioMode" -> {
                settings.setUnfocusedAudioMode(val.getAsString());
                if (modClient != null && modClient.getScreenManager() != null) {
                    modClient.getScreenManager().applyVolumeToAll();
                }
            }
            case "unfocusedVolumeScale" -> {
                settings.setUnfocusedVolumeScale(val.getAsFloat());
                if (modClient != null && modClient.getScreenManager() != null) {
                    modClient.getScreenManager().applyVolumeToAll();
                }
            }
            case "outOfRangeMode" -> {
                settings.setOutOfRangeMode(val.getAsString());
                if (modClient != null && modClient.getScreenManager() != null) {
                    modClient.getScreenManager().applyVolumeToAll();
                }
            }
            case "distanceAudioAttenuation" -> {
                settings.setDistanceAudioAttenuation(asBool(val));
                if (modClient != null && modClient.getScreenManager() != null) {
                    modClient.getScreenManager().applyVolumeToAll();
                }
            }
            case "backgroundLowFpsMode" -> {
                settings.setBackgroundLowFpsMode(asBool(val));
                if (modClient != null && modClient.getScreenManager() != null) {
                    modClient.getScreenManager().applyVolumeToAll();
                }
            }
            case "maxBackgroundBrowsers" -> {
                settings.setMaxBackgroundBrowsers(val.getAsInt());
                if (modClient != null && modClient.getScreenManager() != null) {
                    modClient.getScreenManager().applyVolumeToAll();
                }
            }
            case "checkUpdates" -> settings.setCheckUpdates(asBool(val));
            case "uiTheme" -> settings.setUiTheme(val.getAsString());
            case "uiAccentColor" -> {
                settings.setUiTheme("custom");
                settings.setUiAccentColor(parseColor(val, settings.getUiAccentColor()));
            }
            case "uiPanelBgColor" -> {
                settings.setUiTheme("custom");
                settings.setUiPanelBgColor(parseColor(val, settings.getUiPanelBgColor()));
            }
            case "uiPanelAlpha" -> settings.setUiPanelAlpha(val.getAsFloat());
            case "uiShowNowPlaying" -> settings.setUiShowNowPlaying(asBool(val));
            case "uiCompactMode" -> settings.setUiCompactMode(asBool(val));
            case "uiFontStyle" -> settings.setUiFontStyle(val.getAsString());
            case "uiFontScale" -> settings.setUiFontScale(val.getAsFloat());
            case "uiCornerRadius" -> settings.setUiCornerRadius(val.getAsInt());
            case "uiTextMode" -> settings.setUiTextMode(val.getAsString());
            case "uiTextColor" -> {
                settings.setUiTextMode("custom");
                settings.setUiTextColor(parseColor(val, settings.getUiTextColor()));
            }
            case "uiScaleWidth" -> settings.setUiScaleWidth(val.getAsFloat());
            case "uiAccentBar" -> settings.setUiAccentBar(asBool(val));
            case "uiOffsetX" -> settings.setUiOffsetX(Math.max(-2000, Math.min(2000, val.getAsInt())));
            case "uiOffsetY" -> settings.setUiOffsetY(Math.max(-2000, Math.min(2000, val.getAsInt())));
            default -> {
                return errorJson("Unknown setting key: " + key);
            }
        }

        if (save) {
            settings.saveAsync();
        }
        requestImmediatePush();
        return okJson();
    }

    String buildStateJson(String route) {
        Minecraft mc = Minecraft.getInstance();
        CinemaModClient modClient = CinemaModClient.getInstance();
        VideoSettings settings = modClient != null && modClient.getVideoSettings() != null
                ? modClient.getVideoSettings()
                : new VideoSettings();

        JsonObject root = new JsonObject();
        root.addProperty("route", normalizeRoute(route));
        root.addProperty("locale", getLocale(mc));
        double physH = (mc != null && mc.getWindow() != null) ? mc.getWindow().getHeight() : 1080.0;
        root.addProperty("dpiScale", Math.max(1.0, Math.min(2.0, physH / 1080.0)));

        // Keybinds
        JsonObject keybinds = new JsonObject();
        keybinds.addProperty("queue", formatKeybind(VideoQueueScreen.getKeyBinding(), "R"));
        keybinds.addProperty("browser", formatKeybind(VideoRequestBrowser.getKeyBinding(), "G"));
        root.add("keybinds", keybinds);

        // Update status
        JsonObject update = new JsonObject();
        update.addProperty("available", UpdateChecker.isUpdateAvailable());
        update.addProperty("latest", safeStr(UpdateChecker.getLatestVersion()));
        update.addProperty("latestVersion", safeStr(UpdateChecker.getLatestVersion()));
        update.addProperty("current", safeStr(UpdateChecker.getCurrentVersion()));
        update.addProperty("currentVersion", safeStr(UpdateChecker.getCurrentVersion()));
        update.addProperty("releaseUrl", safeStr(UpdateChecker.getReleaseUrl()));
        update.addProperty("canAutoUpdate", UpdateChecker.canAutoUpdate());
        update.addProperty("status", UpdateChecker.getAutoUpdateStatus().name());
        update.addProperty("progress", UpdateChecker.getDownloadProgress());
        update.addProperty("downloadedBytes", UpdateChecker.getDownloadedBytes());
        update.addProperty("totalBytes", UpdateChecker.getTotalBytes());
        update.addProperty("error", safeStr(UpdateChecker.getAutoUpdateError()));
        update.addProperty("assetName", safeStr(UpdateChecker.getDownloadAssetName()));
        root.add("update", update);

        // Sync status (from CinemaModClient #17)
        boolean connected = mc != null && mc.level != null && mc.player != null && mc.getConnection() != null;
        int screenCount = modClient != null ? modClient.getScreenCount() : 0;
        int activeScreenCount = 0;
        if (modClient != null && modClient.getScreenManager() != null) {
            for (Screen sc : modClient.getScreenManager().getScreens()) {
                if (sc.hasBrowser()) {
                    activeScreenCount++;
                }
            }
        }
        JsonObject sync = new JsonObject();
        sync.addProperty("connected", connected);
        sync.addProperty("screensReceived", modClient != null && modClient.hasReceivedScreens());
        sync.addProperty("screenCount", screenCount);
        sync.addProperty("activeScreenCount", activeScreenCount);
        sync.addProperty("cinemaServerActive", modClient != null && modClient.isCinemaServerActive());
        sync.addProperty("screenSyncStatus", modClient != null ? safeStr(modClient.getScreenSyncStatus()) : "");
        root.add("sync", sync);

        // Now playing
        Screen active = activeScreen();
        Video video = active != null ? active.getVideo() : null;
        VideoInfo npInfo = video != null ? video.getVideoInfo() : null;
        if (npInfo == null) {
            root.add("nowPlaying", JsonNull.INSTANCE);
        } else {
            JsonObject np = new JsonObject();
            np.addProperty("service", serviceName(npInfo));
            np.addProperty("id", safeStr(npInfo.getId()));
            np.addProperty("title", safeStr(npInfo.getTitle()));
            np.addProperty("poster", safeStr(npInfo.getPoster()));
            np.addProperty("thumbnailUrl", safeStr(npInfo.getThumbnailUrl()));
            np.addProperty("durationSeconds", npInfo.getDurationSeconds());
            np.addProperty("elapsedSeconds", active.getElapsedSeconds());
            np.addProperty("livestream", npInfo.isLivestream());
            np.addProperty("paused", active.isPaused());
            np.addProperty("owned", OwnedVideoTracker.isOwnedByLocalPlayer(npInfo));
            np.addProperty("playbackState", active.getPlaybackState().name());
            np.addProperty("playbackError", safeStr(active.getLastErrorMessage()));
            np.addProperty("recoveryAttempts", active.getRecoveryAttempts());
            np.addProperty("softSuspended", active.isSoftSuspended());
            root.add("nowPlaying", np);
        }

        // Queue
        JsonArray queueArr = new JsonArray();
        if (modClient != null && modClient.getVideoQueue() != null) {
            List<QueuedVideo> queued = modClient.getVideoQueue().getVideos();
            Collections.sort(queued);
            for (QueuedVideo qv : queued) {
                VideoInfo info = qv.getVideoInfo();
                if (info == null) continue;
                JsonObject item = new JsonObject();
                item.addProperty("service", serviceName(info));
                item.addProperty("id", safeStr(info.getId()));
                item.addProperty("title", safeStr(info.getTitle()));
                item.addProperty("poster", safeStr(info.getPoster()));
                item.addProperty("thumbnailUrl", safeStr(info.getThumbnailUrl()));
                item.addProperty("durationSeconds", info.getDurationSeconds());
                item.addProperty("durationString", info.isLivestream() ? "LIVE" : safeStr(info.getDurationString()));
                item.addProperty("livestream", info.isLivestream());
                item.addProperty("score", qv.getScore());
                item.addProperty("clientState", qv.getClientState());
                item.addProperty("owner", qv.isOwner());
                queueArr.add(item);
            }
        }
        root.add("queue", queueArr);

        // History
        JsonArray historyArr = new JsonArray();
        if (modClient != null && modClient.getVideoListManager() != null && modClient.getVideoListManager().getHistory() != null) {
            for (VideoListEntry entry : modClient.getVideoListManager().getHistory().getVideos()) {
                VideoInfo info = entry.getVideoInfo();
                if (info == null) continue;
                JsonObject item = new JsonObject();
                item.addProperty("service", serviceName(info));
                item.addProperty("id", safeStr(info.getId()));
                item.addProperty("title", safeStr(info.getTitle()));
                item.addProperty("poster", safeStr(info.getPoster()));
                item.addProperty("thumbnailUrl", safeStr(info.getThumbnailUrl()));
                item.addProperty("durationSeconds", info.getDurationSeconds());
                item.addProperty("lastRequested", entry.getLastRequested());
                item.addProperty("timesRequested", entry.getTimesRequested());
                historyArr.add(item);
            }
        }
        root.add("history", historyArr);

        // Settings
        JsonObject sObj = new JsonObject();
        sObj.addProperty("volume", settings.getVolume());
        sObj.addProperty("muteWhenAltTabbed", settings.isMuteWhenAltTabbed());
        sObj.addProperty("hideCrosshair", settings.isHideCrosshair());
        sObj.addProperty("browserResolution", settings.getBrowserResolution());
        sObj.addProperty("browserRefreshRate", settings.getBrowserRefreshRate());
        sObj.addProperty("ambientEnabled", settings.isAmbientEnabled());
        sObj.addProperty("ambientIntensity", settings.getAmbientIntensity());
        sObj.addProperty("ambientSpread", settings.getAmbientSpread());
        sObj.addProperty("ambientSidebars", settings.isAmbientSidebars());
        sObj.addProperty("hardwareAcceleration", settings.isHardwareAcceleration());
        sObj.addProperty("adguardDns", settings.isAdguardDns());
        sObj.addProperty("subtitlesEnabled", settings.isSubtitlesEnabled());
        sObj.addProperty("browserLanguage", settings.getBrowserLanguage());
        sObj.addProperty("maxAudioDistance", settings.getMaxAudioDistance());
        sObj.addProperty("backgroundPlayback", settings.isBackgroundPlayback());
        sObj.addProperty("unfocusedAudioMode", settings.getUnfocusedAudioMode());
        sObj.addProperty("unfocusedVolumeScale", settings.getUnfocusedVolumeScale());
        sObj.addProperty("outOfRangeMode", settings.getOutOfRangeMode());
        sObj.addProperty("distanceAudioAttenuation", settings.isDistanceAudioAttenuation());
        sObj.addProperty("backgroundLowFpsMode", settings.isBackgroundLowFpsMode());
        sObj.addProperty("maxBackgroundBrowsers", settings.getMaxBackgroundBrowsers());
        sObj.addProperty("checkUpdates", settings.isCheckUpdates());
        sObj.addProperty("uiTheme", settings.getUiTheme());
        sObj.addProperty("uiAccentColor", toHex(settings.getUiAccentColor()));
        sObj.addProperty("uiPanelBgColor", toHex(settings.getUiPanelBgColor()));
        sObj.addProperty("uiPanelAlpha", settings.getUiPanelAlpha());
        sObj.addProperty("uiShowNowPlaying", settings.isUiShowNowPlaying());
        sObj.addProperty("uiCompactMode", settings.isUiCompactMode());
        sObj.addProperty("uiFontStyle", settings.getUiFontStyle());
        sObj.addProperty("uiFontScale", settings.getUiFontScale());
        sObj.addProperty("uiCornerRadius", settings.getUiCornerRadius());
        sObj.addProperty("uiTextMode", settings.getUiTextMode());
        sObj.addProperty("uiTextColor", toHex(settings.getUiTextColor()));
        sObj.addProperty("uiScaleWidth", settings.getUiScaleWidth());
        sObj.addProperty("uiAccentBar", settings.isUiAccentBar());
        sObj.addProperty("uiOffsetX", settings.getUiOffsetX());
        sObj.addProperty("uiOffsetY", settings.getUiOffsetY());
        root.add("settings", sObj);

        // Settings bounds (single source of truth from VideoSettings)
        JsonObject bounds = new JsonObject();
        bounds.addProperty("ambientSpreadMin", VideoSettings.MIN_AMBIENT_SPREAD);
        bounds.addProperty("ambientSpreadMax", VideoSettings.MAX_AMBIENT_SPREAD);
        bounds.addProperty("uiCornerRadiusMin", VideoSettings.MIN_CORNER_RADIUS);
        bounds.addProperty("uiCornerRadiusMax", VideoSettings.MAX_CORNER_RADIUS);
        bounds.addProperty("uiScaleWidthMin", VideoSettings.MIN_SCALE_WIDTH);
        bounds.addProperty("uiScaleWidthMax", VideoSettings.MAX_SCALE_WIDTH);
        bounds.addProperty("maxBackgroundBrowsersMin", 0);
        bounds.addProperty("maxBackgroundBrowsersMax", 8);
        root.add("settingsBounds", bounds);

        // Presets
        JsonArray presetsArr = new JsonArray();
        for (String key : PRESET_KEYS) {
            JsonObject p = new JsonObject();
            p.addProperty("key", key);
            p.addProperty("bg", toHex(VideoSettings.presetBgColor(key)));
            p.addProperty("accent", toHex(VideoSettings.presetAccentColor(key)));
            p.addProperty("alpha", VideoSettings.presetAlpha(key));
            presetsArr.add(p);
        }
        root.add("presets", presetsArr);

        // Choices
        JsonObject choices = new JsonObject();
        JsonArray resArr = new JsonArray();
        for (int r : VideoSettings.RESOLUTIONS) resArr.add(r);
        choices.add("resolutions", resArr);

        JsonArray fpsArr = new JsonArray();
        for (int f : VideoSettings.REFRESH_RATES) fpsArr.add(f);
        choices.add("refreshRates", fpsArr);

        JsonArray distArr = new JsonArray();
        for (int d : VideoSettings.AUDIO_DISTANCES) distArr.add(d);
        choices.add("audioDistances", distArr);

        JsonArray langArr = new JsonArray();
        for (String l : VideoSettings.BROWSER_LANGUAGES) langArr.add(l);
        choices.add("browserLanguages", langArr);

        JsonArray fontArr = new JsonArray();
        for (String fs : VideoSettings.UI_FONT_STYLES) fontArr.add(fs);
        choices.add("fontStyles", fontArr);

        JsonArray unfocusedArr = new JsonArray();
        for (String m : VideoSettings.UNFOCUSED_AUDIO_MODES) unfocusedArr.add(m);
        choices.add("unfocusedAudioModes", unfocusedArr);

        JsonArray outOfRangeArr = new JsonArray();
        for (String m : VideoSettings.OUT_OF_RANGE_MODES) outOfRangeArr.add(m);
        choices.add("outOfRangeModes", outOfRangeArr);
        root.add("choices", choices);

        return GSON.toJson(root);
    }

    static String normalizeRoute(@Nullable String route) {
        if (route == null) return "queue";
        return switch (route.toLowerCase(Locale.ROOT)) {
            case "settings" -> "settings";
            case "theme" -> "theme";
            case "history" -> "history";
            default -> "queue";
        };
    }

    @Nullable
    private static Screen activeScreen() {
        CinemaModClient modClient = CinemaModClient.getInstance();
        return modClient != null && modClient.getScreenManager() != null
                ? modClient.getScreenManager().getPrimaryActiveScreen()
                : null;
    }

    private static void sendCommand(Minecraft mc, String cmd) {
        if (mc != null && mc.player != null && mc.player.connection != null) {
            mc.player.connection.sendCommand(cmd);
        }
    }

    @Nullable
    private static VideoInfo findQueuedVideoInfo(@Nullable CinemaModClient modClient, String service, String id) {
        if (modClient == null || modClient.getVideoQueue() == null
                || service == null || service.isEmpty() || id == null || id.isEmpty()) {
            return null;
        }
        for (QueuedVideo qv : modClient.getVideoQueue().getVideos()) {
            VideoInfo info = qv.getVideoInfo();
            if (info != null && id.equals(info.getId()) && service.equalsIgnoreCase(serviceName(info))) {
                return info;
            }
        }
        return null;
    }

    @Nullable
    private static VideoInfo findHistoryVideoInfo(@Nullable CinemaModClient modClient, String service, String id) {
        if (modClient == null || modClient.getVideoListManager() == null
                || service == null || service.isEmpty() || id == null || id.isEmpty()) {
            return null;
        }
        for (VideoListEntry entry : modClient.getVideoListManager().getHistory().getVideos()) {
            VideoInfo info = entry.getVideoInfo();
            if (info != null && id.equals(info.getId()) && service.equalsIgnoreCase(serviceName(info))) {
                return info;
            }
        }
        return null;
    }

    private static String getLocale(@Nullable Minecraft mc) {
        try {
            if (mc != null && mc.getLanguageManager() != null && mc.getLanguageManager().getSelected() != null) {
                return mc.getLanguageManager().getSelected();
            }
        } catch (Throwable ignored) {
        }
        return "ko_kr";
    }

    private static String formatKeybind(@Nullable KeyMapping mapping, String fallback) {
        if (mapping == null) return fallback;
        try {
            String name = mapping.getTranslatedKeyMessage().getString();
            return (name != null && !name.isBlank()) ? name : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static String serviceName(VideoInfo info) {
        return info.getVideoService() != null && info.getVideoService().getName() != null
                ? info.getVideoService().getName()
                : "";
    }

    private static String toHex(int rgb) {
        return String.format(Locale.ROOT, "#%06X", rgb & 0xFFFFFF);
    }

    private static int parseColor(JsonElement val, int fallback) {
        if (val.isJsonPrimitive() && val.getAsJsonPrimitive().isNumber()) {
            return val.getAsInt() & 0xFFFFFF;
        }
        String raw = val.getAsString().trim();
        if (raw.startsWith("#")) {
            raw = raw.substring(1);
        }
        if (raw.length() == 3) {
            char r = raw.charAt(0), g = raw.charAt(1), b = raw.charAt(2);
            raw = "" + r + r + g + g + b + b;
        }
        try {
            return Integer.parseInt(raw, 16) & 0xFFFFFF;
        } catch (NumberFormatException ignored) {
            return fallback & 0xFFFFFF;
        }
    }

    private static boolean asBool(JsonElement el) {
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isBoolean()) {
            return el.getAsBoolean();
        }
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isNumber()) {
            return el.getAsInt() != 0;
        }
        return Boolean.parseBoolean(el.getAsString());
    }

    private static String getString(JsonObject obj, String key, String fallback) {
        JsonElement el = obj.get(key);
        return (el != null && !el.isJsonNull() && el.isJsonPrimitive()) ? el.getAsString() : fallback;
    }

    private static boolean getBoolean(JsonObject obj, String key, boolean fallback) {
        JsonElement el = obj.get(key);
        return (el != null && !el.isJsonNull()) ? asBool(el) : fallback;
    }

    private static int getInt(JsonObject obj, String key, int fallback) {
        JsonElement el = obj.get(key);
        try {
            return (el != null && !el.isJsonNull() && el.isJsonPrimitive()) ? el.getAsInt() : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static double getDouble(JsonObject obj, String key, double fallback) {
        JsonElement el = obj.get(key);
        try {
            return (el != null && !el.isJsonNull() && el.isJsonPrimitive()) ? el.getAsDouble() : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static String safeStr(@Nullable String s) {
        return s != null ? s : "";
    }

    private static String okJson() {
        return "{\"ok\":true}";
    }

    private static String errorJson(String message) {
        JsonObject obj = new JsonObject();
        obj.addProperty("ok", false);
        obj.addProperty("error", message);
        return GSON.toJson(obj);
    }

    private static void safeSuccess(CefQueryCallback callback, String json) {
        try {
            if (callback != null) {
                callback.success(json);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void safeFail(CefQueryCallback callback, int code, String message) {
        try {
            if (callback != null) {
                callback.failure(code, message);
            }
        } catch (Throwable ignored) {
        }
    }

}
