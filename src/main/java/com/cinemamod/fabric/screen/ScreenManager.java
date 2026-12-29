package com.cinemamod.fabric.screen;

import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.VideoSettings;
import com.cinemamod.fabric.service.VideoService;
import com.cinemamod.fabric.service.VideoServiceManager;
import com.cinemamod.fabric.util.NtpTimeSync;
import com.cinemamod.fabric.video.Video;
import com.cinemamod.fabric.video.VideoInfo;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class ScreenManager {

    private final ConcurrentHashMap<BlockPos, Screen> screens;
    private volatile boolean quickMuted;

    public ScreenManager() {
        screens = new ConcurrentHashMap<>();
    }

    public boolean isQuickMuted() {
        return quickMuted;
    }

    public boolean toggleQuickMuteAll() {
        quickMuted = !quickMuted;
        applyVolumeToAll();
        return quickMuted;
    }

    public void registerChunkListener() {
        ClientChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> {
            ChunkPos unloadedPos = chunk.getPos();
            CinemaModClient modClient = CinemaModClient.getInstance();
            VideoSettings settings = modClient != null ? modClient.getVideoSettings() : null;
            boolean bgEnabled = settings == null || settings.isBackgroundPlayback();
            String outOfRangeMode = settings != null ? settings.getOutOfRangeMode() : "mute_keep";
            int maxBg = settings != null ? settings.getMaxBackgroundBrowsers() : 2;

            for (Screen screen : screens.values()) {
                Set<ChunkPos> screenChunks = getScreenChunks(screen);
                if (!screenChunks.contains(unloadedPos)) {
                    continue;
                }
                boolean anyOtherLoaded = false;
                for (ChunkPos cp : screenChunks) {
                    if (!cp.equals(unloadedPos) && level.hasChunk(cp.x(), cp.z())) {
                        anyOtherLoaded = true;
                        break;
                    }
                }
                if (!anyOtherLoaded && screen.hasBrowser()) {
                    if (bgEnabled && !"stop".equalsIgnoreCase(outOfRangeMode)) {
                        screen.softSuspend(outOfRangeMode);
                        enforceSoftSuspendLruLimit(maxBg);
                    } else {
                        screen.suspendForRange();
                    }
                }
            }
        });
    }

    private static Set<ChunkPos> getScreenChunks(Screen screen) {
        Set<ChunkPos> chunks = new LinkedHashSet<>(4);
        int x = screen.getX();
        int z = screen.getZ();
        float w = Math.max(1.0f, screen.getWidth());
        String f = screen.getFacing() != null ? screen.getFacing() : "SOUTH";

        double minX;
        double maxX;
        double minZ;
        double maxZ;
        switch (f) {
            case "NORTH" -> {
                minX = x + 1.0 - w;
                maxX = x + 1.0;
                minZ = z + 0.5;
                maxZ = z + 0.5;
            }
            case "WEST" -> {
                minX = x + 0.5;
                maxX = x + 0.5;
                minZ = z;
                maxZ = z + w;
            }
            case "EAST" -> {
                minX = x + 0.5;
                maxX = x + 0.5;
                minZ = z + 1.0 - w;
                maxZ = z + 1.0;
            }
            default -> {
                minX = x;
                maxX = x + w;
                minZ = z + 0.5;
                maxZ = z + 0.5;
            }
        }

        // 4 corners projected onto XZ + origin + center
        chunks.add(new ChunkPos(x >> 4, z >> 4));
        chunks.add(new ChunkPos(((int) Math.floor(minX)) >> 4, ((int) Math.floor(minZ)) >> 4));
        chunks.add(new ChunkPos(((int) Math.floor(maxX)) >> 4, ((int) Math.floor(maxZ)) >> 4));
        chunks.add(new ChunkPos(((int) Math.floor(minX)) >> 4, ((int) Math.floor(maxZ)) >> 4));
        chunks.add(new ChunkPos(((int) Math.floor(maxX)) >> 4, ((int) Math.floor(minZ)) >> 4));
        chunks.add(new ChunkPos(((int) Math.floor(screen.getCenterX())) >> 4, ((int) Math.floor(screen.getCenterZ())) >> 4));
        return chunks;
    }

    private static boolean isAnyScreenChunkLoaded(Level level, Screen screen) {
        for (ChunkPos cp : getScreenChunks(screen)) {
            if (level.hasChunk(cp.x(), cp.z())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Checks chunk loaded state and distance to player every few ticks so audio and playback
     * respect range, soft-suspend background mode, LRU limits, and distance attenuation.
     */
    public void tickProximityCheck(Minecraft client) {
        if (client == null || client.level == null || client.player == null || client.getConnection() == null) {
            if (hasAnyLoadedOrSuspendedScreen()) {
                unloadAll();
            }
            return;
        }
        CinemaModClient modClient = CinemaModClient.getInstance();
        VideoSettings settings = modClient != null ? modClient.getVideoSettings() : null;
        int maxDist = settings != null ? settings.getMaxAudioDistance() : 64;
        double maxDistSq = maxDist > 0 ? (double) maxDist * maxDist : Double.POSITIVE_INFINITY;
        double hysteresis = Math.max(6.0, maxDist * 0.12);
        double resumeDist = maxDist > 0 ? Math.max(1.0, maxDist - hysteresis) : Double.POSITIVE_INFINITY;
        double resumeDistSq = maxDist > 0 ? resumeDist * resumeDist : Double.POSITIVE_INFINITY;

        boolean bgEnabled = settings == null || settings.isBackgroundPlayback();
        String outOfRangeMode = settings != null ? settings.getOutOfRangeMode() : "mute_keep";
        int maxBg = settings != null ? settings.getMaxBackgroundBrowsers() : 2;
        boolean windowActive = client.isWindowActive();

        Vec3 playerPos = client.player.position();
        for (Screen screen : screens.values()) {
            boolean chunkLoaded = isAnyScreenChunkLoaded(client.level, screen);

            double dx = playerPos.x() - screen.getCenterX();
            double dy = playerPos.y() - screen.getCenterY();
            double dz = playerPos.z() - screen.getCenterZ();
            double distSq = dx * dx + dy * dy + dz * dz;
            double dist = Math.sqrt(distSq);

            if (screen.hasBrowser()) {
                if (screen.isSoftSuspended()) {
                    if (chunkLoaded && distSq <= resumeDistSq) {
                        screen.resumeFromSoftSuspend();
                        screen.applySavedVolume(windowActive, dist, maxDist);
                    } else if (!bgEnabled || "stop".equalsIgnoreCase(outOfRangeMode)) {
                        screen.suspendForRange();
                    } else {
                        screen.applySavedVolume(windowActive, dist, maxDist);
                    }
                } else {
                    if (!chunkLoaded || distSq > maxDistSq) {
                        if (bgEnabled && !"stop".equalsIgnoreCase(outOfRangeMode)) {
                            screen.softSuspend(outOfRangeMode);
                            enforceSoftSuspendLruLimit(maxBg);
                        } else {
                            screen.suspendForRange();
                        }
                    } else {
                        screen.applySavedVolume(windowActive, dist, maxDist);
                    }
                }
            } else if (screen.isSuspendedByRange()) {
                if (chunkLoaded && distSq <= resumeDistSq) {
                    screen.resumeFromRangeIfValid();
                }
            }
        }
    }

    private void enforceSoftSuspendLruLimit(int maxBackgroundBrowsers) {
        int limit = Math.max(0, maxBackgroundBrowsers);
        List<Screen> softScreens = new ArrayList<>();
        for (Screen screen : screens.values()) {
            if (screen.hasBrowser() && screen.isSoftSuspended()) {
                softScreens.add(screen);
            }
        }
        if (softScreens.size() <= limit) {
            return;
        }
        softScreens.sort(Comparator.comparingLong(Screen::getLastActiveAccessMs));
        int toEvict = softScreens.size() - limit;
        for (int i = 0; i < toEvict; i++) {
            softScreens.get(i).suspendForRange();
        }
    }

    public void tickWatchdogs(long nowMs) {
        for (Screen screen : screens.values()) {
            screen.tickWatchdog(nowMs);
        }
    }

    public void onWindowFocusChanged(boolean focused) {
        Minecraft client = Minecraft.getInstance();
        CinemaModClient modClient = CinemaModClient.getInstance();
        VideoSettings settings = modClient != null ? modClient.getVideoSettings() : null;
        int maxDist = settings != null ? settings.getMaxAudioDistance() : 64;
        Vec3 playerPos = (client != null && client.player != null) ? client.player.position() : null;

        for (Screen screen : screens.values()) {
            if (screen.hasBrowser()) {
                double dist = -1.0;
                if (playerPos != null) {
                    double dx = playerPos.x() - screen.getCenterX();
                    double dy = playerPos.y() - screen.getCenterY();
                    double dz = playerPos.z() - screen.getCenterZ();
                    dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                }
                screen.updateWindowFocusState(focused, dist, maxDist);
            }
        }
    }

    public void upgradeFallbackVideos(VideoServiceManager mgr) {
        if (mgr == null) {
            return;
        }
        for (Screen screen : screens.values()) {
            Video existing = screen.getVideo();
            if (existing == null || existing.getVideoInfo() == null || existing.getVideoInfo().getVideoService() == null) {
                continue;
            }
            VideoService oldService = existing.getVideoInfo().getVideoService();
            String serviceName = oldService.getName();
            if (serviceName == null || !mgr.isFallback(oldService) || !mgr.isRegistered(serviceName)) {
                continue;
            }
            VideoService official = mgr.getByName(serviceName);
            if (official == null || mgr.isFallback(official)) {
                continue;
            }

            VideoInfo oldInfo = existing.getVideoInfo();
            VideoInfo upgradedInfo = new VideoInfo(official, oldInfo.getId());
            upgradedInfo.setTitle(oldInfo.getTitle());
            upgradedInfo.setPoster(oldInfo.getPoster());
            upgradedInfo.setThumbnailUrl(oldInfo.getThumbnailUrl());
            upgradedInfo.setDurationSeconds(oldInfo.getDurationSeconds());
            Video upgradedVideo = new Video(upgradedInfo, existing.getStartedAt());

            boolean serviceChanged = !Objects.equals(oldService.getUrl(), official.getUrl())
                    || !Objects.equals(oldService.getStartJs(), official.getStartJs())
                    || !Objects.equals(oldService.getSetVolumeJs(), official.getSetVolumeJs())
                    || !Objects.equals(oldService.getSeekJs(), official.getSeekJs());

            if (serviceChanged && screen.hasBrowser()) {
                screen.closeBrowser();
                screen.loadVideo(upgradedVideo);
            } else {
                screen.replaceVideoMetadata(upgradedVideo);
            }
        }
    }

    private boolean hasAnyLoadedOrSuspendedScreen() {
        for (Screen screen : screens.values()) {
            if (screen.hasBrowser() || screen.isSuspendedByRange()) {
                return true;
            }
        }
        return false;
    }

    public Collection<Screen> getScreens() {
        return screens.values();
    }

    public void syncScreens(List<Screen> incoming) {
        Set<BlockPos> incomingPositions = new HashSet<>();
        for (Screen s : incoming) {
            incomingPositions.add(s.getPos());
        }

        // Remove stale screens that no longer exist on the server (e.g. /cinema remove or /cinema flip)
        for (BlockPos existingPos : List.copyOf(screens.keySet())) {
            if (!incomingPositions.contains(existingPos)) {
                Screen removed = screens.remove(existingPos);
                if (removed != null) {
                    removed.closeBrowser();
                    removed.unregister();
                }
            }
        }

        for (Screen screen : incoming) {
            registerScreen(screen);
        }
    }

    public void registerScreen(Screen screen) {
        Screen old = screens.get(screen.getPos());
        if (old != null) {
            boolean sameGeometry = Float.compare(old.getWidth(), screen.getWidth()) == 0
                    && Float.compare(old.getHeight(), screen.getHeight()) == 0
                    && Objects.equals(old.getFacing(), screen.getFacing())
                    && old.isVisible() == screen.isVisible();
            if (sameGeometry && (old.hasBrowser() || old.isSuspendedByRange() || old.getVideo() != null)) {
                old.setMuted(screen.isMuted());
                if (old.hasBrowser()) {
                    old.applySavedVolume();
                }
                return;
            }
            Video liveVideo = old.getVideo();
            boolean shouldMigrate = liveVideo != null && liveVideo.getVideoInfo() != null
                    && (liveVideo.getVideoInfo().isLivestream()
                    || (NtpTimeSync.nowMillis() - liveVideo.getStartedAt()) / 1000L < liveVideo.getVideoInfo().getDurationSeconds() + 5L);
            old.closeBrowser();
            old.unregister();
            screens.put(screen.getPos(), screen);
            screen.placeBlockIfLoaded();
            if (shouldMigrate) {
                screen.loadVideo(liveVideo);
            }
            return;
        }
        screens.put(screen.getPos(), screen);
        screen.placeBlockIfLoaded();
    }

    public Screen getScreen(BlockPos pos) {
        return screens.get(pos);
    }

    public Screen getScreen(int browserId) {
        for (Screen screen : screens.values()) {
            if (screen.hasBrowser() && screen.getBrowser() != null && screen.getBrowser().getIdentifier() == browserId) {
                return screen;
            }
        }
        return null;
    }

    @Nullable
    public Screen getPrimaryActiveScreen() {
        Screen fallback = null;
        for (Screen screen : screens.values()) {
            if (screen.hasBrowser() && screen.getVideo() != null && !screen.isSoftSuspended()) {
                return screen;
            }
            if (screen.hasBrowser() && screen.getVideo() != null && fallback == null) {
                fallback = screen;
            } else if (screen.hasBrowser() && fallback == null) {
                fallback = screen;
            }
        }
        return fallback;
    }

    public boolean hasActiveScreen() {
        for (Screen screen : screens.values()) {
            if (screen.hasBrowser()) {
                return true;
            }
        }
        return false;
    }

    public void applySubtitlesToAll(boolean enabled) {
        for (Screen screen : screens.values()) {
            if (screen.hasBrowser()) {
                screen.applySubtitles(enabled);
            }
        }
    }

    public void applyVolumeToAll() {
        Minecraft client = Minecraft.getInstance();
        CinemaModClient modClient = CinemaModClient.getInstance();
        VideoSettings settings = modClient != null ? modClient.getVideoSettings() : null;
        int maxDist = settings != null ? settings.getMaxAudioDistance() : 64;
        boolean windowActive = client == null || client.isWindowActive();
        Vec3 playerPos = (client != null && client.player != null) ? client.player.position() : null;

        for (Screen screen : screens.values()) {
            if (screen.hasBrowser()) {
                double dist = -1.0;
                if (playerPos != null) {
                    double dx = playerPos.x() - screen.getCenterX();
                    double dy = playerPos.y() - screen.getCenterY();
                    double dz = playerPos.z() - screen.getCenterZ();
                    dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
                }
                screen.applySavedVolume(windowActive, dist, maxDist);
            }
        }
    }

    public void reloadAll() {
        for (Screen screen : screens.values()) {
            if (screen.hasBrowser()) {
                screen.reload();
            }
        }
    }

    public void unloadAll() {
        quickMuted = false;
        for (Screen screen : screens.values()) {
            screen.closeBrowser();
            screen.unregister();
        }
        screens.clear();
    }

}
