package com.cinemamod.fabric.block.render;

import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.block.PreviewScreenBlockEntity;
import com.cinemamod.fabric.screen.PreviewScreen;
import com.cinemamod.fabric.screen.PreviewScreenManager;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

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
        PreviewScreenManager manager = CinemaModClient.getInstance().getPreviewScreenManager();
        PreviewScreen previewScreen = manager != null ? manager.getPreviewScreen(entity.getBlockPos()) : null;
        if (previewScreen == null) {
            state.present = false;
            return;
        }
        state.present = true;
        state.facing = previewScreen.getFacing();
        state.backgroundTexture = previewScreen.hasVideoInfo()
                ? previewScreen.getActiveTexture()
                : previewScreen.getStaticTexture();
        state.thumbnailTexture = previewScreen.getThumbnailTexture();
        if (previewScreen.hasVideoInfo() && previewScreen.getVideoInfo() != null) {
            state.topText = previewScreen.getVideoInfo().getTitleShort();
            state.bottomText = previewScreen.getVideoInfo().getPoster();
        } else {
            state.topText = "NOTHING PLAYING";
            state.bottomText = "";
        }
    }

    @Override
    public void submit(
            PreviewScreenBlockEntityRenderState state,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            CameraRenderState cameraState
    ) {
        if (!state.present) {
            return;
        }
        renderScreenTexture(state, poseStack, collector);
        renderVideoThumbnail(state, poseStack, collector);
        renderScreenText(state, poseStack, collector);
    }

    private static void renderScreenTexture(PreviewScreenBlockEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector) {
        if (state.backgroundTexture == null) {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(1f, 1f, 0f);
        RenderUtil.moveForward(poseStack, state.facing, 0.008f);
        RenderUtil.fixRotation(poseStack, state.facing);
        poseStack.scale(3f, 2f, 1f);
        RenderUtil.submitTexturedQuad(poseStack, collector, state.backgroundTexture);
        poseStack.popPose();
    }

    private static void renderVideoThumbnail(PreviewScreenBlockEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector) {
        if (state.thumbnailTexture == null) {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(1f, 1f, 0f);
        RenderUtil.moveHorizontal(poseStack, state.facing, 0.5f);
        RenderUtil.moveVertical(poseStack, -1f / 3f);
        RenderUtil.moveForward(poseStack, state.facing, 0.01f);
        RenderUtil.fixRotation(poseStack, state.facing);
        poseStack.scale(3f / 1.5f, 2f / 1.5f, 1f);
        RenderUtil.submitTexturedQuad(poseStack, collector, state.thumbnailTexture);
        poseStack.popPose();
    }

    private static void renderScreenText(PreviewScreenBlockEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector) {
        poseStack.pushPose();
        poseStack.translate(1f, 1f, 0f);
        RenderUtil.moveHorizontal(poseStack, state.facing, 0.1f);
        RenderUtil.moveVertical(poseStack, -0.15f);
        RenderUtil.moveForward(poseStack, state.facing, 0.01f);
        RenderUtil.fixRotation(poseStack, state.facing);
        poseStack.mulPose(new Matrix4f().rotation(new Quaternionf().rotationX((float) Math.toRadians(180.0))));
        poseStack.scale(0.02f, 0.02f, 0.02f);

        if (state.topText != null && !state.topText.isEmpty()) {
            collector.submitText(
                    poseStack,
                    0f,
                    0f,
                    Component.literal(state.topText).getVisualOrderText(),
                    false,
                    Font.DisplayMode.NORMAL,
                    RenderUtil.FULL_BRIGHT,
                    0xFFFFFFFF,
                    0,
                    0
            );
        }

        if (state.bottomText != null && !state.bottomText.isEmpty()) {
            RenderUtil.moveVertical(poseStack, 78f);
            collector.submitText(
                    poseStack,
                    0f,
                    0f,
                    Component.literal(state.bottomText).getVisualOrderText(),
                    false,
                    Font.DisplayMode.NORMAL,
                    RenderUtil.FULL_BRIGHT,
                    0xFFFFFFFF,
                    0,
                    0
            );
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
        BlockEntityRenderers.register(PreviewScreenBlockEntity.PREVIEW_SCREEN_BLOCK_ENTITY, PreviewScreenBlockEntityRenderer::new);
    }

}
