package com.cinemamod.fabric.screen;

import com.cinemamod.fabric.block.PreviewScreenBlock;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.minecraft.core.BlockPos;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class PreviewScreenManager {

    private final Map<BlockPos, PreviewScreen> previewScreens;

    public PreviewScreenManager() {
        previewScreens = new ConcurrentHashMap<>();
    }

    public void registerChunkListener() {
        ClientChunkEvents.CHUNK_LOAD.register((clientLevel, levelChunk) -> {
            int cx = levelChunk.getPos().x();
            int cz = levelChunk.getPos().z();
            for (PreviewScreen ps : previewScreens.values()) {
                if ((ps.getX() >> 4) == cx && (ps.getZ() >> 4) == cz) {
                    clientLevel.setBlock(ps.getBlockPos(), PreviewScreenBlock.PREVIEW_SCREEN_BLOCK.defaultBlockState(), 3);
                }
            }
        });
    }

    public void addPreviewScreen(PreviewScreen previewScreen) {
        PreviewScreen old = previewScreens.remove(previewScreen.getBlockPos());
        if (old != null) {
            old.unregister();
        }
        previewScreens.put(previewScreen.getBlockPos(), previewScreen);
        previewScreen.placeBlockIfLoaded();
    }

    public PreviewScreen getPreviewScreen(BlockPos blockPos) {
        return previewScreens.get(blockPos);
    }

    public void unloadAll() {
        previewScreens.values().forEach(PreviewScreen::unregister);
        previewScreens.clear();
    }

}
