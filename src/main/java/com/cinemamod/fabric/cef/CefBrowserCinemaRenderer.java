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
    private static final long AMBIENT_INTERVAL_NS = 50_000_000L; // 20 Hz ambient processing

    private final boolean transparent;
    private final Identifier textureId;
    private final Identifier ambientTextureId;
    private final Object lock = new Object();
    private final Object processLock = new Object();
    private final AmbientGlowProcessor ambientProcessor = new AmbientGlowProcessor();

    // Volatile config written on render thread, read on JCEF onPaint thread
    private volatile boolean ambientSupport = true;
    private volatile boolean cfgAmbientEnabled = true;
    private volatile float cfgAmbientIntensity = 0.70f;
    private volatile float cfgAmbientSpread = 0.45f;
    private volatile boolean cfgAmbientSidebars = true;
    private volatile boolean disposed;

    // Background-worker-only buffers (JCEF onPaint thread)
    private byte[] workBgra;
    private byte[] workRawCopy;
    private int[] workAbgr;
    private final int[] workAmbientAbgr = new int[AmbientGlowProcessor.AMBIENT_W * AmbientGlowProcessor.AMBIENT_H];
    private long lastAmbientNs;
    private boolean workerInit;
    private boolean lastWorkerAmbSupport;
    private boolean lastWorkerAmbEnabled;
    private float lastWorkerAmbIntensity;
    private float lastWorkerAmbSpread;
    private boolean lastWorkerAmbSidebars;
    private int lastWorkerW;
    private int lastWorkerH;

    // Lock-protected staging buffers (shared between onPaint and render thread)
    private int[] stagedAbgr;
    private byte[] stagedRawBgra;
    private int stagedWidth;
    private int stagedHeight;
    private boolean stagedHasNonBlack;
    private boolean frameDirty;
    private final int[] stagedAmbientAbgr = new int[AmbientGlowProcessor.AMBIENT_W * AmbientGlowProcessor.AMBIENT_H];
    private boolean ambientDirty;
    private boolean stagedAmbientActive;
    private boolean stagedAmbSupport;
    private boolean stagedAmbEnabled;
    private float stagedAmbIntensity;
    private float stagedAmbSpread;
    private boolean stagedAmbSidebars;

    // Render-thread-only upload & GL texture state
    private int[] uploadAbgr;
    private final int[] uploadAmbientAbgr = new int[AmbientGlowProcessor.AMBIENT_W * AmbientGlowProcessor.AMBIENT_H];
    private byte[] pausedReprocessBgra;

    private DynamicTexture dynamicTexture;
    private NativeImage nativeImage;
    private int uploadedWidth;
    private int uploadedHeight;
    private boolean textureRegistered;

    private DynamicTexture ambientDynamicTexture;
    private NativeImage ambientNativeImage;
    private boolean ambientTextureRegistered;
    private boolean ambientTextureActive;

    private boolean lastAmbientSupport;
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
        if (disposed || buffer == null || width <= 0 || height <= 0) {
            return;
        }
        int pixelCount = width * height;
        int requiredBytes = pixelCount * 4;
        if (buffer.remaining() < requiredBytes) {
            return;
        }

        if (workRawCopy == null || workRawCopy.length != requiredBytes) {
            workRawCopy = new byte[requiredBytes];
        }
        if (workBgra == null || workBgra.length != requiredBytes) {
            workBgra = new byte[requiredBytes];
        }
        if (workAbgr == null || workAbgr.length != pixelCount) {
            workAbgr = new int[pixelCount];
        }

        ByteBuffer dup = buffer.slice();
        dup.get(workRawCopy, 0, requiredBytes);
        System.arraycopy(workRawCopy, 0, workBgra, 0, requiredBytes);

        boolean ambSupport = this.ambientSupport;
        boolean ambEnabled = this.cfgAmbientEnabled;
        float ambIntensity = this.cfgAmbientIntensity;
        float ambSpread = this.cfgAmbientSpread;
        boolean ambSidebars = this.cfgAmbientSidebars;

        boolean generateGlow = ambSupport && ambEnabled && ambIntensity > 0.01f;
        boolean fillSidebars = ambSupport && ambEnabled && ambSidebars;
        boolean configOrSizeChanged = !workerInit
                || ambSupport != lastWorkerAmbSupport
                || ambEnabled != lastWorkerAmbEnabled
                || Math.abs(ambIntensity - lastWorkerAmbIntensity) > 0.001f
                || Math.abs(ambSpread - lastWorkerAmbSpread) > 0.001f
                || ambSidebars != lastWorkerAmbSidebars
                || width != lastWorkerW
                || height != lastWorkerH;

        boolean didAmbientUpdate = false;
        if (generateGlow || fillSidebars) {
            long now = System.nanoTime();
            if (configOrSizeChanged || (now - lastAmbientNs >= AMBIENT_INTERVAL_NS)) {
                float spreadY = ambSpread;
                float spreadX = spreadY * ((float) height / Math.max(1, width));
                synchronized (processLock) {
                    ambientProcessor.processFrame(
                            workBgra,
                            width,
                            height,
                            ambIntensity,
                            spreadX,
                            spreadY,
                            fillSidebars,
                            generateGlow,
                            generateGlow ? workAmbientAbgr : null,
                            fillSidebars
                    );
                }
                lastAmbientNs = now;
                didAmbientUpdate = true;
                workerInit = true;
                lastWorkerAmbSupport = ambSupport;
                lastWorkerAmbEnabled = ambEnabled;
                lastWorkerAmbIntensity = ambIntensity;
                lastWorkerAmbSpread = ambSpread;
                lastWorkerAmbSidebars = ambSidebars;
                lastWorkerW = width;
                lastWorkerH = height;
            } else if (fillSidebars) {
                synchronized (processLock) {
                    ambientProcessor.applyCachedSidebarFill(workBgra, width, height, ambIntensity);
                }
            }
        } else if (configOrSizeChanged) {
            didAmbientUpdate = true;
            workerInit = true;
            lastWorkerAmbSupport = ambSupport;
            lastWorkerAmbEnabled = ambEnabled;
            lastWorkerAmbIntensity = ambIntensity;
            lastWorkerAmbSpread = ambSpread;
            lastWorkerAmbSidebars = ambSidebars;
            lastWorkerW = width;
            lastWorkerH = height;
        }

        boolean hasNonBlack = packBgraToAbgr(workBgra, workAbgr, pixelCount, transparent);

        synchronized (lock) {
            if (disposed) {
                return;
            }
            if (stagedAbgr == null || stagedAbgr.length != pixelCount) {
                stagedAbgr = new int[pixelCount];
            }
            System.arraycopy(workAbgr, 0, stagedAbgr, 0, pixelCount);
            if (stagedRawBgra == null || stagedRawBgra.length != requiredBytes) {
                stagedRawBgra = new byte[requiredBytes];
            }
            System.arraycopy(workRawCopy, 0, stagedRawBgra, 0, requiredBytes);

            stagedWidth = width;
            stagedHeight = height;
            stagedHasNonBlack = hasNonBlack;
            stagedAmbSupport = ambSupport;
            stagedAmbEnabled = ambEnabled;
            stagedAmbIntensity = ambIntensity;
            stagedAmbSpread = ambSpread;
            stagedAmbSidebars = ambSidebars;
            frameDirty = true;

            if (didAmbientUpdate) {
                if (generateGlow) {
                    System.arraycopy(workAmbientAbgr, 0, stagedAmbientAbgr, 0, stagedAmbientAbgr.length);
                }
                stagedAmbientActive = generateGlow;
                ambientDirty = true;
            }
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
        boolean ambSupport = this.ambientSupport;

        this.cfgAmbientEnabled = ambientEnabled;
        this.cfgAmbientIntensity = ambientIntensity;
        this.cfgAmbientSpread = ambientSpread;
        this.cfgAmbientSidebars = ambientSidebars;

        boolean settingsChanged = hasUploadedAnyFrame && (
                ambSupport != lastAmbientSupport
                        || ambientEnabled != lastAmbientEnabled
                        || Math.abs(ambientIntensity - lastAmbientIntensity) > 0.001f
                        || Math.abs(ambientSpread - lastAmbientSpread) > 0.001f
                        || ambientSidebars != lastAmbientSidebars
        );

        boolean hasFrame = false;
        boolean needsPausedReprocess = false;
        boolean ambientChanged = false;
        boolean ambientShouldBeActive = false;
        boolean hasNonBlack = false;
        int w = 0;
        int h = 0;

        boolean appliedAmbSupport = ambSupport;
        boolean appliedAmbEnabled = ambientEnabled;
        float appliedAmbIntensity = ambientIntensity;
        float appliedAmbSpread = ambientSpread;
        boolean appliedAmbSidebars = ambientSidebars;

        synchronized (lock) {
            if (disposed) {
                return null;
            }
            if (frameDirty && stagedAbgr != null && stagedWidth > 0 && stagedHeight > 0) {
                w = stagedWidth;
                h = stagedHeight;
                int pixelCount = w * h;
                if (stagedAbgr.length >= pixelCount) {
                    if (uploadAbgr == null || uploadAbgr.length != pixelCount) {
                        uploadAbgr = new int[pixelCount];
                    }
                    System.arraycopy(stagedAbgr, 0, uploadAbgr, 0, pixelCount);
                    hasNonBlack = stagedHasNonBlack;
                    appliedAmbSupport = stagedAmbSupport;
                    appliedAmbEnabled = stagedAmbEnabled;
                    appliedAmbIntensity = stagedAmbIntensity;
                    appliedAmbSpread = stagedAmbSpread;
                    appliedAmbSidebars = stagedAmbSidebars;
                    frameDirty = false;
                    hasFrame = true;

                    if (ambientDirty) {
                        if (stagedAmbientActive) {
                            System.arraycopy(stagedAmbientAbgr, 0, uploadAmbientAbgr, 0, uploadAmbientAbgr.length);
                        }
                        ambientShouldBeActive = stagedAmbientActive;
                        ambientChanged = true;
                        ambientDirty = false;
                    }
                }
            } else if (settingsChanged && stagedRawBgra != null && stagedWidth > 0 && stagedHeight > 0) {
                w = stagedWidth;
                h = stagedHeight;
                int required = w * h * 4;
                if (stagedRawBgra.length >= required) {
                    if (pausedReprocessBgra == null || pausedReprocessBgra.length != required) {
                        pausedReprocessBgra = new byte[required];
                    }
                    System.arraycopy(stagedRawBgra, 0, pausedReprocessBgra, 0, required);
                    needsPausedReprocess = true;
                }
            }
        }

        if (needsPausedReprocess) {
            int pixelCount = w * h;
            if (uploadAbgr == null || uploadAbgr.length != pixelCount) {
                uploadAbgr = new int[pixelCount];
            }
            boolean generateGlow = ambSupport && ambientEnabled && ambientIntensity > 0.01f;
            boolean fillSidebars = ambSupport && ambientEnabled && ambientSidebars;
            if (generateGlow || fillSidebars) {
                float spreadY = ambientSpread;
                float spreadX = spreadY * ((float) h / Math.max(1, w));
                synchronized (processLock) {
                    ambientProcessor.processFrame(
                            pausedReprocessBgra,
                            w,
                            h,
                            ambientIntensity,
                            spreadX,
                            spreadY,
                            fillSidebars,
                            generateGlow,
                            generateGlow ? uploadAmbientAbgr : null,
                            fillSidebars
                    );
                }
            }
            hasNonBlack = packBgraToAbgr(pausedReprocessBgra, uploadAbgr, pixelCount, transparent);
            ambientShouldBeActive = generateGlow;
            ambientChanged = true;
            hasFrame = true;
            appliedAmbSupport = ambSupport;
            appliedAmbEnabled = ambientEnabled;
            appliedAmbIntensity = ambientIntensity;
            appliedAmbSpread = ambientSpread;
            appliedAmbSidebars = ambientSidebars;
        }

        if (hasFrame) {
            lastAmbientSupport = appliedAmbSupport;
            lastAmbientEnabled = appliedAmbEnabled;
            lastAmbientIntensity = appliedAmbIntensity;
            lastAmbientSpread = appliedAmbSpread;
            lastAmbientSidebars = appliedAmbSidebars;
            hasUploadedAnyFrame = true;
        }

        if (!ambSupport || !ambientEnabled || ambientIntensity <= 0.01f) {
            ambientTextureActive = false;
        } else if (ambientChanged) {
            uploadAmbientTexture(ambientShouldBeActive);
        }

        if (hasFrame) {
            uploadMainTexture(uploadAbgr, w, h, hasNonBlack);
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

    private static boolean packBgraToAbgr(byte[] bgra, int[] outAbgr, int pixelCount, boolean transparent) {
        int idx = 0;
        boolean hasNonBlack = false;
        for (int i = 0; i < pixelCount; i++) {
            int b = bgra[idx] & 0xFF;
            int g = bgra[idx + 1] & 0xFF;
            int r = bgra[idx + 2] & 0xFF;
            int a = transparent ? (bgra[idx + 3] & 0xFF) : 0xFF;
            if (!hasNonBlack && (r > 8 || g > 8 || b > 8)) {
                hasNonBlack = true;
            }
            // NativeImage.setPixelABGR expects 0xAABBGGRR
            outAbgr[i] = (a << 24) | (b << 16) | (g << 8) | r;
            idx += 4;
        }
        return hasNonBlack;
    }

    private void uploadAmbientTexture(boolean active) {
        Minecraft client = Minecraft.getInstance();
        if (client == null) {
            return;
        }
        if (!active) {
            ambientTextureActive = false;
            return;
        }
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
                ambientNativeImage.setPixelABGR(gx, gy, uploadAmbientAbgr[gi++]);
            }
        }
        ambientDynamicTexture.upload();
        ambientTextureActive = true;
    }

    private void uploadMainTexture(int[] abgrPixels, int w, int h, boolean hasNonBlack) {
        Minecraft client = Minecraft.getInstance();
        if (client == null) {
            return;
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
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                nativeImage.setPixelABGR(x, y, abgrPixels[idx++]);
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
            frameDirty = false;
            ambientDirty = false;
            stagedAbgr = null;
            stagedRawBgra = null;
        }
        Minecraft client = Minecraft.getInstance();
        if (client != null) {
            client.execute(() -> {
                releaseTextureOnClientThread(client);
                uploadAbgr = null;
                pausedReprocessBgra = null;
            });
        }
    }

}
