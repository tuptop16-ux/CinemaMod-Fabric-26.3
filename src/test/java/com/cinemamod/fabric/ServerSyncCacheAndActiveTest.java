package com.cinemamod.fabric;

import com.cinemamod.fabric.gui.CinemaHtmlScreen;
import com.cinemamod.fabric.mixins.EarlyChannelRegisterMixin;
import com.cinemamod.fabric.screen.Screen;
import com.cinemamod.fabric.screen.ScreenManager;
import com.cinemamod.fabric.service.VideoService;
import com.cinemamod.fabric.service.VideoServiceManager;
import com.cinemamod.fabric.util.NetworkUtil;
import com.cinemamod.fabric.util.ServerSyncCache;
import com.cinemamod.fabric.video.Video;
import com.cinemamod.fabric.video.VideoInfo;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.impl.networking.RegistrationPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ServerSyncCacheAndActiveTest {

    @AfterEach
    void tearDown() {
        NetworkUtil.clearPendingLoads();
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }

    @Test
    void testServerSyncCacheRoundTripMultipleHosts(@TempDir Path tempDir) {
        Path cacheFile = tempDir.resolve("server-cache.json");

        VideoService yt = new VideoService(
                "YOUTUBE",
                "http://saru.rest:57987/web/service/v1/youtube.html",
                "th_volume(%d);",
                "th_video('%s', %b);",
                "th_seek(%d);"
        );
        VideoService hls = new VideoService(
                "HLS",
                "http://saru.rest:57987/web/service/v1/hls.html",
                "th_volume(%d);",
                "th_video('%s');",
                ""
        );
        Screen s1 = new Screen(-20, 12, 98, "SOUTH", 16.5f, 9.25f, true, false);
        Screen s2 = new Screen(10, 12, 50, "WEST", 12.0f, 6.75f, true, true);

        ServerSyncCache.saveServices(cacheFile, "Saru.Rest:25565", List.of(yt, hls));
        ServerSyncCache.saveScreens(cacheFile, "saru.rest", List.of(s1, s2));

        VideoService sgYt = new VideoService(
                "YOUTUBE",
                "http://stevegallery.kr:57987/web/service/v1/youtube.html",
                "th_volume(%d);",
                "th_video('%s', %b);",
                "th_seek(%d);"
        );
        Screen sgScreen = new Screen(0, 64, 0, "NORTH", 8.5f, 4.5f, true, false);
        ServerSyncCache.saveServices(cacheFile, "stevegallery.kr", List.of(sgYt));
        ServerSyncCache.saveScreens(cacheFile, "STEVEGALLERY.KR:25565", List.of(sgScreen));

        ServerSyncCache.CachedServerSync saru = ServerSyncCache.loadForHost(cacheFile, "saru.rest");
        assertNotNull(saru);
        assertEquals(2, saru.safeServices().size());
        assertEquals(2, saru.safeScreens().size());
        assertEquals("http://saru.rest:57987/web/service/v1/youtube.html", saru.safeServices().get(0).url());
        assertEquals("th_video('%s', %b);", saru.safeServices().get(0).startJs());
        assertEquals("th_volume(%d);", saru.safeServices().get(0).setVolumeJs());
        assertEquals("th_seek(%d);", saru.safeServices().get(0).seekJs());
        assertEquals(-20, saru.safeScreens().get(0).x());
        assertEquals(16.5f, saru.safeScreens().get(0).width(), 0.0001f);
        assertEquals(9.25f, saru.safeScreens().get(0).height(), 0.0001f);
        assertEquals("SOUTH", saru.safeScreens().get(0).facing());
        assertTrue(saru.safeScreens().get(0).visible());
        assertFalse(saru.safeScreens().get(0).muted());
        assertTrue(saru.safeScreens().get(1).muted());

        ServerSyncCache.CachedServerSync sg = ServerSyncCache.loadForHost(cacheFile, "stevegallery.kr");
        assertNotNull(sg);
        assertEquals(1, sg.safeServices().size());
        assertEquals(1, sg.safeScreens().size());
        assertEquals("NORTH", sg.safeScreens().get(0).facing());
        assertEquals(8.5f, sg.safeScreens().get(0).width(), 0.0001f);
    }

    @Test
    void testHostNormalizationAndCorruptJsonRecovery(@TempDir Path tempDir) throws Exception {
        assertEquals("saru.rest", ServerSyncCache.normalizeHost("  SARU.REST:25565  "));
        assertEquals("saru.rest", ServerSyncCache.normalizeHost("saru.rest"));
        assertEquals("2001:db8::1", ServerSyncCache.normalizeHost("[2001:DB8::1]:25565"));
        assertEquals("2001:db8::1", ServerSyncCache.normalizeHost("[2001:db8::1]"));
        assertNull(ServerSyncCache.normalizeHost(""));
        assertNull(ServerSyncCache.normalizeHost("   "));
        assertNull(ServerSyncCache.normalizeHost(null));

        Path corruptFile = tempDir.resolve("server-cache.json");
        Files.writeString(corruptFile, "{not valid json!!!", StandardCharsets.UTF_8);

        assertNull(ServerSyncCache.loadForHost(corruptFile, "saru.rest"));

        // Saving after corruption must cleanly recover the file
        Screen validScreen = new Screen(1, 2, 3, "EAST", 10.0f, 5.0f, true, false);
        ServerSyncCache.saveScreens(corruptFile, "saru.rest", List.of(validScreen));
        ServerSyncCache.CachedServerSync recovered = ServerSyncCache.loadForHost(corruptFile, "saru.rest");
        assertNotNull(recovered);
        assertEquals(1, recovered.safeScreens().size());
        assertEquals(1, recovered.safeScreens().get(0).x());
    }

    @Test
    void testPendingLoadHydrationFromCacheAndAuthoritativeSync(@TempDir Path tempDir) throws Exception {
        Path cacheFile = tempDir.resolve("server-cache.json");
        VideoService cachedYt = new VideoService(
                "YOUTUBE",
                "http://saru.rest:57987/web/service/v1/youtube.html",
                "th_volume(%d);",
                "th_video('%s', %b);",
                "th_seek(%d);"
        );
        Screen cachedScreen = new Screen(-20, 12, 98, "SOUTH", 16.0f, 9.0f, true, false);
        ServerSyncCache.saveServices(cacheFile, "saru.rest", List.of(cachedYt));
        ServerSyncCache.saveScreens(cacheFile, "saru.rest", List.of(cachedScreen));

        CinemaModClient client = new CinemaModClient();
        VideoServiceManager svcMgr = new VideoServiceManager();
        ScreenManager screenMgr = new ScreenManager();
        setField(client, "videoServiceManager", svcMgr);
        setField(client, "screenManager", screenMgr);

        // Queue a pending LOAD_SCREEN with matching BlockPos (using unresolved service to avoid spawning JCEF in unit test)
        BlockPos theaterPos = new BlockPos(-20, 12, 98);
        VideoInfo pendingInfo = new VideoInfo(cachedYt, "abc123");
        pendingInfo.setTitle("Test Pending Video");
        pendingInfo.setDurationSeconds(180L);
        // Temporarily clear service via reflection so drainPendingLoads keeps it only if service unresolved?
        // Instead verify full hydration with a real matching service + safe headless Screen.loadVideo.
        Video pendingVideo = new Video(pendingInfo, System.currentTimeMillis());

        NetworkUtil.clearPendingLoads();
        assertFalse(NetworkUtil.hasPendingLoads());

        NetworkUtil.enqueuePendingLoad(theaterPos, pendingVideo, System.currentTimeMillis() - 2500L);
        assertTrue(NetworkUtil.hasPendingLoads());
        assertEquals(1, NetworkUtil.getPendingLoadCount());
        assertTrue(NetworkUtil.getOldestPendingLoadAgeMs(System.currentTimeMillis()) >= 2000L);

        // Mismatched host must NOT hydrate
        boolean wrongHost = NetworkUtil.tryHydratePendingLoadsFromCache(client, cacheFile, "other.example");
        assertFalse(wrongHost);
        assertTrue(NetworkUtil.hasPendingLoads());
        assertFalse(client.hasReceivedScreens());

        // Matching host MUST hydrate services & screens without flipping screensReceived=true
        boolean hydrated = NetworkUtil.tryHydratePendingLoadsFromCache(client, cacheFile, "saru.rest");
        assertTrue(hydrated);
        assertFalse(client.hasReceivedScreens(), "Hydration must NOT mark screensReceived=true so server sync stays authoritative");
        assertTrue(svcMgr.isRegistered("YOUTUBE"));
        Screen hydratedScreen = screenMgr.getScreen(theaterPos);
        assertNotNull(hydratedScreen);
        assertEquals(16.0f, hydratedScreen.getWidth(), 0.0001f);
        assertEquals(9.0f, hydratedScreen.getHeight(), 0.0001f);
        assertEquals("SOUTH", hydratedScreen.getFacing());
        assertFalse(NetworkUtil.hasPendingLoads(), "Pending LOAD_SCREEN must be drained after hydration");
        assertNotNull(hydratedScreen.getVideo());
        assertEquals("abc123", hydratedScreen.getVideo().getVideoInfo().getId());

        // Subsequent authoritative SCREENS packet preserves geometry and updates muted state
        Screen authScreen = new Screen(-20, 12, 98, "SOUTH", 16.0f, 9.0f, true, true);
        screenMgr.syncScreens(List.of(authScreen));
        client.onScreensPacketReceived(1);
        assertTrue(client.hasReceivedScreens());
        assertSame(hydratedScreen, screenMgr.getScreen(theaterPos));
        assertTrue(hydratedScreen.isMuted());
    }

    @Test
    void testHasPendingLoadsAndClearTransitions() {
        NetworkUtil.clearPendingLoads();
        assertFalse(NetworkUtil.hasPendingLoads());
        assertEquals(0, NetworkUtil.getPendingLoadCount());
        assertEquals(-1L, NetworkUtil.getOldestPendingLoadAgeMs(System.currentTimeMillis()));

        VideoService yt = new VideoService("YOUTUBE", "https://example.com/yt.html", "v(%d);", "s('%s');", "");
        VideoInfo info = new VideoInfo(yt, "xyz");
        info.setDurationSeconds(60L);
        NetworkUtil.enqueuePendingLoad(new BlockPos(1, 2, 3), new Video(info, System.currentTimeMillis()), System.currentTimeMillis());

        assertTrue(NetworkUtil.hasPendingLoads());
        assertEquals(1, NetworkUtil.getPendingLoadCount());

        NetworkUtil.clearPendingLoads();
        assertFalse(NetworkUtil.hasPendingLoads());
        assertEquals(0, NetworkUtil.getPendingLoadCount());
    }

    @Test
    void testBlockModelsHaveNoNullTexture() throws Exception {
        for (String modelName : List.of("screen_block.json", "preview_screen_block.json")) {
            Path modelPath = Path.of("src", "main", "resources", "assets", "cinemamod", "models", "block", modelName);
            assertTrue(Files.exists(modelPath), "Expected model file: " + modelPath);
            String raw = Files.readString(modelPath, StandardCharsets.UTF_8);
            JsonObject obj = JsonParser.parseString(raw).getAsJsonObject();
            JsonObject textures = obj.getAsJsonObject("textures");
            assertNotNull(textures, modelName + " missing textures object");
            String allTex = textures.get("all").getAsString();
            assertNotNull(allTex);
            assertNotEquals("null", allTex, modelName + " must not use 'null' texture");
            assertEquals("minecraft:block/black_concrete", allTex);
        }
    }

    @Test
    void testEarlyRegisterPayloadContainsAll13ChannelsAndRoundTripsWireCodec() {
        RegistrationPayload payload = NetworkUtil.buildEarlyRegisterPayload();
        assertEquals(RegistrationPayload.REGISTER, payload.type());
        List<Identifier> channels = payload.channels();
        assertEquals(13, channels.size());
        assertTrue(channels.contains(Identifier.fromNamespaceAndPath("cinemamod", "services")));
        assertTrue(channels.contains(Identifier.fromNamespaceAndPath("cinemamod", "screens")));
        assertTrue(channels.contains(Identifier.fromNamespaceAndPath("cinemamod", "load_screen")));
        assertTrue(channels.contains(Identifier.fromNamespaceAndPath("cinemamod", "set_ambient")));

        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            RegistrationPayload.REGISTER_CODEC.encode(buf, payload);
            byte[] raw = new byte[buf.readableBytes()];
            buf.getBytes(buf.readerIndex(), raw);
            String wire = new String(raw, StandardCharsets.UTF_8);
            String[] split = wire.split("\0");
            assertEquals(13, split.length);
            assertEquals("cinemamod:services", split[0]);
            assertEquals("cinemamod:screens", split[1]);
            assertEquals("cinemamod:load_screen", split[2]);

            RegistrationPayload decoded = RegistrationPayload.REGISTER_CODEC.decode(buf);
            assertEquals(channels, decoded.channels());
            assertEquals(0, buf.readableBytes());
        } finally {
            buf.release();
        }
    }

    @Test
    void testStickyCinemaPacketSeenSurvivesPendingLoadExpiryAndResetsOnCleanup() {
        CinemaModClient client = new CinemaModClient();
        assertFalse(client.hasSeenCinemaPacket());

        client.markCinemaPacketSeen();
        assertTrue(client.hasSeenCinemaPacket());

        // Simulates PENDING_LOADS 30s TTL expiry / clearing
        NetworkUtil.clearPendingLoads();
        assertTrue(client.hasSeenCinemaPacket());

        client.cleanupAllSessions();
        assertFalse(client.hasSeenCinemaPacket());
    }

    @Test
    void testEarlyChannelRegisterMixinRegisteredAndTargetsClientPacketListener() throws Exception {
        Path mixinConfigPath = Path.of("src", "main", "resources", "cinemamod.mixins.json");
        assertTrue(Files.exists(mixinConfigPath));
        JsonObject root = JsonParser.parseString(Files.readString(mixinConfigPath, StandardCharsets.UTF_8)).getAsJsonObject();
        JsonArray clientMixins = root.getAsJsonArray("client");
        assertNotNull(clientMixins);
        boolean found = false;
        for (JsonElement el : clientMixins) {
            if ("EarlyChannelRegisterMixin".equals(el.getAsString())) {
                found = true;
                break;
            }
        }
        assertTrue(found, "cinemamod.mixins.json must list EarlyChannelRegisterMixin under client");

        // Verify class loads cleanly and targets ClientPacketListener.handleLogin HEAD in source
        assertEquals("com.cinemamod.fabric.mixins.EarlyChannelRegisterMixin", EarlyChannelRegisterMixin.class.getName());
        Path mixinSource = Path.of("src", "main", "java", "com", "cinemamod", "fabric", "mixins", "EarlyChannelRegisterMixin.java");
        assertTrue(Files.exists(mixinSource));
        String src = Files.readString(mixinSource, StandardCharsets.UTF_8);
        assertTrue(src.contains("@Mixin(ClientPacketListener.class)"));
        assertTrue(src.contains("@Inject(method = \"handleLogin\", at = @At(\"HEAD\"))"));
    }

    @Test
    void testWheelAccumulatorScalesProportionallyAndResetsOnFlipOrIdle() {
        CinemaHtmlScreen.WheelAccumulator wheel = new CinemaHtmlScreen.WheelAccumulator();

        assertEquals(0, wheel.computeUnits(0.0, 1000L));
        assertEquals(0, wheel.computeUnits(Double.NaN, 1000L));

        // 1 standard notch DOWN (MC scrollY = -1.0 -> AWT +120 units -> ~100 CSS px in JCEF 150)
        int oneDown = wheel.computeUnits(-1.0, 1000L);
        assertEquals(120, oneDown);

        // Rapid consecutive DOWN ticks build momentum boost
        int secondDown = wheel.computeUnits(-1.0, 1025L);
        int thirdDown = wheel.computeUnits(-1.0, 1050L);
        assertTrue(secondDown > oneDown, "Rapid second tick should boost: " + secondDown);
        assertTrue(thirdDown > secondDown, "Rapid third tick should boost further: " + thirdDown);

        // Direction flip immediately resets boost and flips sign (MC scrollY = +1.0 -> AWT -120)
        int flipUp = wheel.computeUnits(1.0, 1070L);
        assertEquals(-120, flipUp);

        // Idle pause resets boost and scales proportionally with larger scroll delta
        int bigDown = wheel.computeUnits(-3.0, 1500L);
        assertEquals(360, bigDown);

        // Fractional trackpad scroll scales down proportionally (not dropped)
        int gentle = wheel.computeUnits(-0.25, 2000L);
        assertEquals(30, gentle);
    }
}
