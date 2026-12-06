package com.cinemamod.fabric.screen;

import com.cinemamod.fabric.block.ScreenBlock;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.minecraft.core.BlockPos;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class ScreenManager {

    private final ConcurrentHashMap<BlockPos, Screen> screens;

    public ScreenManager() {
        screens = new ConcurrentHashMap<>();
    }

    public void registerChunkListener() {
        ClientChunkEvents.CHUNK_LOAD.register((clientLevel, levelChunk) -> {
            int cx = levelChunk.getPos().x();
            int cz = levelChunk.getPos().z();
            for (Screen screen : screens.values()) {
                if ((screen.getX() >> 4) == cx && (screen.getZ() >> 4) == cz) {
                    clientLevel.setBlock(screen.getPos(), ScreenBlock.SCREEN_BLOCK.defaultBlockState(), 3);
                }
            }
        });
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
            // Preserve active browser ONLY if dimensions/facing match and just refreshed, otherwise clean reset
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

    public boolean hasActiveScreen() {
        for (Screen screen : screens.values()) {
            if (screen.hasBrowser()) {
                return true;
            }
        }
        return false;
    }

    public void unloadAll() {
        for (Screen screen : screens.values()) {
            screen.closeBrowser();
            screen.unregister();
        }
        screens.clear();
    }

}
