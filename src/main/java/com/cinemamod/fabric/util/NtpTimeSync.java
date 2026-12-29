package com.cinemamod.fabric.util;

import com.cinemamod.fabric.CinemaMod;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.util.Locale;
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
    private static final AtomicLong SERVER_SKEW_MS = new AtomicLong(0L);
    private static final AtomicBoolean SYNC_STARTED = new AtomicBoolean(false);
    private static final long MAX_PLAUSIBLE_SERVER_SKEW_MS = 86_400_000L;
    private static volatile boolean USE_LOCAL_CLOCK = false;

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

    public static boolean isPrivateLanHost(String host) {
        if (host == null || host.isBlank()) {
            return false;
        }
        String h = host.trim().toLowerCase(Locale.ROOT);
        if (h.startsWith("[")) {
            int close = h.indexOf(']');
            if (close <= 1) {
                return false;
            }
            h = h.substring(1, close);
        } else {
            int firstColon = h.indexOf(':');
            if (firstColon > 0 && h.indexOf(':', firstColon + 1) < 0) {
                h = h.substring(0, firstColon);
            }
        }
        if ("localhost".equals(h) || "127.0.0.1".equals(h) || "::1".equals(h)
                || "0:0:0:0:0:0:0:1".equals(h) || h.endsWith(".local")) {
            return true;
        }
        String[] parts = h.split("\\.", -1);
        if (parts.length != 4) {
            return false;
        }
        int[] octets = new int[4];
        for (int i = 0; i < 4; i++) {
            if (parts[i].isEmpty() || parts[i].length() > 3) {
                return false;
            }
            for (int c = 0; c < parts[i].length(); c++) {
                if (!Character.isDigit(parts[i].charAt(c))) {
                    return false;
                }
            }
            int val = Integer.parseInt(parts[i]);
            if (val < 0 || val > 255) {
                return false;
            }
            octets[i] = val;
        }
        int a = octets[0];
        int b = octets[1];
        if (a == 127 || a == 10) {
            return true;
        }
        if (a == 192 && b == 168) {
            return true;
        }
        return a == 172 && b >= 16 && b <= 31;
    }

    /**
     * Adjusts for servers whose system clock runs ahead of client NTP time (for example, local/LAN Paper
     * servers using unsynced Windows clock while the client has an -11s NTP offset). If startedAtMillis
     * appears in the future relative to current NTP time (+2s..+24h), or when connected to a loopback/LAN
     * server using local OS time, aligns NtpTimeSync with the server clock.
     */
    public static void observeServerTimestamp(long serverStartedAtMillis) {
        observeServerTimestamp(serverStartedAtMillis, false, false);
    }

    public static void observeServerTimestamp(long serverStartedAtMillis, boolean loopbackServer, boolean lanServer) {
        long ntpOffset = CLOCK_OFFSET_MS.get();
        if (loopbackServer) {
            USE_LOCAL_CLOCK = true;
            long localSkew = -ntpOffset;
            long prev = SERVER_SKEW_MS.getAndSet(localSkew);
            if (prev != localSkew) {
                CinemaMod.LOGGER.info("[CinemaMod] Loopback server clock aligned to local clock (" + prev + " -> " + localSkew + " ms)");
            }
            return;
        }
        USE_LOCAL_CLOCK = false;
        if (serverStartedAtMillis <= 0L) {
            return;
        }
        long localNow = System.currentTimeMillis();
        long ntpNow = localNow + ntpOffset;
        long currentSkew = SERVER_SKEW_MS.get();
        long currentEffective = ntpNow + currentSkew;
        long aheadMs = serverStartedAtMillis - currentEffective;
        if (aheadMs > 2000L && aheadMs < MAX_PLAUSIBLE_SERVER_SKEW_MS) {
            long totalSkew = serverStartedAtMillis - ntpNow;
            if (Math.abs(totalSkew) < MAX_PLAUSIBLE_SERVER_SKEW_MS) {
                long prev = SERVER_SKEW_MS.getAndSet(totalSkew);
                if (Math.abs(totalSkew - prev) > 500L) {
                    CinemaMod.LOGGER.info("[CinemaMod] Server clock skew adjusted (" + prev + " -> " + totalSkew + " ms)");
                }
            }
        } else if (lanServer && Math.abs(serverStartedAtMillis - localNow) <= 2500L && Math.abs(ntpOffset + currentSkew) > 3000L) {
            long localSkew = -ntpOffset;
            long prev = SERVER_SKEW_MS.getAndSet(localSkew);
            CinemaMod.LOGGER.info("[CinemaMod] LAN server clock aligned to local clock (" + prev + " -> " + localSkew + " ms)");
        } else if (currentSkew != 0L && (Math.abs(currentSkew) >= MAX_PLAUSIBLE_SERVER_SKEW_MS
                || (Math.abs(serverStartedAtMillis - ntpNow) <= 3000L && Math.abs(currentSkew) > 5000L))) {
            long prev = SERVER_SKEW_MS.getAndSet(0L);
            CinemaMod.LOGGER.info("[CinemaMod] Excessive server clock skew cleared (" + prev + " -> 0 ms)");
        }
    }

    public static void resetServerSkew() {
        USE_LOCAL_CLOCK = false;
        SERVER_SKEW_MS.set(0L);
    }

    public static long getServerSkewMillis() {
        return SERVER_SKEW_MS.get();
    }

    public static long nowMillis() {
        if (USE_LOCAL_CLOCK) {
            return System.currentTimeMillis();
        }
        return System.currentTimeMillis() + CLOCK_OFFSET_MS.get() + SERVER_SKEW_MS.get();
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
