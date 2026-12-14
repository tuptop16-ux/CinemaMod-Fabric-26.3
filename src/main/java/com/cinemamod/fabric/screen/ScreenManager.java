package com.cinemamod.fabric.screen;

import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.VideoSettings;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class ScreenManager {

    private final ConcurrentHashMap<BlockPos, Screen> screens;

    public ScreenManager() {
        screens = new ConcurrentHashMap<>();
    }

    public void registerChunkListener() {
        ClientChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> {
            ChunkPos unloadedPos = chunk.getPos();
            for (Screen screen : screens.values()) {
                int cx = screen.getX() >> 4;
                int cz = screen.getZ() >> 4;
                if (cx == unloadedPos.x() && cz == unloadedPos.z()) {
                    screen.suspendForRange();
                }
            }
        });
    }

    /**
     * Checks chunk loaded state and distance to player every few ticks so audio NEVER leaks
     * when leaving the theater area, teleporting, or moving out of range.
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
        double resumeDist = maxDist > 8 ? maxDist - 4.0 : maxDist * 0.85;
        double resumeDistSq = maxDist > 0 ? resumeDist * resumeDist : Double.POSITIVE_INFINITY;

        Vec3 playerPos = client.player.position();
        for (Screen screen : screens.values()) {
            int cx = screen.getX() >> 4;
            int cz = screen.getZ() >> 4;
            boolean chunkLoaded = client.level.hasChunk(cx, cz);

            double dx = playerPos.x() - screen.getCenterX();
            double dy = playerPos.y() - screen.getCenterY();
            double dz = playerPos.z() - screen.getCenterZ();
            double distSq = dx * dx + dy * dy + dz * dz;

            if (screen.hasBrowser()) {
                if (!chunkLoaded || distSq > maxDistSq) {
                    screen.suspendForRange();
                }
            } else if (screen.isSuspendedByRange()) {
                if (chunkLoaded && distSq <= resumeDistSq) {
                    screen.resumeFromRangeIfValid();
                }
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
            if (old.hasBrowser()
                    && Float.compare(old.getWidth(), screen.getWidth()) == 0
                    && Float.compare(old.getHeight(), screen.getHeight()) == 0
                    && Objects.equals(old.getFacing(), screen.getFacing())
                    && old.isVisible() == screen.isVisible()) {
                old.setMuted(screen.isMuted());
                old.applySavedVolume();
                return;
            }
            old.closeBrowser();
            old.unregister();
        }
        screens.put(screen.getPos(), screen);
        screen.placeBlockIfLoaded();
    }

    public Screen getScreen(BlockPos pos) {
        return screens.get(pos);
    }

    public Screen getScreen(int browserId) {
        for (Screen screen : screens.values()) {
            if (screen.hasBrowser() && screen.getBrowser().getIdentifier() == browserId) {
                return screen;
            }
        }
        return null;
    }

    @Nullable
    public Screen getPrimaryActiveScreen() {
        Screen fallback = null;
        for (Screen screen : screens.values()) {
            if (screen.hasBrowser() && screen.getVideo() != null) {
                return screen;
            }
            if (screen.hasBrowser() && fallback == null) {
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
        for (Screen screen : screens.values()) {
            if (screen.hasBrowser()) {
                screen.applySavedVolume();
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
        for (Screen screen : screens.values()) {
            screen.closeBrowser();
            screen.unregister();
        }
        screens.clear();
    }

}
