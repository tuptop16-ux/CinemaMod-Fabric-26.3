package com.cinemamod.fabric.cef;

import com.cinemamod.fabric.CinemaMod;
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
    private final Object lock = new Object();

    private byte[] stagingBytes;
    private byte[] uploadBuffer;
    private int frameWidth;
    private int frameHeight;
    private boolean dirty;
    private boolean disposed;

    private DynamicTexture dynamicTexture;
    private NativeImage nativeImage;
    private int uploadedWidth;
    private int uploadedHeight;
    private boolean textureRegistered;
    private boolean loggedFirstPaint;
    private boolean loggedNonBlackFrame;

    protected CefBrowserCinemaRenderer(boolean transparent) {
        this.transparent = transparent;
        int seq = TEXTURE_COUNTER.getAndIncrement();
        this.textureId = Identifier.fromNamespaceAndPath(CinemaMod.MODID, "cef_browser/" + seq);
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
        boolean hasFrame = false;
        int w = 0;
        int h = 0;

        synchronized (lock) {
            if (disposed) {
                return null;
            }
            if (dirty && stagingBytes != null && frameWidth > 0 && frameHeight > 0) {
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
            uploadFrame(uploadBuffer, w, h);
        }

        return textureRegistered ? textureId : null;
    }

    private void uploadFrame(byte[] bgra, int w, int h) {
        Minecraft client = Minecraft.getInstance();
        if (client == null) {
            return;
        }

        if (dynamicTexture == null || uploadedWidth != w || uploadedHeight != h) {
            releaseTextureOnClientThread(client);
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

    private void releaseTextureOnClientThread(Minecraft client) {
        if (textureRegistered) {
            client.getTextureManager().release(textureId);
            textureRegistered = false;
        } else if (dynamicTexture != null) {
            dynamicTexture.close();
        }
        dynamicTexture = null;
        nativeImage = null;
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
