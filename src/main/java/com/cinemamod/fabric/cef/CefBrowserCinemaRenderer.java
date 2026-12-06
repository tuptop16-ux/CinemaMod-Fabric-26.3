package com.cinemamod.fabric.cef;

import com.cinemamod.fabric.CinemaMod;
import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.VideoSettings;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicInteger;

public class CefBrowserCinemaRenderer {

    private static final AtomicInteger TEXTURE_COUNTER = new AtomicInteger(1);

    private final boolean transparent;
    private final Identifier textureId;
    private final Identifier ambientTextureId;
    private final Object lock = new Object();
    private final AmbientGlowProcessor ambientProcessor = new AmbientGlowProcessor();
    private final int[] ambientAbgr = new int[AmbientGlowProcessor.AMBIENT_W * AmbientGlowProcessor.AMBIENT_H];

    private byte[] stagingBytes;
    private byte[] uploadBuffer;
    private int frameWidth;
    private int frameHeight;
    private boolean dirty;
    private boolean disposed;
    private volatile boolean ambientSupport = true;

    private DynamicTexture dynamicTexture;
    private NativeImage nativeImage;
    private int uploadedWidth;
    private int uploadedHeight;
    private boolean textureRegistered;

    private DynamicTexture ambientDynamicTexture;
    private NativeImage ambientNativeImage;
    private boolean ambientTextureRegistered;
    private boolean ambientTextureActive;

    private boolean lastAmbientEnabled;
    private float lastAmbientIntensity;
    private float lastAmbientSpread;
    private boolean lastAmbientSidebars;
    private boolean hasUploadedAnyFrame;

    private boolean loggedFirstPaint;
    private boolean loggedNonBlackFrame;

    protected CefBrowserCinemaRenderer(boolean transparent) {
        this.transparent = transparent;
        int seq = TEXTURE_COUNTER.getAndIncrement();
        this.textureId = Identifier.fromNamespaceAndPath(CinemaMod.MODID, "cef_browser/" + seq);
        this.ambientTextureId = Identifier.fromNamespaceAndPath(CinemaMod.MODID, "cef_ambient/" + seq);
    }

    public void setAmbientSupport(boolean ambientSupport) {
        this.ambientSupport = ambientSupport;
    }

    protected void onPaint(ByteBuffer buffer, int width, int height) {
        if (buffer == null || width <= 0 || height <= 0) {
            return;
        }
        int requiredBytes = width * height * 4;
        if (buffer.remaining() < requiredBytes) {
            return;
        }

        synchronized (lock) {
            if (disposed) {
                return;
            }
            if (stagingBytes == null || stagingBytes.length != requiredBytes) {
                stagingBytes = new byte[requiredBytes];
            }
            ByteBuffer dup = buffer.slice();
            dup.get(stagingBytes, 0, requiredBytes);
            this.frameWidth = width;
            this.frameHeight = height;
            this.dirty = true;
        }
    }

    /**
     * Must be called on the Minecraft render/client thread.
     * Returns null before the first CEF frame arrives.
     */
    @Nullable
    public Identifier getTextureIdentifier() {
        if (RenderSystem.tryGetDevice() == null) {
            return null;
        }

        CinemaModClient modClient = CinemaModClient.getInstance();
        VideoSettings settings = modClient != null ? modClient.getVideoSettings() : null;
        boolean ambientEnabled = settings == null || settings.isAmbientEnabled();
        float ambientIntensity = settings != null ? settings.getAmbientIntensity() : 0.70f;
        float ambientSpread = settings != null ? settings.getAmbientSpread() : 0.45f;
        boolean ambientSidebars = settings == null || settings.isAmbientSidebars();

        boolean settingsChanged = hasUploadedAnyFrame && ambientSupport && (
                ambientEnabled != lastAmbientEnabled
                        || Math.abs(ambientIntensity - lastAmbientIntensity) > 0.001f
                        || Math.abs(ambientSpread - lastAmbientSpread) > 0.001f
                        || ambientSidebars != lastAmbientSidebars
        );

        boolean hasFrame = false;
        int w = 0;
        int h = 0;

        synchronized (lock) {
            if (disposed) {
                return null;
            }
            if ((dirty || settingsChanged) && stagingBytes != null && frameWidth > 0 && frameHeight > 0) {
                w = frameWidth;
                h = frameHeight;
                int required = w * h * 4;
                if (stagingBytes.length >= required) {
                    if (uploadBuffer == null || uploadBuffer.length != required) {
                        uploadBuffer = new byte[required];
                    }
                    System.arraycopy(stagingBytes, 0, uploadBuffer, 0, required);
                    dirty = false;
                    hasFrame = true;
                }
            }
        }

        if (hasFrame) {
            uploadFrame(uploadBuffer, w, h, ambientEnabled, ambientIntensity, ambientSpread, ambientSidebars);
        }

        return textureRegistered ? textureId : null;
    }

    @Nullable
    public Identifier getAmbientTextureIdentifier() {
        if (!ambientSupport || !ambientTextureRegistered || !ambientTextureActive) {
            return null;
        }
        return ambientTextureId;
    }

    private void uploadFrame(
            byte[] bgra,
            int w,
            int h,
            boolean ambientEnabled,
            float ambientIntensity,
            float ambientSpread,
            boolean ambientSidebars
    ) {
        Minecraft client = Minecraft.getInstance();
        if (client == null) {
            return;
        }

        lastAmbientEnabled = ambientEnabled;
        lastAmbientIntensity = ambientIntensity;
        lastAmbientSpread = ambientSpread;
        lastAmbientSidebars = ambientSidebars;
        hasUploadedAnyFrame = true;

        boolean generateGlow = ambientSupport && ambientEnabled && ambientIntensity > 0.01f;
        boolean fillSidebars = ambientSupport && ambientEnabled && ambientSidebars;
        if (generateGlow || fillSidebars) {
            float spreadY = ambientSpread;
            float spreadX = spreadY * ((float) h / Math.max(1, w));
            ambientProcessor.processFrame(
                    bgra,
                    w,
                    h,
                    ambientIntensity,
                    spreadX,
                    spreadY,
                    fillSidebars,
                    generateGlow,
                    generateGlow ? ambientAbgr : null,
                    fillSidebars
            );
        }

        if (generateGlow) {
            if (ambientDynamicTexture == null || ambientNativeImage == null) {
                ambientNativeImage = new NativeImage(AmbientGlowProcessor.AMBIENT_W, AmbientGlowProcessor.AMBIENT_H, false);
                ambientDynamicTexture = new DynamicTexture(() -> "cinemamod_cef_ambient_" + ambientTextureId.getPath(), ambientNativeImage) {
                    {
                        this.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
                    }
                };
                client.getTextureManager().register(ambientTextureId, ambientDynamicTexture);
                ambientTextureRegistered = true;
            }
            int gi = 0;
            for (int gy = 0; gy < AmbientGlowProcessor.AMBIENT_H; gy++) {
                for (int gx = 0; gx < AmbientGlowProcessor.AMBIENT_W; gx++) {
                    ambientNativeImage.setPixelABGR(gx, gy, ambientAbgr[gi++]);
                }
            }
            ambientDynamicTexture.upload();
            ambientTextureActive = true;
        } else {
            ambientTextureActive = false;
        }

        if (dynamicTexture == null || uploadedWidth != w || uploadedHeight != h) {
            releaseMainTextureOnClientThread(client);
            nativeImage = new NativeImage(w, h, false);
            dynamicTexture = new DynamicTexture(() -> "cinemamod_cef_" + textureId.getPath(), nativeImage) {
                {
                    this.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
                }
            };
            client.getTextureManager().register(textureId, dynamicTexture);
            uploadedWidth = w;
            uploadedHeight = h;
            textureRegistered = true;
        }

        int idx = 0;
        boolean hasNonBlack = false;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int b = bgra[idx] & 0xFF;
                int g = bgra[idx + 1] & 0xFF;
                int r = bgra[idx + 2] & 0xFF;
                int a = transparent ? (bgra[idx + 3] & 0xFF) : 0xFF;
                if (!hasNonBlack && (r > 8 || g > 8 || b > 8)) {
                    hasNonBlack = true;
                }
                // NativeImage.setPixelABGR expects 0xAABBGGRR
                int abgr = (a << 24) | (b << 16) | (g << 8) | r;
                nativeImage.setPixelABGR(x, y, abgr);
                idx += 4;
            }
        }

        dynamicTexture.upload();

        if (!loggedFirstPaint) {
            loggedFirstPaint = true;
            CinemaMod.LOGGER.info("[CinemaMod] First CEF onPaint uploaded (" + w + "x" + h + ") -> " + textureId);
        }
        if (hasNonBlack && !loggedNonBlackFrame) {
            loggedNonBlackFrame = true;
            CinemaMod.LOGGER.info("[CinemaMod] First non-black video frame uploaded (" + w + "x" + h + ") -> " + textureId);
        }
    }

    private void releaseMainTextureOnClientThread(Minecraft client) {
        if (textureRegistered) {
            client.getTextureManager().release(textureId);
            textureRegistered = false;
        } else if (dynamicTexture != null) {
            dynamicTexture.close();
        }
        dynamicTexture = null;
        nativeImage = null;
    }

    private void releaseTextureOnClientThread(Minecraft client) {
        releaseMainTextureOnClientThread(client);
        if (ambientTextureRegistered) {
            client.getTextureManager().release(ambientTextureId);
            ambientTextureRegistered = false;
        } else if (ambientDynamicTexture != null) {
            ambientDynamicTexture.close();
        }
        ambientDynamicTexture = null;
        ambientNativeImage = null;
        ambientTextureActive = false;
    }

    protected void cleanup() {
        synchronized (lock) {
            disposed = true;
            dirty = false;
            stagingBytes = null;
        }
        Minecraft client = Minecraft.getInstance();
        if (client != null) {
            client.execute(() -> {
                releaseTextureOnClientThread(client);
                uploadBuffer = null;
            });
        }
    }

}
