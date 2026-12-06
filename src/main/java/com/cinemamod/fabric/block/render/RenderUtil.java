package com.cinemamod.fabric.block.render;

import com.cinemamod.fabric.CinemaMod;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

public final class RenderUtil {

    public static final int FULL_BRIGHT = 15728880;
    public static final Identifier WHITE_TEXTURE = Identifier.fromNamespaceAndPath(CinemaMod.MODID, "internal/white_1x1");
    private static boolean defaultTexturesRegistered;

    private RenderUtil() {}

    public static void registerDefaultTextures() {
        if (defaultTexturesRegistered || RenderSystem.tryGetDevice() == null) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (client == null) {
            return;
        }
        NativeImage img = new NativeImage(1, 1, false);
        img.setPixelABGR(0, 0, 0xFFFFFFFF);
        DynamicTexture tex = new DynamicTexture(() -> "cinemamod_white_1x1", img);
        client.getTextureManager().register(WHITE_TEXTURE, tex);
        defaultTexturesRegistered = true;
    }

    public static void fixRotation(PoseStack poseStack, String facing) {
        Quaternionf rotation;
        switch (facing) {
            case "NORTH":
                rotation = new Quaternionf().rotationY((float) Math.toRadians(180.0));
                poseStack.translate(0f, 0f, 1f);
                break;
            case "WEST":
                rotation = new Quaternionf().rotationY((float) Math.toRadians(-90.0));
                break;
            case "EAST":
                rotation = new Quaternionf().rotationY((float) Math.toRadians(90.0));
                poseStack.translate(-1f, 0f, 1f);
                break;
            default:
                rotation = new Quaternionf();
                poseStack.translate(-1f, 0f, 0f);
                break;
        }
        poseStack.mulPose(new Matrix4f().rotation(rotation));
    }

    public static void moveForward(PoseStack poseStack, String facing, float amount) {
        switch (facing) {
            case "NORTH":
                poseStack.translate(0f, 0f, -amount);
                break;
            case "WEST":
                poseStack.translate(-amount, 0f, 0f);
                break;
            case "EAST":
                poseStack.translate(amount, 0f, 0f);
                break;
            default:
                poseStack.translate(0f, 0f, amount);
                break;
        }
    }

    public static void moveHorizontal(PoseStack poseStack, String facing, float amount) {
        switch (facing) {
            case "NORTH":
                poseStack.translate(-amount, 0f, 0f);
                break;
            case "WEST":
                poseStack.translate(0f, 0f, amount);
                break;
            case "EAST":
                poseStack.translate(0f, 0f, -amount);
                break;
            default:
                poseStack.translate(amount, 0f, 0f);
                break;
        }
    }

    public static void moveVertical(PoseStack poseStack, float amount) {
        poseStack.translate(0f, amount, 0f);
    }

    public static void submitTexturedQuad(PoseStack poseStack, SubmitNodeCollector collector, Identifier textureId) {
        submitColoredTexturedQuad(poseStack, collector, textureId, 255, 255, 255, 255);
    }

    public static void submitSolidBlackQuad(PoseStack poseStack, SubmitNodeCollector collector) {
        registerDefaultTextures();
        if (!defaultTexturesRegistered) {
            return;
        }
        submitColoredTexturedQuad(poseStack, collector, WHITE_TEXTURE, 0, 0, 0, 255);
    }

    public static void submitColoredTexturedQuad(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            Identifier textureId,
            int r,
            int g,
            int b,
            int a
    ) {
        RenderType renderType = (a >= 255)
                ? RenderTypes.entityCutout(textureId)
                : RenderTypes.entityTranslucent(textureId);
        collector.submitCustomGeometry(poseStack, renderType, (pose, vc) -> {
            emitVertex(vc, pose, 0.0f, -1.0f, 0.0f, r, g, b, a, 0.0f, 1.0f);
            emitVertex(vc, pose, 1.0f, -1.0f, 0.0f, r, g, b, a, 1.0f, 1.0f);
            emitVertex(vc, pose, 1.0f, 0.0f, 0.0f, r, g, b, a, 1.0f, 0.0f);
            emitVertex(vc, pose, 0.0f, 0.0f, 0.0f, r, g, b, a, 0.0f, 0.0f);
        });
    }

    public static void submitAmbientGlowQuad(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            Identifier textureId,
            float minX,
            float maxX,
            float minY,
            float maxY
    ) {
        RenderType renderType = RenderTypes.entityTranslucent(textureId);
        collector.submitCustomGeometry(poseStack, renderType, (pose, vc) -> {
            emitVertex(vc, pose, minX, minY, 0.0f, 255, 255, 255, 255, 0.0f, 1.0f);
            emitVertex(vc, pose, maxX, minY, 0.0f, 255, 255, 255, 255, 1.0f, 1.0f);
            emitVertex(vc, pose, maxX, maxY, 0.0f, 255, 255, 255, 255, 1.0f, 0.0f);
            emitVertex(vc, pose, minX, maxY, 0.0f, 255, 255, 255, 255, 0.0f, 0.0f);
        });
    }

    private static void emitVertex(
            VertexConsumer vc,
            PoseStack.Pose pose,
            float x,
            float y,
            float z,
            int r,
            int g,
            int b,
            int a,
            float u,
            float v
    ) {
        vc.addVertex(pose, x, y, z)
                .setColor(r, g, b, a)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(FULL_BRIGHT)
                .setNormal(pose, 0.0f, 0.0f, 1.0f);
    }

}
