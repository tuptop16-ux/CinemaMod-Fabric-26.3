package com.cinemamod.fabric.util;

import com.cinemamod.fabric.CinemaMod;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lightweight SNTP clock offset synchronization (Google / Cloudflare / pool.ntp.org)
 * so video playback timestamps stay accurate even if the client system clock drifts.
 */
public final class NtpTimeSync {

    private static final String[] NTP_SERVERS = {
            "time.google.com",
            "time.cloudflare.com",
            "pool.ntp.org"
    };
    private static final int NTP_PORT = 123;
    private static final int TIMEOUT_MS = 3000;
    private static final long NTP_EPOCH_OFFSET_SECONDS = 2208988800L;

    private static final AtomicLong CLOCK_OFFSET_MS = new AtomicLong(0L);
    private static final AtomicBoolean SYNC_STARTED = new AtomicBoolean(false);

    private NtpTimeSync() {}

    public static void syncAsync() {
        if (!SYNC_STARTED.compareAndSet(false, true)) {
            return;
        }
        CompletableFuture.runAsync(() -> {
            for (String host : NTP_SERVERS) {
                try {
                    long offset = queryOffsetMillis(host);
                    CLOCK_OFFSET_MS.set(offset);
                    CinemaMod.LOGGER.info("[CinemaMod] NTP sync successful with " + host + ", offset: " + offset + " ms");
                    return;
                } catch (Exception e) {
                    CinemaMod.LOGGER.warning("[CinemaMod] NTP sync failed with " + host + ": " + e.getMessage());
                }
            }
            CLOCK_OFFSET_MS.set(0L);
            CinemaMod.LOGGER.warning("[CinemaMod] All NTP servers failed, using local time (offset=0)");
        });
    }

    public static long nowMillis() {
        return System.currentTimeMillis() + CLOCK_OFFSET_MS.get();
    }

    public static long getOffsetMillis() {
        return CLOCK_OFFSET_MS.get();
    }

    private static long queryOffsetMillis(String host) throws Exception {
        byte[] buf = new byte[48];
        buf[0] = 0x1B; // LI=0, VN=3, Mode=3 (client)

        InetAddress address = InetAddress.getByName(host);
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(TIMEOUT_MS);
            long t1 = System.currentTimeMillis();
            DatagramPacket req = new DatagramPacket(buf, buf.length, address, NTP_PORT);
            socket.send(req);

            DatagramPacket resp = new DatagramPacket(buf, buf.length);
            socket.receive(resp);
            long t4 = System.currentTimeMillis();

            long t2 = readNtpTimestampMillis(buf, 32);
            long t3 = readNtpTimestampMillis(buf, 40);
            if (t2 <= 0 || t3 <= 0) {
                throw new IllegalStateException("Invalid NTP timestamp");
            }
            return ((t2 - t1) + (t3 - t4)) / 2L;
        }
    }

    private static long readNtpTimestampMillis(byte[] buf, int offset) {
        long seconds = ((buf[offset] & 0xFFL) << 24)
                | ((buf[offset + 1] & 0xFFL) << 16)
                | ((buf[offset + 2] & 0xFFL) << 8)
                | (buf[offset + 3] & 0xFFL);
        long fraction = ((buf[offset + 4] & 0xFFL) << 24)
                | ((buf[offset + 5] & 0xFFL) << 16)
                | ((buf[offset + 6] & 0xFFL) << 8)
                | (buf[offset + 7] & 0xFFL);
        if (seconds < NTP_EPOCH_OFFSET_SECONDS) {
            return -1L;
        }
        long unixSeconds = seconds - NTP_EPOCH_OFFSET_SECONDS;
        long millis = (fraction * 1000L) >>> 32;
        return unixSeconds * 1000L + millis;
    }

}
