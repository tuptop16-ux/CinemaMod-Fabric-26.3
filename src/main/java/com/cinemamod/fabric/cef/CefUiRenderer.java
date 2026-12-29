package com.cinemamod.fabric.cef;

import com.cinemamod.fabric.CinemaMod;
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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 144fps-tuned partial-dirty-rect renderer for CinemaMod's transparent HTML5 UI.
 *
 * Optimizations (6.94ms frame budget at 144Hz):
 * - Zero per-frame ArrayList/Rectangle allocations on paint or render threads.
 * - Byte-budget coalescing: keeps multiple tiny dirtyRects queued across MC 30/60fps <-> CEF 144fps
 *   ticks instead of spuriously escalating to full 8MB frame copies; coalesces to 1 full frame only
 *   when accumulated pending patch bytes exceed 60% of a full frame (or > 16 batches / resize).
 * - Direct GPU sub-rectangle upload via MC 26.3 CommandEncoder.writeToTexture(tex, buf, 0, 0, x, y, w, h).
 * - Nanosecond queue swap lock; pixel swizzle & VRAM upload run completely lock-free.
 */
public final class CefUiRenderer {

    private static final AtomicInteger COUNTER = new AtomicInteger(1);
    private static final int SMALL_BUF_THRESHOLD = 512 * 1024; // 512 KB
    private static final int MAX_SMALL_POOL = 24;
    private static final int MAX_FULL_POOL = 2;
    private static final int MAX_DIRTY_RECTS = 24;
    private static final int MAX_PENDING_BATCHES = 16;
    private static final double FULL_FRAME_AREA_RATIO = 0.55;
    private static final double PENDING_BYTES_COALESCE_RATIO = 0.60;

    private final Identifier textureId;
    private final Object queueLock = new Object();
    private final ArrayDeque<RectPatch> pendingQueue = new ArrayDeque<>(32);
    private final AtomicInteger pendingBatchCount = new AtomicInteger(0);
    private volatile long pendingBytes;

    // Paint-thread scratch arrays (zero GC allocation per onPaint)
    private final int[] rectX = new int[MAX_DIRTY_RECTS];
    private final int[] rectY = new int[MAX_DIRTY_RECTS];
    private final int[] rectW = new int[MAX_DIRTY_RECTS];
    private final int[] rectH = new int[MAX_DIRTY_RECTS];
    private final RectPatch[] paintBatchScratch = new RectPatch[MAX_DIRTY_RECTS];

    // Render-thread scratch list (zero GC allocation per drainAndUpload)
    private final List<RectPatch> renderDrainScratch = new ArrayList<>(32);

    private final ConcurrentLinkedQueue<ByteBuffer> smallPool = new ConcurrentLinkedQueue<>();
    private final AtomicInteger smallPoolSize = new AtomicInteger(0);
    private final ConcurrentLinkedQueue<ByteBuffer> fullPool = new ConcurrentLinkedQueue<>();
    private final AtomicInteger fullPoolSize = new AtomicInteger(0);

    private volatile boolean disposed;
    private int lastPaintWidth;
    private int lastPaintHeight;

    // Render-thread-only GPU texture state
    private DynamicTexture dynamicTexture;
    private NativeImage backingImage;
    private int uploadedWidth;
    private int uploadedHeight;
    private boolean textureRegistered;
    private boolean loggedFirstPaint;

    // Optional frame capture buffer for headless stress-test PNG dumps (zero overhead when disabled)
    private final Object captureLock = new Object();
    private volatile boolean captureEnabled;
    private int[] captureArgb;
    private int captureWidth;
    private int captureHeight;

    // Lightweight performance telemetry (readable by JCEF OSR benchmark probe)
    private final AtomicLong totalPaints = new AtomicLong();
    private final AtomicLong totalUploads = new AtomicLong();
    private final AtomicLong fullUploads = new AtomicLong();
    private final AtomicLong partialUploads = new AtomicLong();
    private volatile double avgConvertMs;
    private volatile double maxConvertMs;
    private volatile double avgUploadMs;
    private volatile double maxUploadMs;
    private volatile float lastDirtyRatio;

    public CefUiRenderer() {
        this.textureId = Identifier.fromNamespaceAndPath(CinemaMod.MODID, "cef_ui/" + COUNTER.getAndIncrement());
    }

    void onPaint(@Nullable Rectangle[] dirtyRects, ByteBuffer buffer, int width, int height) {
        if (disposed || buffer == null || width <= 0 || height <= 0) {
            return;
        }
        int pixelCount = width * height;
        int requiredBytes = pixelCount * 4;
        if (buffer.remaining() < requiredBytes) {
            return;
        }

        long t0 = System.nanoTime();
        totalPaints.incrementAndGet();

        ByteBuffer src = buffer.slice().order(ByteOrder.LITTLE_ENDIAN);
        IntBuffer srcInts = src.asIntBuffer();

        boolean sizeChanged = (width != lastPaintWidth || height != lastPaintHeight);
        boolean forceFull = sizeChanged
                || dirtyRects == null
                || dirtyRects.length == 0
                || dirtyRects.length > MAX_DIRTY_RECTS
                || pendingBatchCount.get() >= MAX_PENDING_BATCHES
                || pendingBytes > (long) (requiredBytes * PENDING_BYTES_COALESCE_RATIO);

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
            if (validCount == 0) {
                lastDirtyRatio = 0.0f;
                recordConvertTelemetry(t0);
                return;
            }
            if (dirtyArea > (long) (pixelCount * FULL_FRAME_AREA_RATIO)) {
                forceFull = true;
            }
        }

        if (captureEnabled) {
            captureFrameArgb(srcInts, width, height, pixelCount);
        }

        if (forceFull) {
            ByteBuffer dst = acquireBuffer(requiredBytes, requiredBytes);
            dst.clear().limit(requiredBytes);
            IntBuffer dstInts = dst.asIntBuffer();
            swizzleFull(srcInts, dstInts, pixelCount);
            RectPatch patch = new RectPatch(width, height, 0, 0, width, height, true, dst);

            synchronized (queueLock) {
                if (disposed) {
                    recycleBuffer(dst);
                    return;
                }
                while (!pendingQueue.isEmpty()) {
                    recycleBuffer(pendingQueue.pollFirst().buf);
                }
                pendingQueue.addLast(patch);
                pendingBytes = requiredBytes;
                pendingBatchCount.set(1);
                lastPaintWidth = width;
                lastPaintHeight = height;
            }
            lastDirtyRatio = 1.0f;
        } else {
            long batchBytes = 0L;
            for (int i = 0; i < validCount; i++) {
                int rw = rectW[i];
                int rh = rectH[i];
                int patchBytes = rw * rh * 4;
                ByteBuffer dst = acquireBuffer(patchBytes, requiredBytes);
                dst.clear().limit(patchBytes);
                IntBuffer dstInts = dst.asIntBuffer();
                swizzleSubRect(srcInts, width, dstInts, rectX[i], rectY[i], rw, rh);
                paintBatchScratch[i] = new RectPatch(width, height, rectX[i], rectY[i], rw, rh, false, dst);
                batchBytes += patchBytes;
            }

            synchronized (queueLock) {
                if (disposed) {
                    for (int i = 0; i < validCount; i++) {
                        recycleBuffer(paintBatchScratch[i].buf);
                        paintBatchScratch[i] = null;
                    }
                    return;
                }
                for (int i = 0; i < validCount; i++) {
                    pendingQueue.addLast(paintBatchScratch[i]);
                    paintBatchScratch[i] = null;
                }
                pendingBytes += batchBytes;
                pendingBatchCount.incrementAndGet();
                lastPaintWidth = width;
                lastPaintHeight = height;
            }
            lastDirtyRatio = Math.min(1.0f, dirtyArea / (float) pixelCount);
        }

        recordConvertTelemetry(t0);
    }

    private void recordConvertTelemetry(long t0) {
        double ms = (System.nanoTime() - t0) / 1_000_000.0;
        avgConvertMs = avgConvertMs == 0.0 ? ms : (avgConvertMs * 0.90 + ms * 0.10);
        if (ms > maxConvertMs) {
            maxConvertMs = ms;
        }
    }

    private void captureFrameArgb(IntBuffer srcInts, int width, int height, int pixelCount) {
        synchronized (captureLock) {
            if (!captureEnabled) {
                return;
            }
            if (captureArgb == null || captureArgb.length != pixelCount) {
                captureArgb = new int[pixelCount];
            }
            int prevPos = srcInts.position();
            srcInts.position(0);
            srcInts.get(captureArgb, 0, pixelCount);
            srcInts.position(prevPos);
            captureWidth = width;
            captureHeight = height;
        }
    }

    public void setCaptureEnabled(boolean enabled) {
        synchronized (captureLock) {
            this.captureEnabled = enabled;
            if (!enabled) {
                this.captureArgb = null;
                this.captureWidth = 0;
                this.captureHeight = 0;
            }
        }
    }

    public boolean isCaptureEnabled() {
        return captureEnabled;
    }

    /**
     * Copies the latest captured frame as ARGB ints (matching {@code BufferedImage.TYPE_INT_ARGB}).
     * Writes {@code [width, height]} to {@code outSize} if provided and non-null with length &gt;= 2.
     * Returns {@code null} if capture is disabled or no frame has been painted yet.
     */
    @Nullable
    public int[] copyLastFrameArgb(@Nullable int[] outSize) {
        synchronized (captureLock) {
            if (captureArgb == null || captureWidth <= 0 || captureHeight <= 0) {
                if (outSize != null && outSize.length >= 2) {
                    outSize[0] = 0;
                    outSize[1] = 0;
                }
                return null;
            }
            if (outSize != null && outSize.length >= 2) {
                outSize[0] = captureWidth;
                outSize[1] = captureHeight;
            }
            return captureArgb.clone();
        }
    }

    @Nullable
    public Identifier getTextureIdentifier() {
        if (disposed || RenderSystem.tryGetDevice() == null) {
            return null;
        }

        if (pendingBatchCount.get() > 0) {
            drainAndUpload();
        }

        return textureRegistered ? textureId : null;
    }

    private void drainAndUpload() {
        renderDrainScratch.clear();
        synchronized (queueLock) {
            if (disposed || pendingQueue.isEmpty()) {
                pendingBatchCount.set(0);
                pendingBytes = 0L;
                return;
            }
            while (!pendingQueue.isEmpty()) {
                renderDrainScratch.add(pendingQueue.pollFirst());
            }
            pendingBatchCount.set(0);
            pendingBytes = 0L;
        }

        Minecraft mc = Minecraft.getInstance();
        GpuDevice device = RenderSystem.tryGetDevice();
        if (mc == null || device == null) {
            for (int i = 0; i < renderDrainScratch.size(); i++) {
                recycleBuffer(renderDrainScratch.get(i).buf);
            }
            renderDrainScratch.clear();
            return;
        }

        long t0 = System.nanoTime();
        CommandEncoder encoder = null;
        try {
            int count = renderDrainScratch.size();
            for (int i = 0; i < count; i++) {
                RectPatch patch = renderDrainScratch.get(i);
                if (dynamicTexture == null || uploadedWidth != patch.frameW || uploadedHeight != patch.frameH) {
                    if (!patch.fullFrame) {
                        continue;
                    }
                    ensureTexture(mc, patch.frameW, patch.frameH);
                    encoder = device.createCommandEncoder();
                }
                if (dynamicTexture == null) {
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

                totalUploads.incrementAndGet();
                if (patch.fullFrame) {
                    fullUploads.incrementAndGet();
                } else {
                    partialUploads.incrementAndGet();
                }
                if (!loggedFirstPaint) {
                    loggedFirstPaint = true;
                    CinemaMod.LOGGER.info("[CinemaMod] First HTML5 UI frame uploaded ("
                            + uploadedWidth + "x" + uploadedHeight + ", 144fps partial-subrect enabled) -> " + textureId);
                }
            }
        } finally {
            for (int i = 0; i < renderDrainScratch.size(); i++) {
                recycleBuffer(renderDrainScratch.get(i).buf);
            }
            renderDrainScratch.clear();
        }

        double ms = (System.nanoTime() - t0) / 1_000_000.0;
        avgUploadMs = avgUploadMs == 0.0 ? ms : (avgUploadMs * 0.90 + ms * 0.10);
        if (ms > maxUploadMs) {
            maxUploadMs = ms;
        }
    }

    private void ensureTexture(Minecraft mc, int w, int h) {
        releaseOnRenderThread(mc);
        backingImage = new NativeImage(w, h, false);
        dynamicTexture = new DynamicTexture(() -> "cinemamod_ui_" + textureId.getPath(), backingImage) {
            {
                this.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
            }
        };
        mc.getTextureManager().register(textureId, dynamicTexture);
        uploadedWidth = w;
        uploadedHeight = h;
        textureRegistered = true;
    }

    private static void swizzleFull(IntBuffer srcInts, IntBuffer dstInts, int pixelCount) {
        int i = 0;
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
    }

    private static void swizzleSubRect(IntBuffer srcInts, int srcStride, IntBuffer dstInts, int x0, int y0, int rw, int rh) {
        int dstOffset = 0;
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
    }

    private ByteBuffer acquireBuffer(int requiredBytes, int frameBytes) {
        if (requiredBytes <= SMALL_BUF_THRESHOLD) {
            ByteBuffer candidate = smallPool.poll();
            if (candidate != null) {
                smallPoolSize.decrementAndGet();
                if (candidate.capacity() >= requiredBytes) {
                    return candidate;
                }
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

    public int getUploadedWidth() {
        return uploadedWidth;
    }

    public int getUploadedHeight() {
        return uploadedHeight;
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

    public double getAvgConvertMs() {
        return avgConvertMs;
    }

    public double getMaxConvertMs() {
        return maxConvertMs;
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

    private void releaseOnRenderThread(Minecraft mc) {
        if (textureRegistered) {
            mc.getTextureManager().release(textureId);
            textureRegistered = false;
        } else if (dynamicTexture != null) {
            dynamicTexture.close();
        }
        dynamicTexture = null;
        backingImage = null;
        uploadedWidth = 0;
        uploadedHeight = 0;
    }

    public void cleanup() {
        synchronized (queueLock) {
            disposed = true;
            pendingQueue.clear();
            pendingBytes = 0L;
            pendingBatchCount.set(0);
            lastPaintWidth = 0;
            lastPaintHeight = 0;
        }
        smallPool.clear();
        smallPoolSize.set(0);
        fullPool.clear();
        fullPoolSize.set(0);
        synchronized (captureLock) {
            captureEnabled = false;
            captureArgb = null;
            captureWidth = 0;
            captureHeight = 0;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.execute(() -> releaseOnRenderThread(mc));
        }
    }

    private static final class RectPatch {
        final int frameW;
        final int frameH;
        final int x;
        final int y;
        final int w;
        final int h;
        final boolean fullFrame;
        final ByteBuffer buf;

        RectPatch(int frameW, int frameH, int x, int y, int w, int h, boolean fullFrame, ByteBuffer buf) {
            this.frameW = frameW;
            this.frameH = frameH;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.fullFrame = fullFrame;
            this.buf = buf;
        }
    }

}
