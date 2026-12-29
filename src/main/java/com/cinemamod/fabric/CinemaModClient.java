package com.cinemamod.fabric;

import com.cinemamod.fabric.block.PreviewScreenBlock;
import com.cinemamod.fabric.block.PreviewScreenBlockEntity;
import com.cinemamod.fabric.block.ScreenBlock;
import com.cinemamod.fabric.block.ScreenBlockEntity;
import com.cinemamod.fabric.block.render.PreviewScreenBlockEntityRenderer;
import com.cinemamod.fabric.block.render.RenderUtil;
import com.cinemamod.fabric.block.render.ScreenBlockEntityRenderer;
import com.cinemamod.fabric.block.render.WorldScreenRenderer;
import com.cinemamod.fabric.cef.CefUtil;
import com.cinemamod.fabric.gui.CinemaUiManager;
import com.cinemamod.fabric.gui.UiTheme;
import com.cinemamod.fabric.gui.VideoQueueScreen;
import com.cinemamod.fabric.gui.VideoRequestBrowser;
import com.cinemamod.fabric.screen.PreviewScreenManager;
import com.cinemamod.fabric.screen.Screen;
import com.cinemamod.fabric.screen.ScreenManager;
import com.cinemamod.fabric.service.VideoServiceManager;
import com.cinemamod.fabric.util.ImageUtil;
import com.cinemamod.fabric.util.NetworkUtil;
import com.cinemamod.fabric.util.NtpTimeSync;
import com.cinemamod.fabric.util.OwnedVideoTracker;
import com.cinemamod.fabric.util.UpdateChecker;
import com.cinemamod.fabric.video.list.VideoListManager;
import com.cinemamod.fabric.video.queue.VideoQueue;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.io.IOException;
import java.util.Objects;

public class CinemaModClient implements ClientModInitializer {

    public static final KeyMapping.Category KEYBIND_CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath(CinemaMod.MODID, "keybinds"));

    private static final int[] READY_BACKOFF_TICKS = {10, 80, 140, 200, 200};

    private static CinemaModClient instance;

    public static CinemaModClient getInstance() {
        return instance;
    }

    private VideoServiceManager videoServiceManager;
    private ScreenManager screenManager;
    private PreviewScreenManager previewScreenManager;
    private VideoSettings videoSettings;
    private VideoListManager videoListManager;
    private VideoQueue videoQueue;
    private KeyMapping quickMuteKey;
    private KeyMapping reloadVideoKey;
    private volatile boolean servicesReceived = false;
    private volatile boolean screensReceived = false;
    private volatile boolean cinemaPacketSeen = false;
    private int readyRetryTicks = -1;
    private int readyRetryAttempt = 0;
    private int proximityTickCounter = 0;
    private boolean lastWindowActive = true;
    private ResourceKey<Level> lastDimension = null;

    public VideoServiceManager getVideoServiceManager() {
        return videoServiceManager;
    }

    public ScreenManager getScreenManager() {
        return screenManager;
    }

    public PreviewScreenManager getPreviewScreenManager() {
        return previewScreenManager;
    }

    public VideoSettings getVideoSettings() {
        return videoSettings;
    }

    public VideoListManager getVideoListManager() {
        return videoListManager;
    }

    public VideoQueue getVideoQueue() {
        return videoQueue;
    }

    public KeyMapping getQuickMuteKey() {
        return quickMuteKey;
    }

    public KeyMapping getReloadVideoKey() {
        return reloadVideoKey;
    }

    public boolean hasReceivedScreens() {
        return screensReceived;
    }

    public void markCinemaPacketSeen() {
        cinemaPacketSeen = true;
    }

    public boolean hasSeenCinemaPacket() {
        return cinemaPacketSeen;
    }

    public int getScreenCount() {
        return screenManager != null ? screenManager.getScreens().size() : 0;
    }

    public boolean isCinemaServerActive() {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.level == null || client.player == null || client.getConnection() == null) {
            return false;
        }
        if (servicesReceived || screensReceived || cinemaPacketSeen || NetworkUtil.hasPendingLoads()) {
            return true;
        }
        if (screenManager != null && (screenManager.hasActiveScreen() || !screenManager.getScreens().isEmpty())) {
            return true;
        }
        if (previewScreenManager != null && !previewScreenManager.getPreviewScreens().isEmpty()) {
            return true;
        }
        return videoQueue != null && !videoQueue.getVideos().isEmpty();
    }

    public String getScreenSyncStatus() {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.level == null || client.getConnection() == null) {
            return "연결 안 됨";
        }
        int total = getScreenCount();
        int active = 0;
        if (screenManager != null) {
            for (Screen s : screenManager.getScreens()) {
                if (s.hasBrowser()) {
                    active++;
                }
            }
        }
        if (screensReceived) {
            return "동기화 완료 (스크린 " + total + "개, 재생 중 " + active + "개)";
        }
        if (NetworkUtil.hasPendingLoads()) {
            return "스크린 동기화 복구 중 (대기 영상 " + NetworkUtil.getPendingLoadCount() + "개)";
        }
        if (readyRetryTicks > 0) {
            return "스크린 동기화 재시도 중 (" + (readyRetryAttempt + 1) + "/" + READY_BACKOFF_TICKS.length + ")";
        }
        return servicesReceived ? "스크린 응답 대기 중" : "시네마 서버 응답 없음";
    }

    public void onServicesPacketReceived(int count) {
        servicesReceived = true;
        if (screenManager != null && videoServiceManager != null) {
            screenManager.upgradeFallbackVideos(videoServiceManager);
        }
    }

    public void onScreensPacketReceived(int count) {
        screensReceived = true;
        readyRetryTicks = -1;
        readyRetryAttempt = 0;
    }

    public void resyncScreens() {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.getConnection() == null) {
            return;
        }
        screensReceived = false;
        readyRetryAttempt = 0;
        readyRetryTicks = READY_BACKOFF_TICKS[0];
        NetworkUtil.sendClientReadyPacket();
        NetworkUtil.requestChannelReRegistration(true);
        CinemaMod.LOGGER.info("[CinemaMod] Manual screen resync requested");
    }

    public void resyncScreensIfNeeded() {
        if (!screensReceived) {
            if (readyRetryTicks <= 0) {
                resyncScreens();
            } else {
                NetworkUtil.requestChannelReRegistration(false);
            }
        }
    }

    private void scheduleReadyRetry(boolean sendNow) {
        screensReceived = false;
        readyRetryAttempt = 0;
        readyRetryTicks = READY_BACKOFF_TICKS[0];
        if (sendNow) {
            NetworkUtil.sendClientReadyPacket();
        }
    }

    public void cleanupAllSessions() {
        servicesReceived = false;
        screensReceived = false;
        cinemaPacketSeen = false;
        readyRetryTicks = -1;
        readyRetryAttempt = 0;
        lastDimension = null;
        NetworkUtil.clearPendingLoads();
        NtpTimeSync.resetServerSkew();
        if (screenManager != null) {
            screenManager.unloadAll();
        }
        if (previewScreenManager != null) {
            previewScreenManager.unloadAll();
        }
        VideoRequestBrowser.forceCloseIfOpen();
        if (videoServiceManager != null) {
            videoServiceManager.unregisterAll();
        }
        if (videoListManager != null) {
            videoListManager.reset();
        }
        if (videoQueue != null) {
            videoQueue.clear();
        }
        OwnedVideoTracker.clear();
        ImageUtil.clearCache();
        CinemaUiManager.resetBridgeCache();
    }

    @Override
    public void onInitializeClient() {
        instance = this;

        ScreenBlock.register();
        ScreenBlockEntity.register();
        ScreenBlockEntityRenderer.register();

        PreviewScreenBlock.register();
        PreviewScreenBlockEntity.register();
        PreviewScreenBlockEntityRenderer.register();

        RenderUtil.ensurePipelinesInitialized();
        NetworkUtil.registerPayloadsAndReceivers();

        videoServiceManager = new VideoServiceManager();
        screenManager = new ScreenManager();
        previewScreenManager = new PreviewScreenManager();
        videoSettings = new VideoSettings();
        videoListManager = new VideoListManager();
        videoQueue = new VideoQueue();

        screenManager.registerChunkListener();
        previewScreenManager.registerChunkListener();

        try {
            videoSettings.load();
        } catch (IOException e) {
            CinemaMod.LOGGER.warning("Could not load video settings: " + e.getMessage());
        }

        // Track local /rq, /request, /rqlist commands to identify self-requested videos
        ClientSendMessageEvents.COMMAND.register(OwnedVideoTracker::onLocalRequestCommand);

        // Start async NTP sync for accurate playback position and check for updates
        NtpTimeSync.syncAsync();
        UpdateChecker.checkAsync();

        // Render screens & preview screens directly in world without entity/block culling issues
        LevelRenderEvents.COLLECT_SUBMITS.register(WorldScreenRenderer::render);

        // Hide crosshair while a screen is playing if configured
        HudElementRegistry.replaceElement(VanillaHudElements.CROSSHAIR, original -> (graphics, deltaTracker) -> {
            if (!(screenManager.hasActiveScreen() && videoSettings.isHideCrosshair())) {
                original.extractRenderState(graphics, deltaTracker);
            }
        });

        // Subtle non-intrusive mini status HUD pill (auto-hidden during normal playback)
        HudElementRegistry.addLast(
                Identifier.fromNamespaceAndPath(CinemaMod.MODID, "playback_status_badge"),
                (graphics, deltaTracker) -> renderStatusHudBadge(graphics)
        );

        // Optional convenience keybinds (unbound by default)
        quickMuteKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.cinemamod.quick_mute",
                InputConstants.Type.KEYBOARD,
                InputConstants.UNKNOWN.getValue(),
                KEYBIND_CATEGORY
        ));
        reloadVideoKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.cinemamod.reload_video",
                InputConstants.Type.KEYBOARD,
                InputConstants.UNKNOWN.getValue(),
                KEYBIND_CATEGORY
        ));

        registerClientCommands();

        // Tick watchdog: window focus tracking, proximity/background policy, playback watchdogs, handshake retries
        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            boolean windowActive = client.isWindowActive();
            if (windowActive != lastWindowActive) {
                lastWindowActive = windowActive;
                if (screenManager != null) {
                    screenManager.onWindowFocusChanged(windowActive);
                }
            }

            boolean connected = client.level != null && client.player != null && client.getConnection() != null;
            if (!connected) {
                if (screenManager.hasActiveScreen() || !screenManager.getScreens().isEmpty()
                        || VideoRequestBrowser.hasOpenBrowser() || servicesReceived || screensReceived) {
                    cleanupAllSessions();
                }
                return;
            }

            ResourceKey<Level> currentDim = client.level.dimension();
            if (lastDimension != null && !Objects.equals(lastDimension, currentDim)) {
                screenManager.unloadAll();
                previewScreenManager.unloadAll();
                NetworkUtil.clearPendingLoads();
                scheduleReadyRetry(false);
            }
            lastDimension = currentDim;

            NetworkUtil.tickChannelReRegistration(client);

            if (!screensReceived && readyRetryTicks > 0) {
                readyRetryTicks--;
                if (readyRetryTicks == 0) {
                    if (readyRetryAttempt < READY_BACKOFF_TICKS.length) {
                        NetworkUtil.sendClientReadyPacket();
                        if (readyRetryAttempt < 2 || NetworkUtil.hasPendingLoads()) {
                            NetworkUtil.requestChannelReRegistration(false);
                        }
                        CinemaMod.LOGGER.info("[CinemaMod] Retrying client_ready handshake (attempt "
                                + (readyRetryAttempt + 1) + "/" + READY_BACKOFF_TICKS.length + ")");
                        readyRetryAttempt++;
                        readyRetryTicks = (readyRetryAttempt < READY_BACKOFF_TICKS.length)
                                ? READY_BACKOFF_TICKS[readyRetryAttempt]
                                : -1;
                    }
                }
            }

            proximityTickCounter++;
            if (proximityTickCounter >= 10) {
                proximityTickCounter = 0;
                if (!screensReceived && NetworkUtil.hasPendingLoads()
                        && NetworkUtil.getOldestPendingLoadAgeMs(System.currentTimeMillis()) >= 2000L) {
                    NetworkUtil.tryHydratePendingLoadsFromCache(this, VideoServiceManager.resolveServerHost());
                }
                screenManager.tickProximityCheck(client);
                screenManager.tickWatchdogs(System.currentTimeMillis());
            }

            if (client.gui.screen() == null) {
                while (quickMuteKey != null && quickMuteKey.consumeClick()) {
                    boolean mutedNow = screenManager.toggleQuickMuteAll();
                    client.player.sendOverlayMessage(Component.literal(
                            mutedNow ? "[CinemaMod] 빠른 음소거 켜짐" : "[CinemaMod] 빠른 음소거 해제됨"
                    ).withStyle(mutedNow ? ChatFormatting.YELLOW : ChatFormatting.GREEN));
                }
                while (reloadVideoKey != null && reloadVideoKey.consumeClick()) {
                    Screen active = screenManager.getPrimaryActiveScreen();
                    if (active != null && active.getVideo() != null) {
                        active.reload();
                        client.player.sendOverlayMessage(Component.literal("[CinemaMod] 현재 영상을 다시 불러오는 중...")
                                .withStyle(ChatFormatting.AQUA));
                    }
                }
            } else {
                while (quickMuteKey != null && quickMuteKey.consumeClick()) {
                    // drain when GUI open
                }
                while (reloadVideoKey != null && reloadVideoKey.consumeClick()) {
                    // drain when GUI open
                }
            }

            if (screenManager.hasActiveScreen() && client.options != null) {
                while (client.options.keyDrop.consumeClick()) {
                    // swallow accidental Q-drops while watching
                }
            }
        });

        // Notify server immediately on join and retry with backoff until SCREENS sync arrives
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> client.execute(() -> {
            lastDimension = client.level != null ? client.level.dimension() : null;
            if (!screensReceived) {
                scheduleReadyRetry(true);
            }
            UpdateChecker.notifyPlayerOnce(client);
        }));

        // Cleanup everything cleanly on server disconnect
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(this::cleanupAllSessions));

        // Dispose JCEF UI and browser sessions cleanly on game exit, then launch staged self-update if pending
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            cleanupAllSessions();
            try {
                CinemaUiManager.dispose();
            } catch (Throwable ignored) {
            }
            CefUtil.dispose();
            UpdateChecker.launchStagedSwapIfPending();
        });

        VideoQueueScreen.registerKeyInput();
        VideoRequestBrowser.registerKeyInput();
    }

    private void registerClientCommands() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommands.literal("cmclient")
                        .then(ClientCommands.literal("update").executes(ctx -> {
                            UpdateChecker.startAutoUpdate();
                            ctx.getSource().sendFeedback(Component.literal("[CinemaMod] 자동 업데이트 확인/다운로드를 시작했습니다.")
                                    .withStyle(ChatFormatting.AQUA));
                            return 1;
                        }))
                        .then(ClientCommands.literal("update-restart").executes(ctx -> {
                            ctx.getSource().sendFeedback(Component.literal("[CinemaMod] 업데이트 적용을 위해 클라이언트를 종료합니다...")
                                    .withStyle(ChatFormatting.YELLOW));
                            UpdateChecker.requestExitAndApplyUpdate();
                            return 1;
                        }))
                        .then(ClientCommands.literal("reload").executes(ctx -> {
                            Screen active = screenManager != null ? screenManager.getPrimaryActiveScreen() : null;
                            if (active == null || active.getVideo() == null) {
                                ctx.getSource().sendError(Component.literal("[CinemaMod] 다시 불러올 활성 영상이 없습니다."));
                                return 0;
                            }
                            active.reload();
                            ctx.getSource().sendFeedback(Component.literal("[CinemaMod] 현재 영상을 다시 불러오는 중입니다.")
                                    .withStyle(ChatFormatting.GREEN));
                            return 1;
                        }))
                        .then(ClientCommands.literal("mute").executes(ctx -> {
                            if (screenManager == null) {
                                return 0;
                            }
                            boolean mutedNow = screenManager.toggleQuickMuteAll();
                            ctx.getSource().sendFeedback(Component.literal(
                                    mutedNow ? "[CinemaMod] 시네마 빠른 음소거: ON" : "[CinemaMod] 시네마 빠른 음소거: OFF"
                            ).withStyle(mutedNow ? ChatFormatting.YELLOW : ChatFormatting.GREEN));
                            return 1;
                        }))
                        .then(ClientCommands.literal("resync").executes(ctx -> {
                            resyncScreens();
                            ctx.getSource().sendFeedback(Component.literal("[CinemaMod] 스크린 동기화를 다시 요청했습니다.")
                                    .withStyle(ChatFormatting.AQUA));
                            return 1;
                        }))
                        .then(ClientCommands.literal("status").executes(ctx -> {
                            String syncStatus = getScreenSyncStatus();
                            Screen primary = screenManager != null ? screenManager.getPrimaryActiveScreen() : null;
                            String playbackInfo = primary != null
                                    ? primary.getPlaybackState().name()
                                            + (primary.isSoftSuspended() ? " (백그라운드)" : "")
                                            + (!primary.getLastErrorMessage().isEmpty() ? " [" + primary.getLastErrorMessage() + "]" : "")
                                    : "없음";
                            String bgSummary = videoSettings != null
                                    ? "백그라운드=" + (videoSettings.isBackgroundPlayback() ? "ON" : "OFF")
                                            + ", 포커스이탈=" + videoSettings.getUnfocusedAudioMode()
                                            + ", 범위이탈=" + videoSettings.getOutOfRangeMode()
                                            + ", 최대백그라운드=" + videoSettings.getMaxBackgroundBrowsers()
                                    : "설정 없음";
                            String updateStatus = String.valueOf(UpdateChecker.getAutoUpdateStatus());
                            String updateSummary = UpdateChecker.isUpdateAvailable()
                                    ? "업데이트 있음 (" + UpdateChecker.getLatestVersion() + ", 상태=" + updateStatus + ")"
                                    : "최신 버전 (상태=" + updateStatus + ")";
                            boolean quickMuted = screenManager != null && screenManager.isQuickMuted();

                            ctx.getSource().sendFeedback(Component.literal("[CinemaMod] 상태 요약")
                                    .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
                            ctx.getSource().sendFeedback(Component.literal(" - 동기화: " + syncStatus));
                            ctx.getSource().sendFeedback(Component.literal(" - 재생 상태: " + playbackInfo
                                    + (quickMuted ? " [빠른음소거]" : "")));
                            ctx.getSource().sendFeedback(Component.literal(" - 정책: " + bgSummary));
                            ctx.getSource().sendFeedback(Component.literal(" - 업데이트: " + updateSummary));
                            return 1;
                        }))
                )
        );
    }

    private void renderStatusHudBadge(GuiGraphicsExtractor graphics) {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.level == null || client.player == null || client.gui.screen() != null) {
            return;
        }
        if (screenManager == null) {
            return;
        }

        Screen target = selectBadgeScreen();
        String label;
        int dotColor;
        if (target == null) {
            if (!NetworkUtil.hasPendingLoads()) {
                return;
            }
            label = "스크린 동기화 재시도 중...";
            dotColor = 0xFF38BDF8;
        } else {
            Screen.PlaybackState state = target.getPlaybackState();
            switch (state) {
                case LOADING -> {
                    label = "시네마 로딩 중...";
                    dotColor = 0xFF38BDF8;
                }
                case BUFFERING -> {
                    label = "버퍼링 중...";
                    dotColor = 0xFFF59E0B;
                }
                case RECOVERING -> {
                    label = "재생 복구 중 (" + target.getRecoveryAttempts() + "/3)...";
                    dotColor = 0xFFFB923C;
                }
                case ERROR -> {
                    String err = target.getLastErrorMessage();
                    label = err.isEmpty() ? "재생 오류 (/cmclient reload)" : "재생 오류: " + err;
                    dotColor = 0xFFEF4444;
                }
                case SOFT_SUSPENDED -> {
                    if (videoSettings == null || !"keep".equalsIgnoreCase(videoSettings.getOutOfRangeMode())) {
                        return;
                    }
                    label = "백그라운드 오디오 재생 중";
                    dotColor = 0xFF22C55E;
                }
                default -> {
                    return;
                }
            }
        }

        int screenW = graphics.guiWidth();
        int screenH = graphics.guiHeight();
        int textW = UiTheme.width(client.font, label);
        int pillW = Math.min(screenW - 20, textW + 24);
        int pillH = 16;
        int x = Math.max(8, screenW - pillW - 8);
        int y = Math.max(8, screenH - pillH - 8);

        UiTheme.drawPill(graphics, x, y, pillW, pillH, 0xB8101218, 0x48FFFFFF);
        graphics.fill(x + 7, y + 6, x + 11, y + 10, dotColor);
        String trimmed = UiTheme.trim(client.font, label, pillW - 18);
        UiTheme.drawText(graphics, client.font, trimmed, x + 15, y + UiTheme.textOffsetY(pillH), 0xFFF3F4F6);
    }

    private Screen selectBadgeScreen() {
        Screen primary = screenManager.getPrimaryActiveScreen();
        if (primary != null && isBadgeVisibleState(primary)) {
            return primary;
        }
        for (Screen s : screenManager.getScreens()) {
            if (isBadgeVisibleState(s)) {
                return s;
            }
        }
        return null;
    }

    private boolean isBadgeVisibleState(Screen s) {
        if (s == null || s.getVideo() == null) {
            return false;
        }
        Screen.PlaybackState st = s.getPlaybackState();
        if (st == Screen.PlaybackState.LOADING
                || st == Screen.PlaybackState.BUFFERING
                || st == Screen.PlaybackState.RECOVERING
                || st == Screen.PlaybackState.ERROR) {
            return true;
        }
        return st == Screen.PlaybackState.SOFT_SUSPENDED
                && videoSettings != null
                && "keep".equalsIgnoreCase(videoSettings.getOutOfRangeMode());
    }

}
