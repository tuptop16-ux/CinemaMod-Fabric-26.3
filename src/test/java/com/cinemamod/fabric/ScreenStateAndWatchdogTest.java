package com.cinemamod.fabric;

import com.cinemamod.fabric.screen.Screen;
import com.cinemamod.fabric.screen.ScreenManager;
import com.cinemamod.fabric.service.VideoService;
import com.cinemamod.fabric.util.NtpTimeSync;
import com.cinemamod.fabric.video.Video;
import com.cinemamod.fabric.video.VideoInfo;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.*;

class ScreenStateAndWatchdogTest {

    private VideoService dummyService;

    @BeforeEach
    void setUp() {
        NtpTimeSync.resetServerSkew();
        dummyService = new VideoService(
                "YOUTUBE",
                "https://example.com/youtube.html",
                "th_volume(%d);",
                "th_video('%s', %b);",
                "th_seek(%d);"
        );
    }

    @AfterEach
    void tearDown() {
        NtpTimeSync.resetServerSkew();
    }

    private Video makeVideo(String id, long durationSeconds, long startedAtMillis) {
        VideoInfo info = new VideoInfo(dummyService, id);
        info.setTitle("Test Video " + id);
        info.setPoster("Tester");
        info.setDurationSeconds(durationSeconds);
        return new Video(info, startedAtMillis);
    }

    private static long getLongField(Object target, String name) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.getLong(target);
    }

    private static void setBooleanField(Object target, String name, boolean value) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.setBoolean(target, value);
    }

    private static void setObjectField(Object target, String name, Object value) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }

    @Test
    void testPlaybackStateTransitionsAndRecoveryBackoff() throws Exception {
        Screen screen = new Screen(0, 64, 0, "SOUTH", 16, 9, true, false);
        assertEquals(Screen.PlaybackState.IDLE, screen.getPlaybackState());

        screen.onMainFrameLoadStart("about:blank");
        assertEquals(Screen.PlaybackState.IDLE, screen.getPlaybackState());

        screen.onMainFrameLoadStart("https://example.com/youtube.html");
        assertEquals(Screen.PlaybackState.LOADING, screen.getPlaybackState());

        screen.loadVideo(makeVideo("vid1", 120L, System.currentTimeMillis()));
        assertEquals(Screen.PlaybackState.LOADING, screen.getPlaybackState());

        screen.onJsPlaybackTelemetry("{\"state\":\"playing\"}");
        assertEquals(Screen.PlaybackState.PLAYING, screen.getPlaybackState());
        assertEquals(0, screen.getRecoveryAttempts());
        assertEquals("", screen.getLastErrorMessage());

        screen.onJsPlaybackTelemetry("{\"state\":\"buffering\"}");
        assertEquals(Screen.PlaybackState.BUFFERING, screen.getPlaybackState());

        // Failure 1 -> RECOVERING with 2s backoff
        long t1Before = System.currentTimeMillis();
        screen.onJsPlaybackTelemetry("{\"state\":\"error\",\"detail\":\"media_error\"}");
        long t1After = System.currentTimeMillis();
        assertEquals(Screen.PlaybackState.RECOVERING, screen.getPlaybackState());
        assertEquals(1, screen.getRecoveryAttempts());
        assertEquals("media_error", screen.getLastErrorMessage());
        long retry1 = getLongField(screen, "nextRetryAtMs");
        assertTrue(retry1 >= t1Before + 2000L && retry1 <= t1After + 2000L,
                "First recovery backoff must be 2000ms");

        // Advance watchdog to retry1 -> triggers reloadInternal(false), clears nextRetryAtMs
        screen.tickWatchdog(retry1);
        assertEquals(0L, getLongField(screen, "nextRetryAtMs"));
        assertEquals(1, screen.getRecoveryAttempts());

        // Failure 2 -> RECOVERING with 5s backoff
        long t2Before = System.currentTimeMillis();
        screen.onJsPlaybackTelemetry("{\"state\":\"stalled\"}");
        long t2After = System.currentTimeMillis();
        assertEquals(Screen.PlaybackState.RECOVERING, screen.getPlaybackState());
        assertEquals(2, screen.getRecoveryAttempts());
        long retry2 = getLongField(screen, "nextRetryAtMs");
        assertTrue(retry2 >= t2Before + 5000L && retry2 <= t2After + 5000L,
                "Second recovery backoff must be 5000ms");

        screen.tickWatchdog(retry2);

        // Failure 3 -> RECOVERING with 10s backoff
        long t3Before = System.currentTimeMillis();
        screen.onJsPlaybackTelemetry("{\"state\":\"premature_ended\"}");
        long t3After = System.currentTimeMillis();
        assertEquals(Screen.PlaybackState.RECOVERING, screen.getPlaybackState());
        assertEquals(3, screen.getRecoveryAttempts());
        long retry3 = getLongField(screen, "nextRetryAtMs");
        assertTrue(retry3 >= t3Before + 10000L && retry3 <= t3After + 10000L,
                "Third recovery backoff must be 10000ms");

        screen.tickWatchdog(retry3);

        // Failure 4 (>3) -> ERROR
        screen.onJsPlaybackTelemetry("{\"state\":\"error\",\"detail\":\"fatal_decode\"}");
        assertEquals(Screen.PlaybackState.ERROR, screen.getPlaybackState());
        assertEquals("fatal_decode", screen.getLastErrorMessage());
        assertEquals(0L, getLongField(screen, "nextRetryAtMs"));
    }

    @Test
    void testLoadFailureAndRendererTerminatedRecordErrorAndRecover() throws Exception {
        Screen screen = new Screen(10, 64, 10, "NORTH", 8, 5, true, false);
        screen.loadVideo(makeVideo("vid2", 200L, System.currentTimeMillis()));

        screen.onLoadFailure("ERR_NAME_NOT_RESOLVED", "Host not found", "https://example.com");
        assertEquals(Screen.PlaybackState.RECOVERING, screen.getPlaybackState());
        assertEquals(1, screen.getRecoveryAttempts());
        assertTrue(screen.getLastErrorMessage().contains("ERR_NAME_NOT_RESOLVED"));
        assertTrue(screen.getLastErrorMessage().contains("Host not found"));

        long retry1 = getLongField(screen, "nextRetryAtMs");
        screen.tickWatchdog(retry1);

        screen.onRendererTerminated("CRASHED", -1, "oom");
        assertTrue(screen.isRendererTerminated());
        assertEquals(Screen.PlaybackState.RECOVERING, screen.getPlaybackState());
        assertEquals(2, screen.getRecoveryAttempts());
        assertTrue(screen.getLastErrorMessage().contains("renderer_CRASHED"));
        assertTrue(screen.getLastErrorMessage().contains("oom"));
    }

    @Test
    void testComputeEffectiveVolumePoliciesAndDistanceBoundaries() {
        // Muted screen -> 0
        assertEquals(0.0f, Screen.computeEffectiveVolume(
                0.8f, true, false, "keep", true, "keep", 0.35f, false, 0.0, 64), 1e-5f);

        // Soft-suspended: mute_keep -> 0, keep -> baseVolume
        assertEquals(0.0f, Screen.computeEffectiveVolume(
                0.8f, false, true, "mute_keep", true, "keep", 0.35f, false, 0.0, 64), 1e-5f);
        assertEquals(0.8f, Screen.computeEffectiveVolume(
                0.8f, false, true, "keep", true, "keep", 0.35f, false, 0.0, 64), 1e-5f);

        // Unfocused audio modes: keep / attenuate / mute
        assertEquals(0.8f, Screen.computeEffectiveVolume(
                0.8f, false, false, "mute_keep", false, "keep", 0.35f, false, 0.0, 64), 1e-5f);
        assertEquals(0.28f, Screen.computeEffectiveVolume(
                0.8f, false, false, "mute_keep", false, "attenuate", 0.35f, false, 0.0, 64), 1e-5f);
        assertEquals(0.0f, Screen.computeEffectiveVolume(
                0.8f, false, false, "mute_keep", false, "mute", 0.35f, false, 0.0, 64), 1e-5f);

        // Distance attenuation boundaries
        assertEquals(0.8f, Screen.computeEffectiveVolume(
                0.8f, false, false, "mute_keep", true, "keep", 0.35f, true, 0.0, 64), 1e-5f);
        float expectedMid = (float) (0.8 * (1.0 - Math.pow(0.5, 1.5)));
        assertEquals(expectedMid, Screen.computeEffectiveVolume(
                0.8f, false, false, "mute_keep", true, "keep", 0.35f, true, 32.0, 64), 1e-5f);
        assertEquals(0.0f, Screen.computeEffectiveVolume(
                0.8f, false, false, "mute_keep", true, "keep", 0.35f, true, 64.0, 64), 1e-5f);
        assertEquals(0.0f, Screen.computeEffectiveVolume(
                0.8f, false, false, "mute_keep", true, "keep", 0.35f, true, 120.0, 64), 1e-5f);
        assertEquals(0.8f, Screen.computeEffectiveVolume(
                0.8f, false, false, "mute_keep", true, "keep", 0.35f, true, 50.0, 0), 1e-5f);
        assertEquals(0.8f, Screen.computeEffectiveVolume(
                0.8f, false, false, "mute_keep", true, "keep", 0.35f, true, Double.NaN, 64), 1e-5f);
    }

    @Test
    void testResumeFromRangeSafetyMarginFiveSeconds() throws Exception {
        long durationSec = 60L;

        // Elapsed = duration + 3s (< duration + 5s): video must be preserved
        Screen withinMargin = new Screen(1, 64, 1, "SOUTH", 16, 9, true, false);
        Video activeVideo = makeVideo("within-margin", durationSec, System.currentTimeMillis() - (durationSec + 3L) * 1000L);
        setObjectField(withinMargin, "video", activeVideo);
        setBooleanField(withinMargin, "suspendedByRange", true);

        withinMargin.resumeFromRangeIfValid();
        assertNotNull(withinMargin.getVideo(), "Video within +5s margin must not be cleared");
        assertFalse(withinMargin.isSuspendedByRange());

        // Elapsed = duration + 6s (>= duration + 5s): expired video must be cleared
        Screen pastMargin = new Screen(2, 64, 2, "SOUTH", 16, 9, true, false);
        Video expiredVideo = makeVideo("past-margin", durationSec, System.currentTimeMillis() - (durationSec + 6L) * 1000L);
        setObjectField(pastMargin, "video", expiredVideo);
        setBooleanField(pastMargin, "suspendedByRange", true);

        pastMargin.resumeFromRangeIfValid();
        assertNull(pastMargin.getVideo(), "Video >= duration + 5s must be cleared");
        assertFalse(pastMargin.isSuspendedByRange());
        assertEquals(Screen.PlaybackState.IDLE, pastMargin.getPlaybackState());
    }

    @Test
    void testScreenManagerGeometryPreservationAndSoftSuspendState() throws Exception {
        ScreenManager manager = new ScreenManager();
        BlockPos pos = new BlockPos(5, 64, 5);
        Screen original = new Screen(5, 64, 5, "SOUTH", 16, 9, true, false);
        Video liveVideo = makeVideo("live1", 300L, System.currentTimeMillis() - 10_000L);
        original.loadVideo(liveVideo);

        manager.registerScreen(original);
        assertSame(original, manager.getScreen(pos));

        // Same geometry keeps existing Screen instance and updates mute flag
        Screen sameGeomMuted = new Screen(5, 64, 5, "SOUTH", 16, 9, true, true);
        manager.registerScreen(sameGeomMuted);
        assertSame(original, manager.getScreen(pos));
        assertTrue(original.isMuted());

        // Changed geometry replaces Screen instance while migrating live video
        Screen resized = new Screen(5, 64, 5, "EAST", 20, 11, true, false);
        manager.registerScreen(resized);
        assertSame(resized, manager.getScreen(pos));
        assertNotNull(resized.getVideo(), "Live video must migrate across geometry change");
        assertEquals("live1", resized.getVideo().getVideoInfo().getId());

        // Expired video should NOT migrate on geometry change
        Screen expiredHolder = new Screen(9, 64, 9, "SOUTH", 16, 9, true, false);
        Video expired = makeVideo("old1", 30L, System.currentTimeMillis() - 60_000L);
        expiredHolder.loadVideo(expired);
        manager.registerScreen(expiredHolder);

        Screen expiredResized = new Screen(9, 64, 9, "NORTH", 12, 7, true, false);
        manager.registerScreen(expiredResized);
        assertSame(expiredResized, manager.getScreen(new BlockPos(9, 64, 9)));
        assertNull(expiredResized.getVideo(), "Expired video should not migrate on geometry change");

        // Soft-suspend safe no-op without browser & resumeFromSoftSuspend transition
        resized.softSuspend("mute_keep");
        assertFalse(resized.isSoftSuspended());

        setBooleanField(resized, "softSuspended", true);
        setBooleanField(resized, "browserLoaded", true);
        resized.resumeFromSoftSuspend();
        assertFalse(resized.isSoftSuspended());
        assertEquals(Screen.PlaybackState.PLAYING, resized.getPlaybackState());

        // Safe LRU check when no soft-suspended browsers are active
        Method enforceLru = ScreenManager.class.getDeclaredMethod("enforceSoftSuspendLruLimit", int.class);
        enforceLru.setAccessible(true);
        assertDoesNotThrow(() -> enforceLru.invoke(manager, 2));
    }

    @Test
    void testEscapeJsSingleQuoted() throws Exception {
        Method escape = Screen.class.getDeclaredMethod("escapeJsSingleQuoted", String.class);
        escape.setAccessible(true);

        assertEquals("", escape.invoke(null, new Object[]{null}));
        String input = "a\\b'c\r\nd\u2028e\u2029f";
        String escaped = (String) escape.invoke(null, input);
        assertEquals("a\\\\b\\'cd\\u2028e\\u2029f", escaped);
    }
}
