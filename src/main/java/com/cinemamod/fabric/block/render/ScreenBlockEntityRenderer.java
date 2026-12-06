package com.cinemamod.fabric.block.render;

import com.cinemamod.fabric.CinemaModClient;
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
            return;
        }
        state.visible = true;
        state.facing = screen.getFacing();
        state.width = screen.getWidth();
        state.height = screen.getHeight();
        state.browserTexture = screen.hasBrowser()
                ? screen.getBrowser().renderer.getTextureIdentifier()
                : null;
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
