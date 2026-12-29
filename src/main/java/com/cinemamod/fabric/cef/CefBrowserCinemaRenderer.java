package com.cinemamod.fabric.cef;

import com.cinemamod.fabric.CinemaMod;
import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.VideoSettings;
import com.cinemamod.fabric.block.render.RenderUtil;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.awt.Rectangle;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * High-throughput lock-free OSR renderer for world cinema screens.
 *
 * Eliminates the legacy 5-stage 37MB array copy pipeline and 2.33M-call NativeImage.setPixelABGR loop:
 * - Zero-copy direct IntBuffer sampling for AmbientGlowProcessor at 12.5Hz (0B frame copies).
 * - Single-pass 4-way unrolled BGRA->ABGR swizzle directly into pooled DirectByteBuffers.
 * - Lock-free AtomicReference triple-buffer slot swap for full frames + pooled partial dirtyRect sub-rects.
 * - Direct VRAM upload on render thread via MC 26.3 CommandEncoder.writeToTexture(gpuTex, buf, 0, 0, x, y, w, h).
 */
public class CefBrowserCinemaRenderer {

    private static final AtomicInteger TEXTURE_COUNTER = new AtomicInteger(1);
    private static final long AMBIENT_INTERVAL_NS = 80_000_000L; // 12.5 Hz ambient sampling
    private static final int SMALL_BUF_THRESHOLD = 512 * 1024;
    private static final int MAX_SMALL_POOL = 24;
    private static final int MAX_FULL_POOL = 3;
    private static final int MAX_DIRTY_RECTS = 24;
    private static final int MAX_PENDING_BATCHES = 12;
    private static final double FULL_FRAME_AREA_RATIO = 0.55;
    private static final double PENDING_BYTES_COALESCE_RATIO = 0.60;

    private final boolean transparent;
    private final Identifier textureId;
    private final Identifier ambientTextureId;
    private final AmbientGlowProcessor ambientProcessor = new AmbientGlowProcessor();

    // Volatile config written on render thread, read on JCEF onPaint thread
    private volatile boolean ambientSupport = true;
    private volatile boolean cfgAmbientEnabled = true;
    private volatile float cfgAmbientIntensity = 0.70f;
    private volatile float cfgAmbientSpread = 0.45f;
    private volatile boolean cfgAmbientSidebars = true;
    private volatile boolean disposed;

    // Lock-free inter-thread exchange (writing -> ready -> uploading)
    private final AtomicReference<FramePatch> readyFullFrame = new AtomicReference<>();
    private final ConcurrentLinkedQueue<FramePatch> partialQueue = new ConcurrentLinkedQueue<>();
    private final AtomicInteger partialBatchCount = new AtomicInteger(0);
    private final AtomicLong partialPendingBytes = new AtomicLong(0L);
    private final AtomicLong frameSeqGen = new AtomicLong(0L);
    private final AtomicReference<AmbientSnapshot> readyAmbient = new AtomicReference<>();

    // Pooled DirectByteBuffers to avoid per-frame off-heap allocation or GC pressure
    private final ConcurrentLinkedQueue<ByteBuffer> fullPool = new ConcurrentLinkedQueue<>();
    private final AtomicInteger fullPoolSize = new AtomicInteger(0);
    private final ConcurrentLinkedQueue<ByteBuffer> smallPool = new ConcurrentLinkedQueue<>();
    private final AtomicInteger smallPoolSize = new AtomicInteger(0);

    // Paint-thread-only scratch state (zero per-frame heap allocation)
    private final int[] rectX = new int[MAX_DIRTY_RECTS];
    private final int[] rectY = new int[MAX_DIRTY_RECTS];
    private final int[] rectW = new int[MAX_DIRTY_RECTS];
    private final int[] rectH = new int[MAX_DIRTY_RECTS];
    private final FramePatch[] partialBatchScratch = new FramePatch[MAX_DIRTY_RECTS];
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
    private boolean lastWorkerHadBars;
    private int lastPaintWidth;
    private int lastPaintHeight;

    // Render-thread-only upload & GL texture state
    private final int[] uploadAmbientAbgr = new int[AmbientGlowProcessor.AMBIENT_W * AmbientGlowProcessor.AMBIENT_H];
    private final ByteBuffer ambientDirectBuf = ByteBuffer
            .allocateDirect(AmbientGlowProcessor.AMBIENT_W * AmbientGlowProcessor.AMBIENT_H * 4)
            .order(ByteOrder.LITTLE_ENDIAN);
    private final List<FramePatch> renderDrainScratch = new ArrayList<>(16);

    private DynamicTexture dynamicTexture;
    private NativeImage nativeImage;
    private volatile int uploadedWidth;
    private volatile int uploadedHeight;
    private volatile boolean textureReadyForPartial;
    private boolean textureRegistered;
    private long lastUploadedSeq;

    private DynamicTexture ambientDynamicTexture;
    private NativeImage ambientNativeImage;
    private boolean ambientTextureRegistered;
    private boolean ambientTextureActive;

    private boolean lastAmbientSupport;
    private boolean lastAmbientEnabled;
    private float lastAmbientIntensity;
    private float lastAmbientSpread;
    private boolean lastAmbientSidebars;
    private volatile boolean hasUploadedAnyFrame;

    private volatile boolean loggedFirstPaint;
    private volatile boolean loggedNonBlackFrame;

    // Performance telemetry & watchdog milestones
    private final AtomicLong lastPaintTimeMs = new AtomicLong(0L);
    private final AtomicLong totalPaints = new AtomicLong();
    private final AtomicLong totalUploads = new AtomicLong();
    private final AtomicLong fullUploads = new AtomicLong();
    private final AtomicLong partialUploads = new AtomicLong();
    private volatile double avgOnPaintMs;
    private volatile double maxOnPaintMs;
    private volatile double avgUploadMs;
    private volatile double maxUploadMs;
    private volatile float lastDirtyRatio;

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
        onPaint(null, buffer, width, height);
    }

    protected void onPaint(@Nullable Rectangle[] dirtyRects, ByteBuffer buffer, int width, int height) {
        if (disposed || buffer == null || width <= 0 || height <= 0) {
            return;
        }
        int pixelCount = width * height;
        int requiredBytes = pixelCount * 4;
        if (buffer.remaining() < requiredBytes) {
            return;
        }

        long t0 = System.nanoTime();
        lastPaintTimeMs.set(System.currentTimeMillis());
        totalPaints.incrementAndGet();

        ByteBuffer src = buffer.slice().order(ByteOrder.LITTLE_ENDIAN);
        IntBuffer srcInts = src.asIntBuffer();

        boolean ambSupport = this.ambientSupport;
        boolean ambEnabled = this.cfgAmbientEnabled;
        float ambIntensity = this.cfgAmbientIntensity;
        float ambSpread = this.cfgAmbientSpread;
        boolean ambSidebars = this.cfgAmbientSidebars;

        boolean generateGlow = ambSupport && ambEnabled && ambIntensity > 0.01f;
        boolean fillSidebars = ambSupport && ambEnabled && ambSidebars;

        boolean sizeChanged = (width != lastPaintWidth || height != lastPaintHeight);
        if (sizeChanged) {
            textureReadyForPartial = false;
        }

        boolean configOrSizeChanged = !workerInit
                || ambSupport != lastWorkerAmbSupport
                || ambEnabled != lastWorkerAmbEnabled
                || Math.abs(ambIntensity - lastWorkerAmbIntensity) > 0.001f
                || Math.abs(ambSpread - lastWorkerAmbSpread) > 0.001f
                || ambSidebars != lastWorkerAmbSidebars
                || width != lastWorkerW
                || height != lastWorkerH;

        long nowNs = System.nanoTime();
        boolean runAmbientThisFrame = (generateGlow || fillSidebars)
                && (configOrSizeChanged || (nowNs - lastAmbientNs >= AMBIENT_INTERVAL_NS));

        boolean forceFull = sizeChanged
                || !textureReadyForPartial
                || dirtyRects == null
                || dirtyRects.length == 0
                || dirtyRects.length > MAX_DIRTY_RECTS
                || readyFullFrame.get() != null
                || partialBatchCount.get() >= MAX_PENDING_BATCHES
                || partialPendingBytes.get() > (long) (requiredBytes * PENDING_BYTES_COALESCE_RATIO);

        int validCount = 0;
        long dirtyArea = 0L;
        if (!forceFull) {
            for (Rectangle r : dirtyRects) {
                if (r == null || r.width <= 0 || r.height <= 0) continue;
                int x0 = Math.max(0, r.x);
                int y0 = Math.max(0, r.y);
                int x1 = Math.min(width, r.x + r.width);
                int y1 = Math.min(height, r.y + r.height);
                int rw = x1 - x0;
                int rh = y1 - y0;
                if (rw > 0 && rh > 0) {
                    rectX[validCount] = x0;
                    rectY[validCount] = y0;
                    rectW[validCount] = rw;
                    rectH[validCount] = rh;
                    validCount++;
                    dirtyArea += (long) rw * (long) rh;
                }
            }
            if (validCount == 0 && !runAmbientThisFrame) {
                recordPaintTime(t0);
                return;
            }
            if (validCount == 0 || dirtyArea > (long) (pixelCount * FULL_FRAME_AREA_RATIO)) {
                forceFull = true;
            }
        }

        boolean trackNonBlack = !loggedNonBlackFrame;

        if (forceFull) {
            ByteBuffer dst = acquireBuffer(requiredBytes, requiredBytes);
            dst.clear().limit(requiredBytes);
            IntBuffer dstInts = dst.asIntBuffer();

            boolean hasNonBlack = swizzleFull(srcInts, dstInts, pixelCount, transparent, trackNonBlack);

            boolean didAmbientUpdate = false;
            if (runAmbientThisFrame) {
                float spreadY = ambSpread;
                float spreadX = spreadY * ((float) height / Math.max(1, width));
                ambientProcessor.processFrameDirect(
                        srcInts, width, height,
                        ambIntensity, spreadX, spreadY,
                        fillSidebars, generateGlow,
                        generateGlow ? workAmbientAbgr : null,
                        fillSidebars ? dstInts : null,
                        0, 0, width, height
                );
                boolean hasBarsNow = fillSidebars && ambientProcessor.hasSignificantBars();
                lastWorkerHadBars = hasBarsNow;
                lastAmbientNs = nowNs;
                didAmbientUpdate = true;
                recordWorkerState(ambSupport, ambEnabled, ambIntensity, ambSpread, ambSidebars, width, height);
            } else if (fillSidebars && lastWorkerHadBars) {
                ambientProcessor.applyCachedSidebarFillDirect(dstInts, width, height, 0, 0, width, height, ambIntensity);
            } else if (configOrSizeChanged) {
                lastWorkerHadBars = false;
                didAmbientUpdate = true;
                recordWorkerState(ambSupport, ambEnabled, ambIntensity, ambSpread, ambSidebars, width, height);
            }

            if (didAmbientUpdate) {
                publishAmbientSnapshot(generateGlow, ambSupport, ambEnabled, ambIntensity, ambSpread, ambSidebars);
            }

            long seq = frameSeqGen.incrementAndGet();
            FramePatch fullPatch = new FramePatch(
                    seq, width, height, 0, 0, width, height, true, hasNonBlack, dst,
                    ambSupport, ambEnabled, ambIntensity, ambSpread, ambSidebars
            );
            FramePatch staleFull = readyFullFrame.getAndSet(fullPatch);
            if (staleFull != null) {
                recycleBuffer(staleFull.buf);
            }
            if (disposed) {
                FramePatch leaked = readyFullFrame.getAndSet(null);
                if (leaked != null) {
                    recycleBuffer(leaked.buf);
                }
                discardStalePartials(Long.MAX_VALUE);
                return;
            }
            discardStalePartials(seq);
            lastPaintWidth = width;
            lastPaintHeight = height;
            lastDirtyRatio = 1.0f;
        } else {
            boolean didAmbientUpdate = false;
            if (runAmbientThisFrame) {
                float spreadY = ambSpread;
                float spreadX = spreadY * ((float) height / Math.max(1, width));
                ambientProcessor.processFrameDirect(
                        srcInts, width, height,
                        ambIntensity, spreadX, spreadY,
                        fillSidebars, generateGlow,
                        generateGlow ? workAmbientAbgr : null,
                        null, 0, 0, 0, 0
                );
                boolean hasBarsNow = fillSidebars && ambientProcessor.hasSignificantBars();
                lastWorkerHadBars = hasBarsNow;
                lastAmbientNs = nowNs;
                didAmbientUpdate = true;
                recordWorkerState(ambSupport, ambEnabled, ambIntensity, ambSpread, ambSidebars, width, height);
            } else if (configOrSizeChanged) {
                lastWorkerHadBars = false;
                didAmbientUpdate = true;
                recordWorkerState(ambSupport, ambEnabled, ambIntensity, ambSpread, ambSidebars, width, height);
            }

            if (didAmbientUpdate) {
                publishAmbientSnapshot(generateGlow, ambSupport, ambEnabled, ambIntensity, ambSpread, ambSidebars);
            }

            long batchBytes = 0L;
            for (int i = 0; i < validCount; i++) {
                int rx = rectX[i];
                int ry = rectY[i];
                int rw = rectW[i];
                int rh = rectH[i];
                int patchBytes = rw * rh * 4;
                ByteBuffer dst = acquireBuffer(patchBytes, requiredBytes);
                dst.clear().limit(patchBytes);
                IntBuffer dstInts = dst.asIntBuffer();

                boolean hasNonBlack = swizzleSubRect(srcInts, width, dstInts, rx, ry, rw, rh, transparent, trackNonBlack);
                if (fillSidebars && lastWorkerHadBars) {
                    ambientProcessor.applyCachedSidebarFillDirect(dstInts, width, height, rx, ry, rw, rh, ambIntensity);
                }

                long seq = frameSeqGen.incrementAndGet();
                partialBatchScratch[i] = new FramePatch(
                        seq, width, height, rx, ry, rw, rh, false, hasNonBlack, dst,
                        ambSupport, ambEnabled, ambIntensity, ambSpread, ambSidebars
                );
                batchBytes += patchBytes;
            }

            if (disposed) {
                for (int i = 0; i < validCount; i++) {
                    recycleBuffer(partialBatchScratch[i].buf);
                    partialBatchScratch[i] = null;
                }
                return;
            }
            for (int i = 0; i < validCount; i++) {
                partialQueue.offer(partialBatchScratch[i]);
                partialBatchScratch[i] = null;
            }
            if (disposed) {
                while (partialQueue.poll() != null) {
                    // discard on concurrent disposal
                }
                partialBatchCount.set(0);
                partialPendingBytes.set(0L);
                return;
            }
            partialBatchCount.incrementAndGet();
            partialPendingBytes.addAndGet(batchBytes);
            lastPaintWidth = width;
            lastPaintHeight = height;
            lastDirtyRatio = Math.min(1.0f, dirtyArea / (float) pixelCount);
        }

        recordPaintTime(t0);
    }

    private void recordWorkerState(boolean ambSupport, boolean ambEnabled, float ambIntensity, float ambSpread, boolean ambSidebars, int w, int h) {
        workerInit = true;
        lastWorkerAmbSupport = ambSupport;
        lastWorkerAmbEnabled = ambEnabled;
        lastWorkerAmbIntensity = ambIntensity;
        lastWorkerAmbSpread = ambSpread;
        lastWorkerAmbSidebars = ambSidebars;
        lastWorkerW = w;
        lastWorkerH = h;
    }

    private void publishAmbientSnapshot(boolean active, boolean ambSupport, boolean ambEnabled, float ambIntensity, float ambSpread, boolean ambSidebars) {
        if (disposed) {
            return;
        }
        int[] copy = active ? workAmbientAbgr.clone() : null;
        readyAmbient.set(new AmbientSnapshot(active, copy, ambSupport, ambEnabled, ambIntensity, ambSpread, ambSidebars));
    }

    private void discardStalePartials(long upToSeq) {
        FramePatch p;
        while ((p = partialQueue.peek()) != null && p.seq < upToSeq) {
            p = partialQueue.poll();
            if (p != null) {
                partialPendingBytes.addAndGet(-((long) p.w * p.h * 4L));
                recycleBuffer(p.buf);
            }
        }
        if (partialQueue.isEmpty()) {
            partialBatchCount.set(0);
            partialPendingBytes.set(0L);
        }
    }

    /**
     * Must be called on the Minecraft render/client thread.
     * Returns null before the first CEF frame arrives.
     */
    @Nullable
    public Identifier getTextureIdentifier() {
        GpuDevice device = RenderSystem.tryGetDevice();
        if (disposed || device == null) {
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

        FramePatch full = readyFullFrame.getAndSet(null);
        boolean hasPartial = !partialQueue.isEmpty();

        if (full != null || hasPartial) {
            long upStart = System.nanoTime();
            Minecraft client = Minecraft.getInstance();
            CommandEncoder encoder = null;

            if (full != null) {
                try {
                    if (!disposed && client != null) {
                        if (dynamicTexture == null || uploadedWidth != full.frameW || uploadedHeight != full.frameH) {
                            ensureMainTexture(client, full.frameW, full.frameH);
                        }
                        GpuTexture gpuTex = dynamicTexture != null ? dynamicTexture.getTexture() : null;
                        if (gpuTex != null) {
                            encoder = device.createCommandEncoder();
                            int byteCount = full.w * full.h * 4;
                            full.buf.position(0).limit(byteCount);
                            encoder.writeToTexture(gpuTex, full.buf, 0, 0, 0, 0, full.w, full.h);
                            lastUploadedSeq = full.seq;
                            textureReadyForPartial = true;
                            hasUploadedAnyFrame = true;
                            totalUploads.incrementAndGet();
                            fullUploads.incrementAndGet();
                            recordAppliedSettings(full.ambSupport, full.ambEnabled, full.ambIntensity, full.ambSpread, full.ambSidebars);
                            logUploadMilestones(full.w, full.h, full.hasNonBlack);
                        }
                    }
                } finally {
                    recycleBuffer(full.buf);
                }
            }

            if (!partialQueue.isEmpty() && !disposed && client != null) {
                renderDrainScratch.clear();
                FramePatch p;
                while ((p = partialQueue.poll()) != null) {
                    renderDrainScratch.add(p);
                }
                partialBatchCount.set(0);
                partialPendingBytes.set(0L);

                try {
                    int n = renderDrainScratch.size();
                    for (int i = 0; i < n; i++) {
                        FramePatch patch = renderDrainScratch.get(i);
                        if (!textureReadyForPartial
                                || patch.seq <= lastUploadedSeq
                                || patch.frameW != uploadedWidth
                                || patch.frameH != uploadedHeight
                                || dynamicTexture == null) {
                            continue;
                        }
                        GpuTexture gpuTex = dynamicTexture.getTexture();
                        if (gpuTex == null) {
                            continue;
                        }
                        if (patch.x < 0 || patch.y < 0 || patch.w <= 0 || patch.h <= 0
                                || patch.x + patch.w > uploadedWidth || patch.y + patch.h > uploadedHeight) {
                            continue;
                        }
                        if (encoder == null) {
                            encoder = device.createCommandEncoder();
                        }
                        int byteCount = patch.w * patch.h * 4;
                        patch.buf.position(0).limit(byteCount);
                        encoder.writeToTexture(gpuTex, patch.buf, 0, 0, patch.x, patch.y, patch.w, patch.h);
                        lastUploadedSeq = patch.seq;
                        totalUploads.incrementAndGet();
                        partialUploads.incrementAndGet();
                        recordAppliedSettings(patch.ambSupport, patch.ambEnabled, patch.ambIntensity, patch.ambSpread, patch.ambSidebars);
                        logUploadMilestones(uploadedWidth, uploadedHeight, patch.hasNonBlack);
                    }
                } finally {
                    for (int i = 0; i < renderDrainScratch.size(); i++) {
                        recycleBuffer(renderDrainScratch.get(i).buf);
                    }
                    renderDrainScratch.clear();
                }
            }

            recordUploadTime(upStart);
        }

        // Handle ambient glow updates (12.5Hz from onPaint, or cached low-res recompute while paused)
        AmbientSnapshot ambSnap = readyAmbient.getAndSet(null);
        if (!ambSupport || !ambientEnabled || ambientIntensity <= 0.01f) {
            ambientTextureActive = false;
            lastAmbientSupport = ambSupport;
            lastAmbientEnabled = ambientEnabled;
            lastAmbientIntensity = ambientIntensity;
            lastAmbientSpread = ambientSpread;
            lastAmbientSidebars = ambientSidebars;
        } else if (ambSnap != null) {
            if (ambSnap.active && ambSnap.pixels != null) {
                System.arraycopy(ambSnap.pixels, 0, uploadAmbientAbgr, 0, uploadAmbientAbgr.length);
                uploadAmbientTexture(device, true);
            } else {
                ambientTextureActive = false;
            }
            recordAppliedSettings(ambSnap.ambSupport, ambSnap.ambEnabled, ambSnap.ambIntensity, ambSnap.ambSpread, ambSnap.ambSidebars);
        } else if (settingsChanged && uploadedWidth > 0 && uploadedHeight > 0) {
            float spreadY = ambientSpread;
            float spreadX = spreadY * ((float) uploadedHeight / Math.max(1, uploadedWidth));
            if (ambientProcessor.recomputeGlowFromCache(ambientIntensity, spreadX, spreadY, uploadAmbientAbgr)) {
                uploadAmbientTexture(device, true);
            }
            recordAppliedSettings(ambSupport, ambientEnabled, ambientIntensity, ambientSpread, ambientSidebars);
        }

        return (!disposed && textureRegistered) ? textureId : null;
    }

    private void recordAppliedSettings(boolean support, boolean enabled, float intensity, float spread, boolean sidebars) {
        lastAmbientSupport = support;
        lastAmbientEnabled = enabled;
        lastAmbientIntensity = intensity;
        lastAmbientSpread = spread;
        lastAmbientSidebars = sidebars;
    }

    private void logUploadMilestones(int w, int h, boolean hasNonBlack) {
        if (!loggedFirstPaint) {
            loggedFirstPaint = true;
            CinemaMod.LOGGER.info("[CinemaMod] First CEF onPaint uploaded (" + w + "x" + h + ") -> " + textureId);
        }
        if (hasNonBlack && !loggedNonBlackFrame) {
            loggedNonBlackFrame = true;
            CinemaMod.LOGGER.info("[CinemaMod] First non-black video frame uploaded (" + w + "x" + h + ") -> " + textureId);
        }
    }

    @Nullable
    public Identifier getAmbientTextureIdentifier() {
        if (disposed || !ambientSupport || !ambientTextureRegistered || !ambientTextureActive) {
            return null;
        }
        return ambientTextureId;
    }

    private static boolean swizzleFull(IntBuffer srcInts, IntBuffer dstInts, int pixelCount, boolean transparent, boolean checkNonBlack) {
        int i = 0;
        boolean hasNonBlack = false;
        if (transparent) {
            for (; i + 4 <= pixelCount; i += 4) {
                int p0 = srcInts.get(i);
                int p1 = srcInts.get(i + 1);
                int p2 = srcInts.get(i + 2);
                int p3 = srcInts.get(i + 3);
                dstInts.put(i,     (p0 & 0xFF00FF00) | ((p0 & 0x00FF0000) >>> 16) | ((p0 & 0x000000FF) << 16));
                dstInts.put(i + 1, (p1 & 0xFF00FF00) | ((p1 & 0x00FF0000) >>> 16) | ((p1 & 0x000000FF) << 16));
                dstInts.put(i + 2, (p2 & 0xFF00FF00) | ((p2 & 0x00FF0000) >>> 16) | ((p2 & 0x000000FF) << 16));
                dstInts.put(i + 3, (p3 & 0xFF00FF00) | ((p3 & 0x00FF0000) >>> 16) | ((p3 & 0x000000FF) << 16));
            }
            for (; i < pixelCount; i++) {
                int p = srcInts.get(i);
                dstInts.put(i, (p & 0xFF00FF00) | ((p & 0x00FF0000) >>> 16) | ((p & 0x000000FF) << 16));
            }
        } else {
            for (; i + 4 <= pixelCount; i += 4) {
                int p0 = srcInts.get(i);
                int p1 = srcInts.get(i + 1);
                int p2 = srcInts.get(i + 2);
                int p3 = srcInts.get(i + 3);
                dstInts.put(i,     0xFF000000 | (p0 & 0x0000FF00) | ((p0 & 0x00FF0000) >>> 16) | ((p0 & 0x000000FF) << 16));
                dstInts.put(i + 1, 0xFF000000 | (p1 & 0x0000FF00) | ((p1 & 0x00FF0000) >>> 16) | ((p1 & 0x000000FF) << 16));
                dstInts.put(i + 2, 0xFF000000 | (p2 & 0x0000FF00) | ((p2 & 0x00FF0000) >>> 16) | ((p2 & 0x000000FF) << 16));
                dstInts.put(i + 3, 0xFF000000 | (p3 & 0x0000FF00) | ((p3 & 0x00FF0000) >>> 16) | ((p3 & 0x000000FF) << 16));
            }
            for (; i < pixelCount; i++) {
                int p = srcInts.get(i);
                dstInts.put(i, 0xFF000000 | (p & 0x0000FF00) | ((p & 0x00FF0000) >>> 16) | ((p & 0x000000FF) << 16));
            }
        }
        if (checkNonBlack) {
            int step = Math.max(1, pixelCount / 1024);
            for (int k = 0; k < pixelCount; k += step) {
                int p = srcInts.get(k);
                if ((p & 0xFF) > 8 || ((p >>> 8) & 0xFF) > 8 || ((p >>> 16) & 0xFF) > 8) {
                    hasNonBlack = true;
                    break;
                }
            }
        }
        return hasNonBlack;
    }

    private static boolean swizzleSubRect(
            IntBuffer srcInts,
            int srcStride,
            IntBuffer dstInts,
            int x0,
            int y0,
            int rw,
            int rh,
            boolean transparent,
            boolean checkNonBlack
    ) {
        int dstOffset = 0;
        boolean hasNonBlack = false;
        if (transparent) {
            for (int row = 0; row < rh; row++) {
                int srcOffset = (y0 + row) * srcStride + x0;
                int col = 0;
                for (; col + 4 <= rw; col += 4) {
                    int p0 = srcInts.get(srcOffset + col);
                    int p1 = srcInts.get(srcOffset + col + 1);
                    int p2 = srcInts.get(srcOffset + col + 2);
                    int p3 = srcInts.get(srcOffset + col + 3);
                    dstInts.put(dstOffset + col,     (p0 & 0xFF00FF00) | ((p0 & 0x00FF0000) >>> 16) | ((p0 & 0x000000FF) << 16));
                    dstInts.put(dstOffset + col + 1, (p1 & 0xFF00FF00) | ((p1 & 0x00FF0000) >>> 16) | ((p1 & 0x000000FF) << 16));
                    dstInts.put(dstOffset + col + 2, (p2 & 0xFF00FF00) | ((p2 & 0x00FF0000) >>> 16) | ((p2 & 0x000000FF) << 16));
                    dstInts.put(dstOffset + col + 3, (p3 & 0xFF00FF00) | ((p3 & 0x00FF0000) >>> 16) | ((p3 & 0x000000FF) << 16));
                }
                for (; col < rw; col++) {
                    int p = srcInts.get(srcOffset + col);
                    dstInts.put(dstOffset + col, (p & 0xFF00FF00) | ((p & 0x00FF0000) >>> 16) | ((p & 0x000000FF) << 16));
                }
                dstOffset += rw;
            }
        } else {
            for (int row = 0; row < rh; row++) {
                int srcOffset = (y0 + row) * srcStride + x0;
                int col = 0;
                for (; col + 4 <= rw; col += 4) {
                    int p0 = srcInts.get(srcOffset + col);
                    int p1 = srcInts.get(srcOffset + col + 1);
                    int p2 = srcInts.get(srcOffset + col + 2);
                    int p3 = srcInts.get(srcOffset + col + 3);
                    dstInts.put(dstOffset + col,     0xFF000000 | (p0 & 0x0000FF00) | ((p0 & 0x00FF0000) >>> 16) | ((p0 & 0x000000FF) << 16));
                    dstInts.put(dstOffset + col + 1, 0xFF000000 | (p1 & 0x0000FF00) | ((p1 & 0x00FF0000) >>> 16) | ((p1 & 0x000000FF) << 16));
                    dstInts.put(dstOffset + col + 2, 0xFF000000 | (p2 & 0x0000FF00) | ((p2 & 0x00FF0000) >>> 16) | ((p2 & 0x000000FF) << 16));
                    dstInts.put(dstOffset + col + 3, 0xFF000000 | (p3 & 0x0000FF00) | ((p3 & 0x00FF0000) >>> 16) | ((p3 & 0x000000FF) << 16));
                }
                for (; col < rw; col++) {
                    int p = srcInts.get(srcOffset + col);
                    dstInts.put(dstOffset + col, 0xFF000000 | (p & 0x0000FF00) | ((p & 0x00FF0000) >>> 16) | ((p & 0x000000FF) << 16));
                }
                dstOffset += rw;
            }
        }
        if (checkNonBlack) {
            int total = rw * rh;
            int step = Math.max(1, total / 256);
            for (int k = 0; k < total; k += step) {
                int p = dstInts.get(k);
                if ((p & 0xFF) > 8 || ((p >>> 8) & 0xFF) > 8 || ((p >>> 16) & 0xFF) > 8) {
                    hasNonBlack = true;
                    break;
                }
            }
        }
        return hasNonBlack;
    }

    private void ensureMainTexture(Minecraft client, int w, int h) {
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

    private void uploadAmbientTexture(GpuDevice device, boolean active) {
        Minecraft client = Minecraft.getInstance();
        if (client == null || disposed) {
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
        GpuTexture gpuTex = ambientDynamicTexture.getTexture();
        if (gpuTex != null) {
            ambientDirectBuf.clear();
            ambientDirectBuf.asIntBuffer().put(uploadAmbientAbgr, 0, uploadAmbientAbgr.length);
            ambientDirectBuf.position(0).limit(uploadAmbientAbgr.length * 4);
            device.createCommandEncoder().writeToTexture(
                    gpuTex, ambientDirectBuf, 0, 0,
                    0, 0, AmbientGlowProcessor.AMBIENT_W, AmbientGlowProcessor.AMBIENT_H
            );
            ambientTextureActive = true;
        }
    }

    private ByteBuffer acquireBuffer(int requiredBytes, int frameBytes) {
        if (requiredBytes <= SMALL_BUF_THRESHOLD) {
            ByteBuffer candidate = smallPool.poll();
            if (candidate != null) {
                smallPoolSize.decrementAndGet();
                if (candidate.capacity() >= requiredBytes) {
                    return candidate;
                }
                recycleBuffer(candidate);
            }
            int alloc = Math.max(4096, Math.min(SMALL_BUF_THRESHOLD, roundUpPowerOfTwo(requiredBytes)));
            return ByteBuffer.allocateDirect(alloc).order(ByteOrder.LITTLE_ENDIAN);
        }
        int alloc = Math.max(requiredBytes, frameBytes);
        ByteBuffer candidate = fullPool.poll();
        if (candidate != null) {
            fullPoolSize.decrementAndGet();
            if (candidate.capacity() >= alloc) {
                return candidate;
            }
            recycleBuffer(candidate);
        }
        return ByteBuffer.allocateDirect(alloc).order(ByteOrder.LITTLE_ENDIAN);
    }

    private void recycleBuffer(@Nullable ByteBuffer buf) {
        if (buf == null || disposed) {
            return;
        }
        buf.clear();
        if (buf.capacity() <= SMALL_BUF_THRESHOLD) {
            if (smallPoolSize.incrementAndGet() <= MAX_SMALL_POOL) {
                smallPool.offer(buf);
            } else {
                smallPoolSize.decrementAndGet();
            }
        } else {
            if (fullPoolSize.incrementAndGet() <= MAX_FULL_POOL) {
                fullPool.offer(buf);
            } else {
                fullPoolSize.decrementAndGet();
            }
        }
    }

    private static int roundUpPowerOfTwo(int v) {
        int n = v - 1;
        n |= n >>> 1;
        n |= n >>> 2;
        n |= n >>> 4;
        n |= n >>> 8;
        n |= n >>> 16;
        return (n < 0) ? 1 : n + 1;
    }

    private void recordPaintTime(long startNs) {
        double ms = (System.nanoTime() - startNs) / 1_000_000.0;
        avgOnPaintMs = avgOnPaintMs == 0.0 ? ms : (avgOnPaintMs * 0.90 + ms * 0.10);
        if (ms > maxOnPaintMs) {
            maxOnPaintMs = ms;
        }
    }

    private void recordUploadTime(long startNs) {
        double ms = (System.nanoTime() - startNs) / 1_000_000.0;
        avgUploadMs = avgUploadMs == 0.0 ? ms : (avgUploadMs * 0.90 + ms * 0.10);
        if (ms > maxUploadMs) {
            maxUploadMs = ms;
        }
    }

    public long getLastPaintTimeMs() {
        return lastPaintTimeMs.get();
    }

    public boolean hasUploadedNonBlackFrame() {
        return loggedNonBlackFrame;
    }

    public void resetFrameMilestones() {
        loggedFirstPaint = false;
        loggedNonBlackFrame = false;
        lastPaintTimeMs.set(0L);
    }

    AmbientGlowProcessor getAmbientProcessor() {
        return ambientProcessor;
    }

    public long getTotalPaints() {
        return totalPaints.get();
    }

    public long getTotalUploads() {
        return totalUploads.get();
    }

    public long getFullUploads() {
        return fullUploads.get();
    }

    public long getPartialUploads() {
        return partialUploads.get();
    }

    public double getAvgOnPaintMs() {
        return avgOnPaintMs;
    }

    public double getMaxOnPaintMs() {
        return maxOnPaintMs;
    }

    public double getAvgUploadMs() {
        return avgUploadMs;
    }

    public double getMaxUploadMs() {
        return maxUploadMs;
    }

    public float getLastDirtyRatio() {
        return lastDirtyRatio;
    }

    private void releaseMainTextureOnClientThread(Minecraft client) {
        RenderUtil.invalidateTextureRenderTypes(textureId);
        boolean hasDevice = RenderSystem.tryGetDevice() != null;
        if (textureRegistered) {
            if (hasDevice && client != null && client.getTextureManager() != null) {
                try {
                    client.getTextureManager().release(textureId);
                } catch (Throwable ignored) {
                }
            }
            textureRegistered = false;
        } else if (dynamicTexture != null && hasDevice) {
            try {
                dynamicTexture.close();
            } catch (Throwable ignored) {
            }
        }
        dynamicTexture = null;
        nativeImage = null;
        uploadedWidth = 0;
        uploadedHeight = 0;
        textureReadyForPartial = false;
    }

    private void releaseTextureOnClientThread(Minecraft client) {
        releaseMainTextureOnClientThread(client);
        RenderUtil.invalidateTextureRenderTypes(ambientTextureId);
        boolean hasDevice = RenderSystem.tryGetDevice() != null;
        if (ambientTextureRegistered) {
            if (hasDevice && client != null && client.getTextureManager() != null) {
                try {
                    client.getTextureManager().release(ambientTextureId);
                } catch (Throwable ignored) {
                }
            }
            ambientTextureRegistered = false;
        } else if (ambientDynamicTexture != null && hasDevice) {
            try {
                ambientDynamicTexture.close();
            } catch (Throwable ignored) {
            }
        }
        ambientDynamicTexture = null;
        ambientNativeImage = null;
        ambientTextureActive = false;
    }

    protected void cleanup() {
        disposed = true;
        textureReadyForPartial = false;
        readyFullFrame.getAndSet(null);
        while (partialQueue.poll() != null) {
            // drain
        }
        partialBatchCount.set(0);
        partialPendingBytes.set(0L);
        readyAmbient.set(null);
        fullPool.clear();
        fullPoolSize.set(0);
        smallPool.clear();
        smallPoolSize.set(0);

        // Re-drain in case an onPaint call finished staging right as disposed became true
        readyFullFrame.getAndSet(null);
        while (partialQueue.poll() != null) {
            // drain
        }
        readyAmbient.set(null);

        RenderUtil.invalidateTextureRenderTypes(textureId);
        RenderUtil.invalidateTextureRenderTypes(ambientTextureId);
        Minecraft client = Minecraft.getInstance();
        if (client != null) {
            if (client.isSameThread()) {
                releaseTextureOnClientThread(client);
            } else {
                client.execute(() -> releaseTextureOnClientThread(client));
            }
        }
    }

    private static final class FramePatch {
        final long seq;
        final int frameW;
        final int frameH;
        final int x;
        final int y;
        final int w;
        final int h;
        final boolean fullFrame;
        final boolean hasNonBlack;
        final ByteBuffer buf;
        final boolean ambSupport;
        final boolean ambEnabled;
        final float ambIntensity;
        final float ambSpread;
        final boolean ambSidebars;

        FramePatch(
                long seq,
                int frameW,
                int frameH,
                int x,
                int y,
                int w,
                int h,
                boolean fullFrame,
                boolean hasNonBlack,
                ByteBuffer buf,
                boolean ambSupport,
                boolean ambEnabled,
                float ambIntensity,
                float ambSpread,
                boolean ambSidebars
        ) {
            this.seq = seq;
            this.frameW = frameW;
            this.frameH = frameH;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.fullFrame = fullFrame;
            this.hasNonBlack = hasNonBlack;
            this.buf = buf;
            this.ambSupport = ambSupport;
            this.ambEnabled = ambEnabled;
            this.ambIntensity = ambIntensity;
            this.ambSpread = ambSpread;
            this.ambSidebars = ambSidebars;
        }
    }

    private record AmbientSnapshot(
            boolean active,
            @Nullable int[] pixels,
            boolean ambSupport,
            boolean ambEnabled,
            float ambIntensity,
            float ambSpread,
            boolean ambSidebars
    ) {}

}
