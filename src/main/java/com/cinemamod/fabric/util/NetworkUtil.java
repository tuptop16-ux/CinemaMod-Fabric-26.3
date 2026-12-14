package com.cinemamod.fabric.util;

import com.cinemamod.fabric.CinemaMod;
import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.VideoSettings;
import com.cinemamod.fabric.gui.VideoHistoryScreen;
import com.cinemamod.fabric.gui.VideoQueueScreen;
import com.cinemamod.fabric.gui.VideoSettingsScreen;
import com.cinemamod.fabric.screen.PreviewScreen;
import com.cinemamod.fabric.screen.PreviewScreenManager;
import com.cinemamod.fabric.screen.Screen;
import com.cinemamod.fabric.service.VideoService;
import com.cinemamod.fabric.video.Video;
import com.cinemamod.fabric.video.VideoInfo;
import com.cinemamod.fabric.video.list.VideoList;
import com.cinemamod.fabric.video.list.VideoListEntry;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

public final class NetworkUtil {

    private NetworkUtil() {}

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
                    FriendlyByteBuf buf = payload.toFriendlyBuf();
                    try {
                        int length = buf.readInt();
                        for (int i = 0; i < length; i++) {
                            cd.getVideoServiceManager().register(new VideoService().fromBytes(buf));
                        }
                        CinemaMod.LOGGER.info("[CinemaMod] Received SERVICES packet (" + length + " services)");
                    } finally {
                        buf.release();
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(CHANNEL_SCREENS, (payload, context) ->
                context.client().execute(() -> {
                    CinemaModClient cd = CinemaModClient.getInstance();
                    FriendlyByteBuf buf = payload.toFriendlyBuf();
                    try {
                        int length = buf.readInt();
                        List<Screen> screens = new ArrayList<>(length);
                        for (int i = 0; i < length; i++) {
                            screens.add(new Screen().fromBytes(buf));
                        }
                        cd.getScreenManager().syncScreens(screens);
                        CinemaMod.LOGGER.info("[CinemaMod] Received SCREENS packet (" + length + " screens)");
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
                    FriendlyByteBuf buf = payload.toFriendlyBuf();
                    try {
                        BlockPos pos = new BlockPos(buf.readInt(), buf.readInt(), buf.readInt());
                        Screen screen = cd.getScreenManager().getScreen(pos);
                        if (screen == null) {
                            CinemaMod.LOGGER.warning("[CinemaMod] LOAD_SCREEN 대상 스크린을 찾을 수 없음: " + pos);
                            return;
                        }
                        Video video = new Video().fromBytes(buf);
                        if (video == null) {
                            CinemaMod.LOGGER.warning("[CinemaMod] loadVideo 실패: video 파싱 오류");
                            return;
                        }
                        CinemaMod.LOGGER.info("[CinemaMod] Loading video on screen " + pos + ": "
                                + video.getVideoInfo().getTitle() + " (" + video.getVideoInfo().getId() + ")");
                        OwnedVideoTracker.onScreenVideoLoaded(video.getVideoInfo());
                        screen.loadVideo(video);
                    } finally {
                        buf.release();
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(CHANNEL_UNLOAD_SCREEN, (payload, context) ->
                context.client().execute(() -> {
                    CinemaModClient cd = CinemaModClient.getInstance();
                    FriendlyByteBuf buf = payload.toFriendlyBuf();
                    try {
                        BlockPos pos = new BlockPos(buf.readInt(), buf.readInt(), buf.readInt());
                        Screen screen = cd.getScreenManager().getScreen(pos);
                        if (screen != null) {
                            screen.closeBrowser();
                        }
                    } finally {
                        buf.release();
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(CHANNEL_UPDATE_PREVIEW_SCREEN, (payload, context) ->
                context.client().execute(() -> {
                    CinemaModClient cd = CinemaModClient.getInstance();
                    FriendlyByteBuf buf = payload.toFriendlyBuf();
                    try {
                        PreviewScreenManager manager = cd.getPreviewScreenManager();
                        PreviewScreen previewScreen = new PreviewScreen().fromBytes(buf);
                        VideoInfo videoInfo = buf.readBoolean() ? new VideoInfo().fromBytes(buf) : null;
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
                context.client().execute(() -> context.client().gui.setScreen(new VideoSettingsScreen())));

        ClientPlayNetworking.registerGlobalReceiver(CHANNEL_OPEN_HISTORY_SCREEN, (payload, context) ->
                context.client().execute(() -> context.client().gui.setScreen(new VideoHistoryScreen())));

        ClientPlayNetworking.registerGlobalReceiver(CHANNEL_OPEN_PLAYLISTS_SCREEN, (payload, context) -> {
            // Reserved for future playlist UI
        });

        ClientPlayNetworking.registerGlobalReceiver(CHANNEL_VIDEO_LIST_HISTORY_SPLIT, (payload, context) ->
                context.client().execute(() -> {
                    CinemaModClient cd = CinemaModClient.getInstance();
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
                    } finally {
                        buf.release();
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(CHANNEL_SET_VOLUME, (payload, context) ->
                context.client().execute(() -> {
                    CinemaModClient cd = CinemaModClient.getInstance();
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
                    } finally {
                        buf.release();
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(CHANNEL_SET_AMBIENT, (payload, context) ->
                context.client().execute(() -> {
                    CinemaModClient cd = CinemaModClient.getInstance();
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
