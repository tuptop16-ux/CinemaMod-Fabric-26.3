package com.cinemamod.fabric.block.render;

import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.VideoSettings;
import com.cinemamod.fabric.block.ScreenBlockEntity;
import com.cinemamod.fabric.screen.Screen;
import com.cinemamod.fabric.screen.ScreenManager;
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

public class ScreenBlockEntityRenderer implements BlockEntityRenderer<ScreenBlockEntity, ScreenBlockEntityRenderState> {

    public ScreenBlockEntityRenderer(BlockEntityRendererProvider.Context ctx) {
    }

    @Override
    public ScreenBlockEntityRenderState createRenderState() {
        return new ScreenBlockEntityRenderState();
    }

    @Override
    public void extractRenderState(
            ScreenBlockEntity entity,
            ScreenBlockEntityRenderState state,
            float partialTick,
            Vec3 cameraPos,
            @Nullable ModelFeatureRenderer.CrumblingOverlay crumblingOverlay
    ) {
        BlockEntityRenderState.extractBase(entity, state, crumblingOverlay);
        ScreenManager screenManager = CinemaModClient.getInstance().getScreenManager();
        Screen screen = screenManager != null ? screenManager.getScreen(entity.getBlockPos()) : null;
        if (screen == null || !screen.isVisible()) {
            state.visible = false;
            state.browserTexture = null;
            state.ambientTexture = null;
            return;
        }
        state.visible = true;
        state.facing = screen.getFacing();
        state.width = screen.getWidth();
        state.height = screen.getHeight();
        state.browserTexture = screen.hasBrowser()
                ? screen.getBrowser().renderer.getTextureIdentifier()
                : null;
        VideoSettings settings = CinemaModClient.getInstance().getVideoSettings();
        boolean showAmbient = state.browserTexture != null
                && screen.hasBrowser()
                && settings != null
                && settings.isAmbientEnabled()
                && settings.getAmbientIntensity() > 0.01f;
        state.ambientTexture = showAmbient ? screen.getBrowser().renderer.getAmbientTextureIdentifier() : null;
        if (state.ambientTexture != null) {
            float spreadY = settings.getAmbientSpread();
            state.ambientSpreadY = spreadY;
            state.ambientSpreadX = spreadY * (state.height / Math.max(1.0f, state.width));
        } else {
            state.ambientSpreadX = 0.0f;
            state.ambientSpreadY = 0.0f;
        }
    }

    @Override
    public void submit(
            ScreenBlockEntityRenderState state,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            CameraRenderState cameraState
    ) {
        if (!state.visible) {
            return;
        }
        if (state.browserTexture != null && state.ambientTexture != null) {
            poseStack.pushPose();
            poseStack.translate(1.0f, 1.0f, 0.0f);
            RenderUtil.moveForward(poseStack, state.facing, 0.003f);
            RenderUtil.fixRotation(poseStack, state.facing);
            poseStack.scale(state.width, state.height, 1.0f);
            RenderUtil.submitAmbientGlowQuad(
                    poseStack,
                    collector,
                    state.ambientTexture,
                    -state.ambientSpreadX,
                    1.0f + state.ambientSpreadX,
                    -(1.0f + state.ambientSpreadY),
                    state.ambientSpreadY
            );
            poseStack.popPose();
        }
        poseStack.pushPose();
        poseStack.translate(1.0f, 1.0f, 0.0f);
        RenderUtil.moveForward(poseStack, state.facing, 0.008f);
        RenderUtil.fixRotation(poseStack, state.facing);
        // Keep Z scale non-zero so JOML normal matrix inverse stays valid
        poseStack.scale(state.width, state.height, 1.0f);
        if (state.browserTexture != null) {
            RenderUtil.submitTexturedQuad(poseStack, collector, state.browserTexture);
        } else {
            RenderUtil.submitSolidBlackQuad(poseStack, collector);
        }
        poseStack.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen() {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 256;
    }

    public static void register() {
        BlockEntityRenderers.register(ScreenBlockEntity.SCREEN_BLOCK_ENTITY, ScreenBlockEntityRenderer::new);
    }

}
