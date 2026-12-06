package com.cinemamod.fabric.screen;

import net.minecraft.core.BlockPos;

import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class PreviewScreenManager {

    private final Map<BlockPos, PreviewScreen> previewScreens;

    public PreviewScreenManager() {
        previewScreens = new ConcurrentHashMap<>();
    }

    public Collection<PreviewScreen> getPreviewScreens() {
        return previewScreens.values();
    }

    public void registerChunkListener() {
        // Rendered directly via WorldScreenRenderer without placing world blocks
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
