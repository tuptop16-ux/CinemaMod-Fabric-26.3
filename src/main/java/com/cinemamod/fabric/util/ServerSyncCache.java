package com.cinemamod.fabric.util;

import com.cinemamod.fabric.CinemaMod;
import com.cinemamod.fabric.screen.Screen;
import com.cinemamod.fabric.service.VideoService;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

public final class ServerSyncCache {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type CACHE_MAP_TYPE = new TypeToken<Map<String, CachedServerSync>>() {}.getType();
    private static final long MAX_AGE_MS = 30L * 24L * 60L * 60L * 1000L; // 30 days
    private static final Path DEFAULT_CACHE_PATH = Path.of("config", "cinemamod", "server-cache.json");
    private static final Object FILE_LOCK = new Object();

    private ServerSyncCache() {}

    public record CachedService(String name, String url, String setVolumeJs, String startJs, String seekJs) {
        public VideoService toVideoService() {
            return new VideoService(
                    name,
                    url,
                    setVolumeJs != null ? setVolumeJs : "",
                    startJs != null ? startJs : "",
                    seekJs != null ? seekJs : ""
            );
        }

        public static CachedService fromVideoService(VideoService s) {
            return new CachedService(
                    s.getName(),
                    s.getUrl(),
                    s.getSetVolumeJs(),
                    s.getStartJs(),
                    s.getSeekJs()
            );
        }
    }

    public record CachedScreen(int x, int y, int z, String facing, float width, float height, boolean visible, boolean muted) {
        public boolean isValid() {
            return facing != null && !facing.isBlank()
                    && Float.isFinite(width) && width > 0f
                    && Float.isFinite(height) && height > 0f;
        }

        public Screen toScreen() {
            return new Screen(x, y, z, facing, width, height, visible, muted);
        }

        public static CachedScreen fromScreen(Screen s) {
            return new CachedScreen(
                    s.getX(),
                    s.getY(),
                    s.getZ(),
                    s.getFacing(),
                    s.getWidth(),
                    s.getHeight(),
                    s.isVisible(),
                    s.isMuted()
            );
        }
    }

    public record CachedServerSync(long updatedAtMs, List<CachedService> services, List<CachedScreen> screens) {
        public List<CachedService> safeServices() {
            return services != null ? services : List.of();
        }

        public List<CachedScreen> safeScreens() {
            return screens != null ? screens : List.of();
        }
    }

    public static String normalizeHost(String rawHost) {
        if (rawHost == null) {
            return null;
        }
        String host = rawHost.trim();
        if (host.isEmpty()) {
            return null;
        }
        if (host.startsWith("[")) {
            int end = host.indexOf(']');
            if (end > 1) {
                host = host.substring(1, end);
            } else {
                return null;
            }
        } else {
            int firstColon = host.indexOf(':');
            if (firstColon > 0 && host.indexOf(':', firstColon + 1) < 0) {
                host = host.substring(0, firstColon);
            }
        }
        host = host.trim().toLowerCase(Locale.ROOT);
        return host.isEmpty() ? null : host;
    }

    public static void saveServicesAsync(String host, Collection<VideoService> services) {
        String normalized = normalizeHost(host);
        if (normalized == null || services == null || services.isEmpty()) {
            return;
        }
        List<VideoService> snapshot = List.copyOf(services);
        CompletableFuture.runAsync(() -> saveServices(DEFAULT_CACHE_PATH, normalized, snapshot));
    }

    public static void saveScreensAsync(String host, Collection<Screen> screens) {
        String normalized = normalizeHost(host);
        if (normalized == null || screens == null || screens.isEmpty()) {
            return;
        }
        List<Screen> snapshot = List.copyOf(screens);
        CompletableFuture.runAsync(() -> saveScreens(DEFAULT_CACHE_PATH, normalized, snapshot));
    }

    public static CachedServerSync loadForHost(String host) {
        return loadForHost(DEFAULT_CACHE_PATH, host);
    }

    public static void saveServices(Path cachePath, String host, Collection<VideoService> services) {
        String normalized = normalizeHost(host);
        if (cachePath == null || normalized == null || services == null || services.isEmpty()) {
            return;
        }
        List<CachedService> cachedServices = new ArrayList<>();
        for (VideoService s : services) {
            if (s != null && s.getName() != null && !s.getName().isBlank() && s.getUrl() != null && !s.getUrl().isBlank()) {
                cachedServices.add(CachedService.fromVideoService(s));
            }
        }
        if (cachedServices.isEmpty()) {
            return;
        }
        synchronized (FILE_LOCK) {
            Map<String, CachedServerSync> map = readMapLocked(cachePath);
            CachedServerSync existing = map.get(normalized);
            List<CachedScreen> screens = existing != null ? existing.safeScreens() : List.of();
            map.put(normalized, new CachedServerSync(System.currentTimeMillis(), cachedServices, screens));
            writeMapLocked(cachePath, map);
        }
    }

    public static void saveScreens(Path cachePath, String host, Collection<Screen> screens) {
        String normalized = normalizeHost(host);
        if (cachePath == null || normalized == null || screens == null || screens.isEmpty()) {
            return;
        }
        List<CachedScreen> cachedScreens = new ArrayList<>();
        for (Screen s : screens) {
            if (s == null) {
                continue;
            }
            CachedScreen cs = CachedScreen.fromScreen(s);
            if (cs.isValid()) {
                cachedScreens.add(cs);
            }
        }
        if (cachedScreens.isEmpty()) {
            return;
        }
        synchronized (FILE_LOCK) {
            Map<String, CachedServerSync> map = readMapLocked(cachePath);
            CachedServerSync existing = map.get(normalized);
            List<CachedService> services = existing != null ? existing.safeServices() : List.of();
            map.put(normalized, new CachedServerSync(System.currentTimeMillis(), services, cachedScreens));
            writeMapLocked(cachePath, map);
        }
    }

    public static CachedServerSync loadForHost(Path cachePath, String host) {
        String normalized = normalizeHost(host);
        if (cachePath == null || normalized == null) {
            return null;
        }
        synchronized (FILE_LOCK) {
            Map<String, CachedServerSync> map = readMapLocked(cachePath);
            CachedServerSync entry = map.get(normalized);
            if (entry == null) {
                return null;
            }
            long now = System.currentTimeMillis();
            if (entry.updatedAtMs() <= 0L || (now - entry.updatedAtMs()) > MAX_AGE_MS) {
                return null;
            }
            List<CachedService> validServices = new ArrayList<>();
            for (CachedService s : entry.safeServices()) {
                if (s != null && s.name() != null && !s.name().isBlank() && s.url() != null && !s.url().isBlank()) {
                    validServices.add(s);
                }
            }
            List<CachedScreen> validScreens = new ArrayList<>();
            for (CachedScreen sc : entry.safeScreens()) {
                if (sc != null && sc.isValid()) {
                    validScreens.add(sc);
                }
            }
            if (validServices.isEmpty() && validScreens.isEmpty()) {
                return null;
            }
            return new CachedServerSync(entry.updatedAtMs(), validServices, validScreens);
        }
    }

    private static Map<String, CachedServerSync> readMapLocked(Path cachePath) {
        if (!Files.exists(cachePath)) {
            return new LinkedHashMap<>();
        }
        try {
            String json = Files.readString(cachePath, StandardCharsets.UTF_8);
            if (json == null || json.isBlank()) {
                return new LinkedHashMap<>();
            }
            Map<String, CachedServerSync> parsed = GSON.fromJson(json, CACHE_MAP_TYPE);
            return parsed != null ? new LinkedHashMap<>(parsed) : new LinkedHashMap<>();
        } catch (Throwable t) {
            CinemaMod.LOGGER.warning("[CinemaMod] Failed to read server-cache.json, starting fresh: " + t.getMessage());
            return new LinkedHashMap<>();
        }
    }

    private static void writeMapLocked(Path cachePath, Map<String, CachedServerSync> map) {
        try {
            Path parent = cachePath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            String json = GSON.toJson(map, CACHE_MAP_TYPE);
            Path tmp = cachePath.resolveSibling(cachePath.getFileName().toString() + ".tmp");
            Files.writeString(tmp, json, StandardCharsets.UTF_8);
            try {
                Files.move(tmp, cachePath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (Throwable atomicFallback) {
                Files.move(tmp, cachePath, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Throwable t) {
            CinemaMod.LOGGER.warning("[CinemaMod] Failed to write server-cache.json: " + t.getMessage());
        }
    }
}
