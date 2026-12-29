package com.cinemamod.fabric;

import com.cinemamod.fabric.util.NtpTimeSync;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class NtpTimeSyncTest {

    private long originalClockOffset;

    @BeforeEach
    void setUp() throws Exception {
        originalClockOffset = getClockOffsetField().get();
        getClockOffsetField().set(0L);
        NtpTimeSync.resetServerSkew();
    }

    @AfterEach
    void tearDown() throws Exception {
        NtpTimeSync.resetServerSkew();
        getClockOffsetField().set(originalClockOffset);
    }

    private static AtomicLong getClockOffsetField() throws Exception {
        Field f = NtpTimeSync.class.getDeclaredField("CLOCK_OFFSET_MS");
        f.setAccessible(true);
        return (AtomicLong) f.get(null);
    }

    private static AtomicLong getServerSkewField() throws Exception {
        Field f = NtpTimeSync.class.getDeclaredField("SERVER_SKEW_MS");
        f.setAccessible(true);
        return (AtomicLong) f.get(null);
    }

    @Test
    void testIsPrivateLanHost() {
        assertTrue(NtpTimeSync.isPrivateLanHost("localhost"));
        assertTrue(NtpTimeSync.isPrivateLanHost("127.0.0.1"));
        assertTrue(NtpTimeSync.isPrivateLanHost("::1"));
        assertTrue(NtpTimeSync.isPrivateLanHost("[::1]"));
        assertTrue(NtpTimeSync.isPrivateLanHost("192.168.0.1"));
        assertTrue(NtpTimeSync.isPrivateLanHost("10.0.0.5"));
        assertTrue(NtpTimeSync.isPrivateLanHost("172.16.0.1"));
        assertTrue(NtpTimeSync.isPrivateLanHost("172.31.255.254"));
        assertTrue(NtpTimeSync.isPrivateLanHost("myhost.local"));
        assertTrue(NtpTimeSync.isPrivateLanHost("localhost:25565"));

        assertFalse(NtpTimeSync.isPrivateLanHost("172.15.0.1"));
        assertFalse(NtpTimeSync.isPrivateLanHost("172.32.0.1"));
        assertFalse(NtpTimeSync.isPrivateLanHost("172.200.1.1"));
        assertFalse(NtpTimeSync.isPrivateLanHost("8.8.8.8"));
        assertFalse(NtpTimeSync.isPrivateLanHost("saru.rest"));
        assertFalse(NtpTimeSync.isPrivateLanHost(null));
        assertFalse(NtpTimeSync.isPrivateLanHost(""));
        assertFalse(NtpTimeSync.isPrivateLanHost("   "));
    }

    @Test
    void testLoopbackUseLocalClockAndReset() throws Exception {
        getClockOffsetField().set(-15_000L);

        long beforeNtpNow = NtpTimeSync.nowMillis();
        long localBefore = System.currentTimeMillis();
        assertTrue(beforeNtpNow < localBefore - 10_000L, "Expected negative NTP offset before loopback");

        NtpTimeSync.observeServerTimestamp(0L, true, false);
        long loopbackNow = NtpTimeSync.nowMillis();
        long localAfter = System.currentTimeMillis();
        assertTrue(Math.abs(loopbackNow - localAfter) < 500L,
                "Loopback mode should return System.currentTimeMillis() approximation");
        assertEquals(15_000L, NtpTimeSync.getServerSkewMillis());

        NtpTimeSync.resetServerSkew();
        assertEquals(0L, NtpTimeSync.getServerSkewMillis());
        long afterReset = NtpTimeSync.nowMillis();
        assertTrue(afterReset < System.currentTimeMillis() - 10_000L,
                "resetServerSkew should disable USE_LOCAL_CLOCK and restore NTP offset");
    }

    @Test
    void testPositiveSkewNegativeLanSkewAndExcessiveSkewProtection() throws Exception {
        // 1. Positive skew (+15s) observed from remote server
        long futureServerStart = System.currentTimeMillis() + 15_000L;
        NtpTimeSync.observeServerTimestamp(futureServerStart, false, false);
        long positiveSkew = NtpTimeSync.getServerSkewMillis();
        assertTrue(positiveSkew > 13_000L && positiveSkew < 17_000L,
                "Expected positive skew around +15000ms, got " + positiveSkew);
        long nowWithSkew = NtpTimeSync.nowMillis();
        assertTrue(nowWithSkew > System.currentTimeMillis() + 12_000L);

        // 2. Excessive skew (> 24h) is ignored when newly observed
        long absurdFuture = System.currentTimeMillis() + 100_000_000L;
        NtpTimeSync.observeServerTimestamp(absurdFuture, false, false);
        assertEquals(positiveSkew, NtpTimeSync.getServerSkewMillis(),
                "Skew exceeding MAX_PLAUSIBLE_SERVER_SKEW_MS must not be applied");

        // 3. Clearing excessive pre-existing skew (>= 24h) when valid timestamp arrives
        getServerSkewField().set(90_000_000L);
        NtpTimeSync.observeServerTimestamp(System.currentTimeMillis(), false, false);
        assertEquals(0L, NtpTimeSync.getServerSkewMillis(),
                "Excessive server skew should be cleared to 0");

        // 4. Negative skew via LAN server clock alignment when NTP offset is +15s
        getClockOffsetField().set(15_000L);
        NtpTimeSync.observeServerTimestamp(System.currentTimeMillis(), false, true);
        assertEquals(-15_000L, NtpTimeSync.getServerSkewMillis(),
                "LAN server should align clock with negative skew cancelling +15s NTP offset");
        long lanAlignedNow = NtpTimeSync.nowMillis();
        assertTrue(Math.abs(lanAlignedNow - System.currentTimeMillis()) < 500L);
    }
}
