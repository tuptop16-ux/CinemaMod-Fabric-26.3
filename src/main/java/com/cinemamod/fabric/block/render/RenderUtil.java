package com.cinemamod.fabric.block.render;

import com.cinemamod.fabric.CinemaMod;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

public final class RenderUtil {

    public static final int FULL_BRIGHT = 15728880;
    public static final Identifier WHITE_TEXTURE = Identifier.fromNamespaceAndPath(CinemaMod.MODID, "internal/white_1x1");
    private static volatile boolean defaultTexturesRegistered;

    private static final RenderPipeline SCREEN_OPAQUE_PIPELINE = baseUnlitEntityBuilder(
            Identifier.fromNamespaceAndPath(CinemaMod.MODID, "pipeline/screen_opaque")
    )
            .withColorTargetState(ColorTargetState.DEFAULT)
            .withDepthStencilState(DepthStencilState.DEFAULT)
            .build();

    private static final RenderPipeline SCREEN_TRANSLUCENT_PIPELINE = baseUnlitEntityBuilder(
            Identifier.fromNamespaceAndPath(CinemaMod.MODID, "pipeline/screen_translucent")
    )
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
            .build();

    private static final Map<Identifier, RenderType> OPAQUE_SCREEN_TYPES = new ConcurrentHashMap<>();
    private static final Map<Identifier, RenderType> TRANSLUCENT_SCREEN_TYPES = new ConcurrentHashMap<>();
    private static final AtomicBoolean IRIS_INIT_ATTEMPTED = new AtomicBoolean(false);

    private static volatile boolean irisChecked;
    private static volatile Object irisApiInstance;
    private static volatile Method irisIsShadowPassMethod;

    private RenderUtil() {}

    private static RenderPipeline.Builder baseUnlitEntityBuilder(Identifier location) {
        return RenderPipeline.builder()
                .withLocation(location)
                .withBindGroupLayout(BindGroupLayouts.GLOBALS)
                .withBindGroupLayout(BindGroupLayouts.PROJECTION)
                .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
                .withBindGroupLayout(BindGroupLayouts.FOG)
                .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
                .withVertexShader("core/entity")
                .withFragmentShader("core/entity")
                .withVertexBinding(0, DefaultVertexFormat.ENTITY)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withShaderDefine("EMISSIVE")
                .withShaderDefine("NO_OVERLAY")
                .withShaderDefine("NO_CARDINAL_LIGHTING")
                .withCull(false);
    }

    /**
     * Registers CinemaMod's dedicated unlit screen pipelines with Iris (mapped to
     * IrisProgram.EMISSIVE_ENTITIES -> SpiderEyes, never shadow pass) when Iris is present.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void ensurePipelinesInitialized() {
        if (!IRIS_INIT_ATTEMPTED.compareAndSet(false, true)) {
            return;
        }
        if (!FabricLoader.getInstance().isModLoaded("iris")) {
            irisChecked = true;
            return;
        }
        try {
            Class<?> irisApiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Object api = irisApiClass.getMethod("getInstance").invoke(null);
            Class<?> irisProgramClass = Class.forName("net.irisshaders.iris.api.v0.IrisProgram");
            Object emissiveEntities = Enum.valueOf((Class<Enum>) irisProgramClass, "EMISSIVE_ENTITIES");
            Method assignPipeline = irisApiClass.getMethod("assignPipeline", RenderPipeline.class, irisProgramClass);
            assignPipeline.invoke(api, SCREEN_OPAQUE_PIPELINE, emissiveEntities);
            assignPipeline.invoke(api, SCREEN_TRANSLUCENT_PIPELINE, emissiveEntities);

            irisApiInstance = api;
            irisIsShadowPassMethod = irisApiClass.getMethod("isRenderingShadowPass");
            CinemaMod.LOGGER.info("[CinemaMod] Registered unlit screen pipelines with Iris (EMISSIVE_ENTITIES)");
        } catch (Throwable t) {
            CinemaMod.LOGGER.warning("[CinemaMod] Iris pipeline registration fallback to vanilla RenderTypes: " + t.getMessage());
            irisApiInstance = null;
            irisIsShadowPassMethod = null;
        } finally {
            irisChecked = true;
        }
    }

    public static boolean isRenderingIrisShadowPass() {
        if (!irisChecked) {
            ensurePipelinesInitialized();
        }
        if (irisApiInstance == null || irisIsShadowPassMethod == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(irisIsShadowPassMethod.invoke(irisApiInstance));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static RenderType getOpaqueScreenRenderType(Identifier textureId) {
        ensurePipelinesInitialized();
        try {
            return OPAQUE_SCREEN_TYPES.computeIfAbsent(textureId, id ->
                    RenderType.create(
                            "cinemamod_screen_opaque",
                            RenderSetup.builder(SCREEN_OPAQUE_PIPELINE)
                                    .withTexture("Sampler0", id)
                                    .createRenderSetup()
                    )
            );
        } catch (Throwable t) {
            return RenderTypes.entityCutout(textureId);
        }
    }

    private static RenderType getTranslucentScreenRenderType(Identifier textureId) {
        ensurePipelinesInitialized();
        try {
            return TRANSLUCENT_SCREEN_TYPES.computeIfAbsent(textureId, id ->
                    RenderType.create(
                            "cinemamod_screen_translucent",
                            RenderSetup.builder(SCREEN_TRANSLUCENT_PIPELINE)
                                    .withTexture("Sampler0", id)
                                    .sortOnUpload()
                                    .createRenderSetup()
                    )
            );
        } catch (Throwable t) {
            return RenderTypes.entityTranslucent(textureId);
        }
    }

    public static void invalidateTextureRenderTypes(Identifier textureId) {
        if (textureId != null) {
            OPAQUE_SCREEN_TYPES.remove(textureId);
            TRANSLUCENT_SCREEN_TYPES.remove(textureId);
        }
    }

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
        if (isRenderingIrisShadowPass() || textureId == null) {
            return;
        }
        RenderType renderType = (a >= 255)
                ? getOpaqueScreenRenderType(textureId)
                : getTranslucentScreenRenderType(textureId);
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
        if (isRenderingIrisShadowPass() || textureId == null) {
            return;
        }
        RenderType renderType = getTranslucentScreenRenderType(textureId);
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
