package com.cinemamod.fabric.block.render;

import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.VideoSettings;
import com.cinemamod.fabric.screen.PreviewScreen;
import com.cinemamod.fabric.screen.PreviewScreenManager;
import com.cinemamod.fabric.screen.Screen;
import com.cinemamod.fabric.screen.ScreenManager;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class WorldScreenRenderer {

    private static final double MAX_DISTANCE_SQ = 256.0 * 256.0;
    private static final double PREVIEW_WIDTH = 3.0;
    private static final double PREVIEW_HEIGHT = 2.0;
    private static final double PREVIEW_BOUNDING_RADIUS = 0.5 * Math.hypot(PREVIEW_WIDTH, PREVIEW_HEIGHT);

    private WorldScreenRenderer() {}

    public static void render(LevelRenderContext context) {
        CinemaModClient modClient = CinemaModClient.getInstance();
        if (modClient == null || context.levelState() == null) {
            return;
        }
        CameraRenderState cameraState = context.levelState().cameraRenderState;
        if (cameraState == null || cameraState.pos == null) {
            return;
        }

        Vec3 camPos = cameraState.pos;
        Vector3f camForward = computeCameraForward(cameraState);
        PoseStack poseStack = context.poseStack();
        SubmitNodeCollector collector = context.submitNodeCollector();
        if (poseStack == null || collector == null) {
            return;
        }

        ScreenManager screenManager = modClient.getScreenManager();
        if (screenManager != null) {
            for (Screen screen : screenManager.getScreens()) {
                if (!screen.isVisible()) {
                    continue;
                }
                double cx = screen.getCenterX();
                double cy = screen.getCenterY();
                double cz = screen.getCenterZ();
                if (distSq(cx, cy, cz, camPos) > MAX_DISTANCE_SQ) {
                    continue;
                }
                double radius = 0.5 * Math.hypot(screen.getWidth(), screen.getHeight());
                if (isBehindCamera(camPos, camForward, cx, cy, cz, radius)) {
                    // Skip GPU texture upload & quad submission while behind camera; audio/browser stay active
                    continue;
                }
                renderScreen(screen, camPos, poseStack, collector);
            }
        }

        PreviewScreenManager previewManager = modClient.getPreviewScreenManager();
        if (previewManager != null) {
            for (PreviewScreen ps : previewManager.getPreviewScreens()) {
                double cx = getPreviewCenterX(ps);
                double cy = ps.getY() + 1.0 - PREVIEW_HEIGHT * 0.5;
                double cz = getPreviewCenterZ(ps);
                if (distSq(cx, cy, cz, camPos) > MAX_DISTANCE_SQ) {
                    continue;
                }
                if (isBehindCamera(camPos, camForward, cx, cy, cz, PREVIEW_BOUNDING_RADIUS)) {
                    continue;
                }
                renderPreviewScreen(ps, camPos, poseStack, collector);
            }
        }
    }

    @Nullable
    private static Vector3f computeCameraForward(CameraRenderState cameraState) {
        if (cameraState.orientation == null) {
            return null;
        }
        return new Vector3f(0.0f, 0.0f, -1.0f).rotate(cameraState.orientation);
    }

    private static boolean isBehindCamera(
            Vec3 camPos,
            @Nullable Vector3f camForward,
            double centerX,
            double centerY,
            double centerZ,
            double boundingRadius
    ) {
        if (camForward == null) {
            return false;
        }
        double dx = centerX - camPos.x();
        double dy = centerY - camPos.y();
        double dz = centerZ - camPos.z();
        double dot = dx * camForward.x() + dy * camForward.y() + dz * camForward.z();
        return dot < -boundingRadius;
    }

    private static double getPreviewCenterX(PreviewScreen ps) {
        String f = ps.getFacing() != null ? ps.getFacing() : "SOUTH";
        return switch (f) {
            case "NORTH" -> ps.getX() + 1.0 - PREVIEW_WIDTH * 0.5;
            case "WEST", "EAST" -> ps.getX() + 0.5;
            default -> ps.getX() + PREVIEW_WIDTH * 0.5;
        };
    }

    private static double getPreviewCenterZ(PreviewScreen ps) {
        String f = ps.getFacing() != null ? ps.getFacing() : "SOUTH";
        return switch (f) {
            case "WEST" -> ps.getZ() + PREVIEW_WIDTH * 0.5;
            case "EAST" -> ps.getZ() + 1.0 - PREVIEW_WIDTH * 0.5;
            default -> ps.getZ() + 0.5;
        };
    }

    private static double distSq(double x, double y, double z, Vec3 camPos) {
        double dx = x - camPos.x();
        double dy = y - camPos.y();
        double dz = z - camPos.z();
        return dx * dx + dy * dy + dz * dz;
    }

    private static void renderScreen(Screen screen, Vec3 camPos, PoseStack poseStack, SubmitNodeCollector collector) {
        Identifier browserTex = screen.hasBrowser()
                ? screen.getBrowser().renderer.getTextureIdentifier()
                : null;
        Identifier ambientTex = (browserTex != null && screen.hasBrowser())
                ? screen.getBrowser().renderer.getAmbientTextureIdentifier()
                : null;

        CinemaModClient modClient = CinemaModClient.getInstance();
        VideoSettings settings = modClient != null ? modClient.getVideoSettings() : null;
        if (browserTex != null && ambientTex != null && settings != null
                && settings.isAmbientEnabled() && settings.getAmbientIntensity() > 0.01f) {
            float spreadY = settings.getAmbientSpread();
            float spreadX = spreadY * (screen.getHeight() / Math.max(1.0f, screen.getWidth()));

            poseStack.pushPose();
            poseStack.translate(
                    (float) (screen.getX() - camPos.x()),
                    (float) (screen.getY() - camPos.y()),
                    (float) (screen.getZ() - camPos.z())
            );
            poseStack.translate(1.0f, 1.0f, 0.0f);
            RenderUtil.moveForward(poseStack, screen.getFacing(), 0.003f);
            RenderUtil.fixRotation(poseStack, screen.getFacing());
            poseStack.scale(screen.getWidth(), screen.getHeight(), 1.0f);
            RenderUtil.submitAmbientGlowQuad(
                    poseStack,
                    collector,
                    ambientTex,
                    -spreadX,
                    1.0f + spreadX,
                    -(1.0f + spreadY),
                    spreadY
            );
            poseStack.popPose();
        }

        poseStack.pushPose();
        poseStack.translate(
                (float) (screen.getX() - camPos.x()),
                (float) (screen.getY() - camPos.y()),
                (float) (screen.getZ() - camPos.z())
        );
        poseStack.translate(1.0f, 1.0f, 0.0f);
        RenderUtil.moveForward(poseStack, screen.getFacing(), 0.008f);
        RenderUtil.fixRotation(poseStack, screen.getFacing());
        poseStack.scale(screen.getWidth(), screen.getHeight(), 1.0f);
        if (browserTex != null) {
            RenderUtil.submitTexturedQuad(poseStack, collector, browserTex);
        } else {
            RenderUtil.submitSolidBlackQuad(poseStack, collector);
        }
        poseStack.popPose();
    }

    private static void renderPreviewScreen(PreviewScreen ps, Vec3 camPos, PoseStack poseStack, SubmitNodeCollector collector) {
        double relX = ps.getX() - camPos.x();
        double relY = ps.getY() - camPos.y();
        double relZ = ps.getZ() - camPos.z();

        Identifier bgTex = ps.hasVideoInfo() ? ps.getActiveTexture() : ps.getStaticTexture();
        if (bgTex != null) {
            poseStack.pushPose();
            poseStack.translate((float) relX, (float) relY, (float) relZ);
            poseStack.translate(1f, 1f, 0f);
            RenderUtil.moveForward(poseStack, ps.getFacing(), 0.008f);
            RenderUtil.fixRotation(poseStack, ps.getFacing());
            poseStack.scale(3f, 2f, 1f);
            RenderUtil.submitTexturedQuad(poseStack, collector, bgTex);
            poseStack.popPose();
        }

        Identifier thumbTex = ps.getThumbnailTexture();
        if (thumbTex != null) {
            poseStack.pushPose();
            poseStack.translate((float) relX, (float) relY, (float) relZ);
            poseStack.translate(1f, 1f, 0f);
            RenderUtil.moveHorizontal(poseStack, ps.getFacing(), 0.5f);
            RenderUtil.moveVertical(poseStack, -1f / 3f);
            RenderUtil.moveForward(poseStack, ps.getFacing(), 0.01f);
            RenderUtil.fixRotation(poseStack, ps.getFacing());
            poseStack.scale(3f / 1.5f, 2f / 1.5f, 1f);
            RenderUtil.submitTexturedQuad(poseStack, collector, thumbTex);
            poseStack.popPose();
        }

        String topText = (ps.hasVideoInfo() && ps.getVideoInfo() != null)
                ? ps.getVideoInfo().getTitleShort()
                : "NOTHING PLAYING";
        String bottomText = (ps.hasVideoInfo() && ps.getVideoInfo() != null)
                ? ps.getVideoInfo().getPoster()
                : "";

        poseStack.pushPose();
        poseStack.translate((float) relX, (float) relY, (float) relZ);
        poseStack.translate(1f, 1f, 0f);
        RenderUtil.moveHorizontal(poseStack, ps.getFacing(), 0.1f);
        RenderUtil.moveVertical(poseStack, -0.15f);
        RenderUtil.moveForward(poseStack, ps.getFacing(), 0.01f);
        RenderUtil.fixRotation(poseStack, ps.getFacing());
        poseStack.mulPose(new Matrix4f().rotation(new Quaternionf().rotationX((float) Math.toRadians(180.0))));
        poseStack.scale(0.02f, 0.02f, 0.02f);

        if (topText != null && !topText.isEmpty()) {
            collector.submitText(
                    poseStack, 0f, 0f,
                    Component.literal(topText).getVisualOrderText(),
                    false, Font.DisplayMode.NORMAL,
                    RenderUtil.FULL_BRIGHT, 0xFFFFFFFF, 0, 0
            );
        }
        if (bottomText != null && !bottomText.isEmpty()) {
            RenderUtil.moveVertical(poseStack, 78f);
            collector.submitText(
                    poseStack, 0f, 0f,
                    Component.literal(bottomText).getVisualOrderText(),
                    false, Font.DisplayMode.NORMAL,
                    RenderUtil.FULL_BRIGHT, 0xFFFFFFFF, 0, 0
            );
        }
        poseStack.popPose();
    }

}
