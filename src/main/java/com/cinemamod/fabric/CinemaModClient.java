package com.cinemamod.fabric;

import com.cinemamod.fabric.block.PreviewScreenBlock;
import com.cinemamod.fabric.block.PreviewScreenBlockEntity;
import com.cinemamod.fabric.block.ScreenBlock;
import com.cinemamod.fabric.block.ScreenBlockEntity;
import com.cinemamod.fabric.block.render.PreviewScreenBlockEntityRenderer;
import com.cinemamod.fabric.block.render.ScreenBlockEntityRenderer;
import com.cinemamod.fabric.block.render.WorldScreenRenderer;
import com.cinemamod.fabric.cef.CefUtil;
import com.cinemamod.fabric.gui.VideoQueueScreen;
import com.cinemamod.fabric.gui.VideoRequestBrowser;
import com.cinemamod.fabric.screen.PreviewScreenManager;
import com.cinemamod.fabric.screen.ScreenManager;
import com.cinemamod.fabric.service.VideoServiceManager;
import com.cinemamod.fabric.util.ImageUtil;
import com.cinemamod.fabric.util.NetworkUtil;
import com.cinemamod.fabric.video.list.VideoListManager;
import com.cinemamod.fabric.video.queue.VideoQueue;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

import java.io.IOException;

public class CinemaModClient implements ClientModInitializer {

    public static final KeyMapping.Category KEYBIND_CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath(CinemaMod.MODID, "keybinds"));

    private static CinemaModClient instance;

    public static CinemaModClient getInstance() {
        return instance;
    }

    private VideoServiceManager videoServiceManager;
    private ScreenManager screenManager;
    private PreviewScreenManager previewScreenManager;
    private VideoSettings videoSettings;
    private VideoListManager videoListManager;
    private VideoQueue videoQueue;
    private int pendingReadyTicks = -1;

    public VideoServiceManager getVideoServiceManager() {
        return videoServiceManager;
    }

    public ScreenManager getScreenManager() {
        return screenManager;
    }

    public PreviewScreenManager getPreviewScreenManager() {
        return previewScreenManager;
    }

    public VideoSettings getVideoSettings() {
        return videoSettings;
    }

    public VideoListManager getVideoListManager() {
        return videoListManager;
    }

    public VideoQueue getVideoQueue() {
        return videoQueue;
    }

    @Override
    public void onInitializeClient() {
        instance = this;

        ScreenBlock.register();
        ScreenBlockEntity.register();
        ScreenBlockEntityRenderer.register();

        PreviewScreenBlock.register();
        PreviewScreenBlockEntity.register();
        PreviewScreenBlockEntityRenderer.register();

        NetworkUtil.registerPayloadsAndReceivers();

        videoServiceManager = new VideoServiceManager();
        screenManager = new ScreenManager();
        previewScreenManager = new PreviewScreenManager();
        videoSettings = new VideoSettings();
        videoListManager = new VideoListManager();
        videoQueue = new VideoQueue();

        screenManager.registerChunkListener();
        previewScreenManager.registerChunkListener();

        try {
            videoSettings.load();
        } catch (IOException e) {
            CinemaMod.LOGGER.warning("Could not load video settings: " + e.getMessage());
        }

        // Render screens & preview screens directly in world without entity/block culling issues
        LevelRenderEvents.COLLECT_SUBMITS.register(WorldScreenRenderer::render);

        // Hide crosshair while a screen is playing if configured
        HudElementRegistry.replaceElement(VanillaHudElements.CROSSHAIR, original -> (graphics, deltaTracker) -> {
            if (!(screenManager.hasActiveScreen() && videoSettings.isHideCrosshair())) {
                original.extractRenderState(graphics, deltaTracker);
            }
        });

        // Prevent accidental Q-drop while actively watching a cinema screen & send delayed client_ready sync
        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            if (pendingReadyTicks > 0) {
                pendingReadyTicks--;
                if (pendingReadyTicks == 0 && client.getConnection() != null) {
                    NetworkUtil.sendClientReadyPacket();
                }
            }
            if (screenManager.hasActiveScreen() && client.options != null) {
                while (client.options.keyDrop.consumeClick()) {
                    // swallow accidental drops while watching
                }
            }
        });

        // Notify server immediately on join and again 40 ticks later after shaders/chunks settle
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> client.execute(() -> {
            NetworkUtil.sendClientReadyPacket();
            pendingReadyTicks = 40;
        }));

        // Cleanup everything cleanly on server disconnect
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
            pendingReadyTicks = -1;
            screenManager.unloadAll();
            previewScreenManager.unloadAll();
            videoServiceManager.unregisterAll();
            videoListManager.reset();
            videoQueue.clear();
            ImageUtil.clearCache();
        }));

        // Dispose JCEF on game exit
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            screenManager.unloadAll();
            previewScreenManager.unloadAll();
            ImageUtil.clearCache();
            CefUtil.dispose();
        });

        new WindowFocusMuteThread().start();

        VideoQueueScreen.registerKeyInput();
        VideoRequestBrowser.registerKeyInput();
    }

}
