package com.cinemamod.fabric.util;

import com.cinemamod.fabric.CinemaMod;
import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.VideoSettings;
import com.cinemamod.fabric.gui.CinemaUiManager;
import com.cinemamod.fabric.gui.VideoQueueScreen;
import com.cinemamod.fabric.screen.PreviewScreen;
import com.cinemamod.fabric.screen.PreviewScreenManager;
import com.cinemamod.fabric.screen.Screen;
import com.cinemamod.fabric.service.VideoService;
import com.cinemamod.fabric.service.VideoServiceManager;
import com.cinemamod.fabric.video.Video;
import com.cinemamod.fabric.video.VideoInfo;
import com.cinemamod.fabric.video.list.VideoList;
import com.cinemamod.fabric.video.list.VideoListEntry;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class NetworkUtil {

    private static final long PENDING_LOAD_TTL_MS = 30_000L;
    private static final long RE_REGISTER_COOLDOWN_MS = 4000L;
    private static final List<Identifier> SYNC_TRIGGER_CHANNELS = List.of(
            Identifier.fromNamespaceAndPath(CinemaMod.MODID, "services"),
            Identifier.fromNamespaceAndPath(CinemaMod.MODID, "screens"),
            Identifier.fromNamespaceAndPath(CinemaMod.MODID, "load_screen")
    );
    private static final List<Identifier> ALL_S2C_CHANNELS = List.of(
            Identifier.fromNamespaceAndPath(CinemaMod.MODID, "services"),
            Identifier.fromNamespaceAndPath(CinemaMod.MODID, "screens"),
            Identifier.fromNamespaceAndPath(CinemaMod.MODID, "load_screen"),
            Identifier.fromNamespaceAndPath(CinemaMod.MODID, "unload_screen"),
            Identifier.fromNamespaceAndPath(CinemaMod.MODID, "update_preview_screen"),
            Identifier.fromNamespaceAndPath(CinemaMod.MODID, "open_settings_screen"),
            Identifier.fromNamespaceAndPath(CinemaMod.MODID, "open_history_screen"),
            Identifier.fromNamespaceAndPath(CinemaMod.MODID, "open_playlists_screen"),
            Identifier.fromNamespaceAndPath(CinemaMod.MODID, "video_list_history_split"),
            Identifier.fromNamespaceAndPath(CinemaMod.MODID, "video_list_playlist_split"),
            Identifier.fromNamespaceAndPath(CinemaMod.MODID, "video_queue_state"),
            Identifier.fromNamespaceAndPath(CinemaMod.MODID, "set_volume"),
            Identifier.fromNamespaceAndPath(CinemaMod.MODID, "set_ambient")
    );

    public static List<Identifier> getAllS2CChannels() {
        return ALL_S2C_CHANNELS;
    }

    public static RegistrationPayload buildEarlyRegisterPayload() {
        return new RegistrationPayload(RegistrationPayload.REGISTER, ALL_S2C_CHANNELS);
    }

    public static void sendEarlyChannelRegistration(ClientPacketListener listener) {
        if (listener == null) {
            return;
        }
        try {
            listener.send(new ServerboundCustomPayloadPacket(buildEarlyRegisterPayload()));
            CinemaMod.LOGGER.info("[CinemaMod] Sent early PLAY minecraft:register for "
                    + ALL_S2C_CHANNELS.size() + " channels (before world/shader load)");
        } catch (Throwable t) {
            CinemaMod.LOGGER.warning("[CinemaMod] Failed to send early PLAY minecraft:register: " + t.getMessage());
        }
    }
    private static final Map<BlockPos, PendingLoad> PENDING_LOADS = new ConcurrentHashMap<>();
    private static volatile int pendingReRegisterTicks = -1;
    private static volatile long lastReRegisterMs = 0L;

    private record PendingLoad(Video video, long createdAtMs) {}

    private NetworkUtil() {}

    public static void clearPendingLoads() {
        PENDING_LOADS.clear();
        resetChannelReRegistration();
    }

    public static void resetChannelReRegistration() {
        pendingReRegisterTicks = -1;
        lastReRegisterMs = 0L;
    }

    public static void requestChannelReRegistration(boolean force) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getConnection() == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (!force && (pendingReRegisterTicks > 0 || (now - lastReRegisterMs) < RE_REGISTER_COOLDOWN_MS)) {
            return;
        }
        try {
            mc.getConnection().send(new ServerboundCustomPayloadPacket(
                    new RegistrationPayload(RegistrationPayload.UNREGISTER, SYNC_TRIGGER_CHANNELS)));
            lastReRegisterMs = now;
            pendingReRegisterTicks = 2;
            CinemaMod.LOGGER.info("[CinemaMod] Triggering plugin channel re-registration (UNREGISTER -> REGISTER) for screen sync");
        } catch (Throwable t) {
            CinemaMod.LOGGER.warning("[CinemaMod] Failed to send channel UNREGISTER payload: " + t.getMessage());
        }
    }

    public static void tickChannelReRegistration(Minecraft mc) {
        if (pendingReRegisterTicks <= 0) {
            return;
        }
        pendingReRegisterTicks--;
        if (pendingReRegisterTicks == 0) {
            pendingReRegisterTicks = -1;
            if (mc != null && mc.getConnection() != null) {
                try {
                    mc.getConnection().send(new ServerboundCustomPayloadPacket(
                            new RegistrationPayload(RegistrationPayload.REGISTER, SYNC_TRIGGER_CHANNELS)));
                    CinemaMod.LOGGER.info("[CinemaMod] Sent plugin channel REGISTER payload for screen sync");
                } catch (Throwable t) {
                    CinemaMod.LOGGER.warning("[CinemaMod] Failed to send channel REGISTER payload: " + t.getMessage());
                }
            }
        }
    }

    public static boolean hasPendingLoads() {
        pruneExpiredPendingLoads(System.currentTimeMillis());
        return !PENDING_LOADS.isEmpty();
    }

    public static int getPendingLoadCount() {
        pruneExpiredPendingLoads(System.currentTimeMillis());
        return PENDING_LOADS.size();
    }

    public static long getOldestPendingLoadAgeMs(long nowMs) {
        pruneExpiredPendingLoads(nowMs);
        long oldest = Long.MAX_VALUE;
        for (PendingLoad pl : PENDING_LOADS.values()) {
            if (pl.createdAtMs() < oldest) {
                oldest = pl.createdAtMs();
            }
        }
        return oldest == Long.MAX_VALUE ? -1L : Math.max(0L, nowMs - oldest);
    }

    public static void enqueuePendingLoad(BlockPos pos, Video video, long createdAtMs) {
        if (pos == null || video == null) {
            return;
        }
        pruneExpiredPendingLoads(createdAtMs);
        PENDING_LOADS.put(pos, new PendingLoad(video, createdAtMs));
    }

    public static boolean tryHydratePendingLoadsFromCache(CinemaModClient cd, String host) {
        return tryHydratePendingLoadsFromCache(cd, ServerSyncCache.loadForHost(host), host);
    }

    public static boolean tryHydratePendingLoadsFromCache(CinemaModClient cd, Path cachePath, String host) {
        return tryHydratePendingLoadsFromCache(cd, ServerSyncCache.loadForHost(cachePath, host), host);
    }

    static boolean tryHydratePendingLoadsFromCache(CinemaModClient cd, ServerSyncCache.CachedServerSync cached, String host) {
        if (PENDING_LOADS.isEmpty() || cd == null || cd.hasReceivedScreens()) {
            return false;
        }
        pruneExpiredPendingLoads(System.currentTimeMillis());
        if (PENDING_LOADS.isEmpty() || cached == null || cached.safeScreens().isEmpty()) {
            return false;
        }
        boolean anyPosMatched = false;
        for (ServerSyncCache.CachedScreen cs : cached.safeScreens()) {
            if (cs != null && cs.isValid() && PENDING_LOADS.containsKey(new BlockPos(cs.x(), cs.y(), cs.z()))) {
                anyPosMatched = true;
                break;
            }
        }
        if (!anyPosMatched) {
            return false;
        }
        if (cd.getVideoServiceManager() != null) {
            for (ServerSyncCache.CachedService svc : cached.safeServices()) {
                if (svc != null && svc.name() != null && !cd.getVideoServiceManager().isRegistered(svc.name())) {
                    cd.getVideoServiceManager().register(svc.toVideoService());
                }
            }
        }
        int hydratedCount = 0;
        if (cd.getScreenManager() != null) {
            for (ServerSyncCache.CachedScreen cs : cached.safeScreens()) {
                if (cs == null || !cs.isValid()) {
                    continue;
                }
                BlockPos pos = new BlockPos(cs.x(), cs.y(), cs.z());
                if (cd.getScreenManager().getScreen(pos) == null) {
                    cd.getScreenManager().registerScreen(cs.toScreen());
                    hydratedCount++;
                }
            }
        }
        drainPendingLoads(cd);
        CinemaUiManager.notifyStateChanged();
        CinemaMod.LOGGER.info("[CinemaMod] Hydrated " + hydratedCount + " cached screens for host '"
                + host + "' to unblock pending LOAD_SCREEN");
        return true;
    }

    private static void pruneExpiredPendingLoads(long nowMs) {
        Iterator<Map.Entry<BlockPos, PendingLoad>> it = PENDING_LOADS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, PendingLoad> entry = it.next();
            if (nowMs - entry.getValue().createdAtMs() > PENDING_LOAD_TTL_MS) {
                it.remove();
            }
        }
    }

    private static void drainPendingLoads(CinemaModClient cd) {
        if (PENDING_LOADS.isEmpty() || cd == null) {
            return;
        }
        long nowMs = System.currentTimeMillis();
        pruneExpiredPendingLoads(nowMs);
        Iterator<Map.Entry<BlockPos, PendingLoad>> it = PENDING_LOADS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, PendingLoad> entry = it.next();
            Video video = entry.getValue().video();
            VideoInfo info = video != null ? video.getVideoInfo() : null;
            if (info == null) {
                it.remove();
                continue;
            }
            info.resolveService(cd.getVideoServiceManager());
            if (info.getVideoService() == null) {
                // Keep waiting until SERVICES registers this custom VideoService
                continue;
            }
            Screen screen = cd.getScreenManager() != null ? cd.getScreenManager().getScreen(entry.getKey()) : null;
            if (screen != null) {
                it.remove();
                CinemaMod.LOGGER.info("[CinemaMod] Applying queued LOAD_SCREEN on " + entry.getKey()
                        + ": " + info.getTitle() + " (" + info.getId() + ")");
                OwnedVideoTracker.onScreenVideoLoaded(info);
                screen.loadVideo(video);
            }
        }
    }

    public record RawPayload(CustomPacketPayload.Type<RawPayload> payloadType, byte[] data)
            implements CustomPacketPayload {

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return payloadType;
        }

        public FriendlyByteBuf toFriendlyBuf() {
            return new FriendlyByteBuf(Unpooled.wrappedBuffer(data));
        }
    }

    private static CustomPacketPayload.Type<RawPayload> registerS2C(String path) {
        CustomPacketPayload.Type<RawPayload> type =
                new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(CinemaMod.MODID, path));
        StreamCodec<RegistryFriendlyByteBuf, RawPayload> codec = StreamCodec.of(
                (buf, payload) -> buf.writeBytes(payload.data()),
                buf -> {
                    byte[] bytes = new byte[buf.readableBytes()];
                    buf.readBytes(bytes);
                    return new RawPayload(type, bytes);
                }
        );
        PayloadTypeRegistry.clientboundPlay().register(type, codec);
        return type;
    }

    private static CustomPacketPayload.Type<RawPayload> registerC2S(String path) {
        CustomPacketPayload.Type<RawPayload> type =
                new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(CinemaMod.MODID, path));
        StreamCodec<RegistryFriendlyByteBuf, RawPayload> codec = StreamCodec.of(
                (buf, payload) -> buf.writeBytes(payload.data()),
                buf -> {
                    byte[] bytes = new byte[buf.readableBytes()];
                    buf.readBytes(bytes);
                    return new RawPayload(type, bytes);
                }
        );
        PayloadTypeRegistry.serverboundPlay().register(type, codec);
        return type;
    }

    /* INCOMING (S2C) */
    private static CustomPacketPayload.Type<RawPayload> CHANNEL_SERVICES;
    private static CustomPacketPayload.Type<RawPayload> CHANNEL_SCREENS;
    private static CustomPacketPayload.Type<RawPayload> CHANNEL_LOAD_SCREEN;
    private static CustomPacketPayload.Type<RawPayload> CHANNEL_UNLOAD_SCREEN;
    private static CustomPacketPayload.Type<RawPayload> CHANNEL_UPDATE_PREVIEW_SCREEN;
    private static CustomPacketPayload.Type<RawPayload> CHANNEL_OPEN_SETTINGS_SCREEN;
    private static CustomPacketPayload.Type<RawPayload> CHANNEL_OPEN_HISTORY_SCREEN;
    private static CustomPacketPayload.Type<RawPayload> CHANNEL_OPEN_PLAYLISTS_SCREEN;
    private static CustomPacketPayload.Type<RawPayload> CHANNEL_VIDEO_LIST_HISTORY_SPLIT;
    private static CustomPacketPayload.Type<RawPayload> CHANNEL_VIDEO_LIST_PLAYLIST_SPLIT;
    private static CustomPacketPayload.Type<RawPayload> CHANNEL_VIDEO_QUEUE_STATE;
    private static CustomPacketPayload.Type<RawPayload> CHANNEL_SET_VOLUME;
    private static CustomPacketPayload.Type<RawPayload> CHANNEL_SET_AMBIENT;

    /* OUTGOING (C2S) */
    private static CustomPacketPayload.Type<RawPayload> CHANNEL_VIDEO_REQUEST;
    private static CustomPacketPayload.Type<RawPayload> CHANNEL_VIDEO_HISTORY_REMOVE;
    private static CustomPacketPayload.Type<RawPayload> CHANNEL_VIDEO_QUEUE_VOTE;
    private static CustomPacketPayload.Type<RawPayload> CHANNEL_VIDEO_QUEUE_REMOVE;
    private static CustomPacketPayload.Type<RawPayload> CHANNEL_SHOW_VIDEO_TIMELINE;
    private static CustomPacketPayload.Type<RawPayload> CHANNEL_CLIENT_READY;

    public static void registerPayloadsAndReceivers() {
        CHANNEL_SERVICES = registerS2C("services");
        CHANNEL_SCREENS = registerS2C("screens");
        CHANNEL_LOAD_SCREEN = registerS2C("load_screen");
        CHANNEL_UNLOAD_SCREEN = registerS2C("unload_screen");
        CHANNEL_UPDATE_PREVIEW_SCREEN = registerS2C("update_preview_screen");
        CHANNEL_OPEN_SETTINGS_SCREEN = registerS2C("open_settings_screen");
        CHANNEL_OPEN_HISTORY_SCREEN = registerS2C("open_history_screen");
        CHANNEL_OPEN_PLAYLISTS_SCREEN = registerS2C("open_playlists_screen");
        CHANNEL_VIDEO_LIST_HISTORY_SPLIT = registerS2C("video_list_history_split");
        CHANNEL_VIDEO_LIST_PLAYLIST_SPLIT = registerS2C("video_list_playlist_split");
        CHANNEL_VIDEO_QUEUE_STATE = registerS2C("video_queue_state");
        CHANNEL_SET_VOLUME = registerS2C("set_volume");
        CHANNEL_SET_AMBIENT = registerS2C("set_ambient");

        CHANNEL_VIDEO_REQUEST = registerC2S("video_request");
        CHANNEL_VIDEO_HISTORY_REMOVE = registerC2S("video_history_remove");
        CHANNEL_VIDEO_QUEUE_VOTE = registerC2S("video_queue_vote");
        CHANNEL_VIDEO_QUEUE_REMOVE = registerC2S("video_queue_remove");
        CHANNEL_SHOW_VIDEO_TIMELINE = registerC2S("show_video_timeline");
        CHANNEL_CLIENT_READY = registerC2S("client_ready");

        ClientPlayNetworking.registerGlobalReceiver(CHANNEL_SERVICES, (payload, context) ->
                context.client().execute(() -> {
                    CinemaModClient cd = CinemaModClient.getInstance();
                    if (cd != null) cd.markCinemaPacketSeen();
                    FriendlyByteBuf buf = payload.toFriendlyBuf();
                    try {
                        int length = buf.readInt();
                        for (int i = 0; i < length; i++) {
                            cd.getVideoServiceManager().register(new VideoService().fromBytes(buf));
                        }
                        cd.onServicesPacketReceived(length);
                        ServerSyncCache.saveServicesAsync(
                                VideoServiceManager.resolveServerHost(),
                                cd.getVideoServiceManager().getRegisteredServices());
                        CinemaMod.LOGGER.info("[CinemaMod] Received SERVICES packet (" + length + " services)");
                        drainPendingLoads(cd);
                        if (cd.getScreenManager() != null) {
                            cd.getScreenManager().upgradeFallbackVideos(cd.getVideoServiceManager());
                        }
                        CinemaUiManager.notifyStateChanged();
                    } finally {
                        buf.release();
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(CHANNEL_SCREENS, (payload, context) ->
                context.client().execute(() -> {
                    CinemaModClient cd = CinemaModClient.getInstance();
                    if (cd != null) cd.markCinemaPacketSeen();
                    FriendlyByteBuf buf = payload.toFriendlyBuf();
                    try {
                        int length = buf.readInt();
                        List<Screen> screens = new ArrayList<>(length);
                        for (int i = 0; i < length; i++) {
                            screens.add(new Screen().fromBytes(buf));
                        }
                        cd.getScreenManager().syncScreens(screens);
                        cd.onScreensPacketReceived(length);
                        ServerSyncCache.saveScreensAsync(VideoServiceManager.resolveServerHost(), screens);
                        CinemaMod.LOGGER.info("[CinemaMod] Received SCREENS packet (" + length + " screens)");
                        drainPendingLoads(cd);
                        CinemaUiManager.notifyStateChanged();
                    } finally {
                        buf.release();
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(CHANNEL_LOAD_SCREEN, (payload, context) ->
                context.client().execute(() -> {
                    Minecraft mc = context.client();
                    if (mc.level == null || mc.player == null || mc.getConnection() == null) {
                        return;
                    }
                    CinemaModClient cd = CinemaModClient.getInstance();
                    if (cd != null) cd.markCinemaPacketSeen();
                    FriendlyByteBuf buf = payload.toFriendlyBuf();
                    try {
                        BlockPos pos = new BlockPos(buf.readInt(), buf.readInt(), buf.readInt());
                        VideoInfo videoInfo = new VideoInfo().fromBytesPreservingUnresolved(buf);
                        long startedAt = buf.readLong();
                        Video video = new Video(videoInfo, startedAt);
                        Screen screen = cd.getScreenManager().getScreen(pos);
                        if (videoInfo.getVideoService() == null || screen == null) {
                            long nowMs = System.currentTimeMillis();
                            pruneExpiredPendingLoads(nowMs);
                            PENDING_LOADS.put(pos, new PendingLoad(video, nowMs));
                            if (videoInfo.getVideoService() == null) {
                                CinemaMod.LOGGER.warning("[CinemaMod] LOAD_SCREEN 서비스 미등록('"
                                        + videoInfo.getRawServiceName() + "') — SERVICES 대기 큐에 보관: " + pos);
                            } else {
                                CinemaMod.LOGGER.warning("[CinemaMod] LOAD_SCREEN 대상 스크린을 대기 큐에 보관: " + pos);
                            }
                            cd.resyncScreensIfNeeded();
                            CinemaUiManager.notifyStateChanged();
                            return;
                        }
                        PENDING_LOADS.remove(pos);
                        CinemaMod.LOGGER.info("[CinemaMod] Loading video on screen " + pos + ": "
                                + videoInfo.getTitle() + " (" + videoInfo.getId() + ")");
                        OwnedVideoTracker.onScreenVideoLoaded(videoInfo);
                        screen.loadVideo(video);
                        CinemaUiManager.notifyStateChanged();
                    } finally {
                        buf.release();
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(CHANNEL_UNLOAD_SCREEN, (payload, context) ->
                context.client().execute(() -> {
                    CinemaModClient cd = CinemaModClient.getInstance();
                    if (cd != null) cd.markCinemaPacketSeen();
                    FriendlyByteBuf buf = payload.toFriendlyBuf();
                    try {
                        BlockPos pos = new BlockPos(buf.readInt(), buf.readInt(), buf.readInt());
                        PENDING_LOADS.remove(pos);
                        Screen screen = cd.getScreenManager().getScreen(pos);
                        if (screen != null) {
                            screen.closeBrowser();
                            CinemaUiManager.notifyStateChanged();
                        }
                    } finally {
                        buf.release();
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(CHANNEL_UPDATE_PREVIEW_SCREEN, (payload, context) ->
                context.client().execute(() -> {
                    CinemaModClient cd = CinemaModClient.getInstance();
                    if (cd != null) cd.markCinemaPacketSeen();
                    FriendlyByteBuf buf = payload.toFriendlyBuf();
                    try {
                        PreviewScreenManager manager = cd.getPreviewScreenManager();
                        PreviewScreen previewScreen = new PreviewScreen().fromBytes(buf);
                        VideoInfo videoInfo = buf.readBoolean() ? new VideoInfo().fromBytesPreservingUnresolved(buf) : null;
                        previewScreen.setVideoInfo(videoInfo);
                        PreviewScreen existing = manager.getPreviewScreen(previewScreen.getBlockPos());
                        if (existing == null) {
                            manager.addPreviewScreen(previewScreen);
                        } else {
                            existing.setVideoInfo(videoInfo);
                        }
                    } finally {
                        buf.release();
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(CHANNEL_OPEN_SETTINGS_SCREEN, (payload, context) ->
                context.client().execute(() -> {
                    CinemaModClient cd = CinemaModClient.getInstance();
                    if (cd != null) cd.markCinemaPacketSeen();
                    CinemaUiManager.openSettings(null);
                }));

        ClientPlayNetworking.registerGlobalReceiver(CHANNEL_OPEN_HISTORY_SCREEN, (payload, context) ->
                context.client().execute(() -> {
                    CinemaModClient cd = CinemaModClient.getInstance();
                    if (cd != null) cd.markCinemaPacketSeen();
                    CinemaUiManager.openHistory(null);
                }));

        ClientPlayNetworking.registerGlobalReceiver(CHANNEL_OPEN_PLAYLISTS_SCREEN, (payload, context) -> {
            // Reserved for future playlist UI
        });

        ClientPlayNetworking.registerGlobalReceiver(CHANNEL_VIDEO_LIST_HISTORY_SPLIT, (payload, context) ->
                context.client().execute(() -> {
                    CinemaModClient cd = CinemaModClient.getInstance();
                    if (cd != null) cd.markCinemaPacketSeen();
                    FriendlyByteBuf buf = payload.toFriendlyBuf();
                    try {
                        List<VideoListEntry> entries = new ArrayList<>();
                        int length = buf.readInt();
                        for (int i = 0; i < length; i++) {
                            VideoListEntry entry = new VideoListEntry().fromBytes(buf);
                            if (entry.getVideoInfo() != null) {
                                entries.add(entry);
                            }
                        }
                        cd.getVideoListManager().getHistory().merge(new VideoList(entries));
                        CinemaUiManager.notifyStateChanged();
                    } finally {
                        buf.release();
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(CHANNEL_VIDEO_LIST_PLAYLIST_SPLIT, (payload, context) -> {
            // Reserved
        });

        ClientPlayNetworking.registerGlobalReceiver(CHANNEL_VIDEO_QUEUE_STATE, (payload, context) ->
                context.client().execute(() -> {
                    CinemaModClient cd = CinemaModClient.getInstance();
                    if (cd != null) cd.markCinemaPacketSeen();
                    FriendlyByteBuf buf = payload.toFriendlyBuf();
                    try {
                        cd.getVideoQueue().fromBytes(buf);
                        for (var qv : cd.getVideoQueue().getVideos()) {
                            if (qv.isOwner() && qv.getVideoInfo() != null) {
                                OwnedVideoTracker.markOwnedId(qv.getVideoInfo().getId());
                            }
                        }
                        if (context.client().gui.screen() instanceof VideoQueueScreen videoQueueScreen && videoQueueScreen.videoQueueWidget != null) {
                            videoQueueScreen.videoQueueWidget.update();
                        }
                        CinemaUiManager.notifyStateChanged();
                    } finally {
                        buf.release();
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(CHANNEL_SET_VOLUME, (payload, context) ->
                context.client().execute(() -> {
                    CinemaModClient cd = CinemaModClient.getInstance();
                    if (cd != null) cd.markCinemaPacketSeen();
                    FriendlyByteBuf buf = payload.toFriendlyBuf();
                    try {
                        float vol = Math.max(0.0f, Math.min(1.0f, buf.readFloat()));
                        cd.getVideoSettings().setVolume(vol);
                        cd.getVideoSettings().saveAsync();
                        for (Screen screen : cd.getScreenManager().getScreens()) {
                            if (screen.hasBrowser()) {
                                screen.applySavedVolume();
                            }
                        }
                        CinemaUiManager.notifyStateChanged();
                    } finally {
                        buf.release();
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(CHANNEL_SET_AMBIENT, (payload, context) ->
                context.client().execute(() -> {
                    CinemaModClient cd = CinemaModClient.getInstance();
                    if (cd != null) cd.markCinemaPacketSeen();
                    FriendlyByteBuf buf = payload.toFriendlyBuf();
                    try {
                        if (cd == null || cd.getVideoSettings() == null || !buf.isReadable()) {
                            return;
                        }
                        VideoSettings settings = cd.getVideoSettings();
                        byte action = buf.readByte();
                        Component feedback = null;
                        switch (action) {
                            case 0 -> {
                                boolean enabled = buf.readBoolean();
                                settings.setAmbientEnabled(enabled);
                                feedback = Component.literal("§b[CinemaMod]§r 앰비언트 라이트: " + (enabled ? "§a켜짐" : "§c꺼짐"));
                            }
                            case 1 -> {
                                float intensity = buf.readFloat();
                                settings.setAmbientIntensity(intensity);
                                settings.setAmbientEnabled(settings.getAmbientIntensity() > 0.001f);
                                int pct = Math.round(settings.getAmbientIntensity() * 100f);
                                feedback = Component.literal("§b[CinemaMod]§r 앰비언트 강도: §f" + pct + "%");
                            }
                            case 2 -> {
                                float spread = buf.readFloat();
                                settings.setAmbientSpread(spread);
                                int pct = Math.round(settings.getAmbientSpread() * 100f);
                                feedback = Component.literal("§b[CinemaMod]§r 앰비언트 확산 범위: §f" + pct + "%");
                            }
                            case 3 -> {
                                boolean sidebars = buf.readBoolean();
                                settings.setAmbientSidebars(sidebars);
                                feedback = Component.literal("§b[CinemaMod]§r 세로 영상 여백 블러: " + (sidebars ? "§a켜짐" : "§c꺼짐"));
                            }
                            default -> {
                                return;
                            }
                        }
                        settings.saveAsync();
                        CinemaUiManager.notifyStateChanged();
                        Minecraft mc = Minecraft.getInstance();
                        if (mc != null && mc.player != null) {
                            mc.player.sendSystemMessage(feedback);
                        }
                    } finally {
                        buf.release();
                    }
                }));
    }

    private static void sendRaw(CustomPacketPayload.Type<RawPayload> type, FriendlyByteBuf buf) {
        try {
            byte[] bytes = ByteBufUtil.getBytes(buf);
            ClientPlayNetworking.send(new RawPayload(type, bytes));
        } finally {
            buf.release();
        }
    }

    public static void sendVideoRequestPacket(VideoInfo videoInfo) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        videoInfo.toBytes(buf);
        sendRaw(CHANNEL_VIDEO_REQUEST, buf);
    }

    public static void sendDeleteHistoryPacket(VideoInfo videoInfo) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        videoInfo.toBytes(buf);
        sendRaw(CHANNEL_VIDEO_HISTORY_REMOVE, buf);
    }

    public static void sendVideoQueueVotePacket(VideoInfo videoInfo, int voteType) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        videoInfo.toBytes(buf);
        buf.writeInt(voteType);
        sendRaw(CHANNEL_VIDEO_QUEUE_VOTE, buf);
    }

    public static void sendVideoQueueRemovePacket(VideoInfo videoInfo) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        videoInfo.toBytes(buf);
        sendRaw(CHANNEL_VIDEO_QUEUE_REMOVE, buf);
    }

    public static void sendShowVideoTimelinePacket() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        sendRaw(CHANNEL_SHOW_VIDEO_TIMELINE, buf);
    }

    public static void sendClientReadyPacket() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        sendRaw(CHANNEL_CLIENT_READY, buf);
    }

}
