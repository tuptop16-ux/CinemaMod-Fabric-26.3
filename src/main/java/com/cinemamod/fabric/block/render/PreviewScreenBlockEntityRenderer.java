package com.cinemamod.fabric.block.render;

import com.cinemamod.fabric.block.PreviewScreenBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Preview screen geometry is rendered exclusively via WorldScreenRenderer
 * (LevelRenderEvents.COLLECT_SUBMITS) to prevent Z-fighting, double rendering,
 * and unwanted Iris shadow-map rasterization.
 */
public class PreviewScreenBlockEntityRenderer implements BlockEntityRenderer<PreviewScreenBlockEntity, PreviewScreenBlockEntityRenderState> {

    public PreviewScreenBlockEntityRenderer(BlockEntityRendererProvider.Context ctx) {
    }

    @Override
    public PreviewScreenBlockEntityRenderState createRenderState() {
        return new PreviewScreenBlockEntityRenderState();
    }

    @Override
    public void extractRenderState(
            PreviewScreenBlockEntity entity,
            PreviewScreenBlockEntityRenderState state,
            float partialTick,
            Vec3 cameraPos,
            @Nullable ModelFeatureRenderer.CrumblingOverlay crumblingOverlay
    ) {
        BlockEntityRenderState.extractBase(entity, state, crumblingOverlay);
        state.present = false;
        state.backgroundTexture = null;
        state.thumbnailTexture = null;
        state.topText = "";
        state.bottomText = "";
    }

    @Override
    public void submit(
            PreviewScreenBlockEntityRenderState state,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            CameraRenderState cameraState
    ) {
        // Intentionally no-op: rendered solely by WorldScreenRenderer.
    }

    @Override
    public boolean shouldRenderOffScreen() {
        return false;
    }

    @Override
    public int getViewDistance() {
        return 256;
    }

    public static void register() {
        BlockEntityRenderers.register(PreviewScreenBlockEntity.PREVIEW_SCREEN_BLOCK_ENTITY, PreviewScreenBlockEntityRenderer::new);
    }

}
