package com.cinemamod.fabric.cef;

import java.nio.IntBuffer;

/**
 * Pure-Java, zero-allocation-per-frame ambient light & pillarbox/letterbox sidebar blur processor
 * modeled after Ambient Light for YouTube.
 */
public final class AmbientGlowProcessor {

    public static final int AMBIENT_W = 80;
    public static final int AMBIENT_H = 45;

    private static final int SIDEBAR_W = 48;
    private static final int SIDEBAR_H = 27;
    private static final int SIDEBAR_BLUR_RADIUS = 4;
    private static final int GLOW_BLUR_RADIUS = 6;
    private static final int BLACK_BAR_THRESHOLD = 14;
    private static final float TEMPORAL_ALPHA = 0.22f;
    private static final float BOUNDS_EMA_ALPHA = 0.25f;
    private static final float EDGE_BAND = 0.14f;
    private static final float FEATHER_PX = 12.0f;
    private static final float[] FEATHER_LUT = new float[13];

    static {
        for (int dist = 0; dist < FEATHER_LUT.length; dist++) {
            float t = dist / FEATHER_PX;
            FEATHER_LUT[dist] = 0.35f + 0.65f * t * t * (3.0f - 2.0f * t);
        }
    }

    private final Object stateLock = new Object();

    // Pre-allocated 1D horizontal lookup arrays for sidebar bilinear upsampling
    private int[] xGrid0 = new int[0];
    private int[] xGrid1 = new int[0];
    private float[] xFrac = new float[0];
    private int xGridW = -1;

    // Pre-allocated sidebar 48x27 buffers (zero allocation per frame)
    private final float[] sideR = new float[SIDEBAR_W * SIDEBAR_H];
    private final float[] sideG = new float[SIDEBAR_W * SIDEBAR_H];
    private final float[] sideB = new float[SIDEBAR_W * SIDEBAR_H];
    private final float[] sideTmpR = new float[SIDEBAR_W * SIDEBAR_H];
    private final float[] sideTmpG = new float[SIDEBAR_W * SIDEBAR_H];
    private final float[] sideTmpB = new float[SIDEBAR_W * SIDEBAR_H];
    private final float[] sideSmoothR = new float[SIDEBAR_W * SIDEBAR_H];
    private final float[] sideSmoothG = new float[SIDEBAR_W * SIDEBAR_H];
    private final float[] sideSmoothB = new float[SIDEBAR_W * SIDEBAR_H];
    private boolean sideEmaInit;

    // Pre-allocated outer glow 80x45 buffers (zero allocation per frame)
    private final float[] glowR = new float[AMBIENT_W * AMBIENT_H];
    private final float[] glowG = new float[AMBIENT_W * AMBIENT_H];
    private final float[] glowB = new float[AMBIENT_W * AMBIENT_H];
    private final float[] glowTmpR = new float[AMBIENT_W * AMBIENT_H];
    private final float[] glowTmpG = new float[AMBIENT_W * AMBIENT_H];
    private final float[] glowTmpB = new float[AMBIENT_W * AMBIENT_H];
    private final float[] glowSmoothR = new float[AMBIENT_W * AMBIENT_H];
    private final float[] glowSmoothG = new float[AMBIENT_W * AMBIENT_H];
    private final float[] glowSmoothB = new float[AMBIENT_W * AMBIENT_H];
    private boolean glowEmaInit;

    // Temporal active-content bounds state
    private float smoothLeftNorm;
    private float smoothRightNorm = 1.0f;
    private float smoothTopNorm;
    private float smoothBottomNorm = 1.0f;
    private boolean boundsInit;
    private boolean hadContentEver;

    private int lastContentLeft;
    private int lastContentTop;
    private int lastContentRight;
    private int lastContentBottom;
    private int lastFrameW;
    private int lastFrameH;

    // Tiny 160x90 cached downsample for instant paused slider updates without retaining 9MB raw buffers
    private static final int CACHE_W = 160;
    private static final int CACHE_H = 90;
    private final int[] cachedDownsampleBgra = new int[CACHE_W * CACHE_H];
    private final IntBuffer cachedDownsampleInts = IntBuffer.wrap(cachedDownsampleBgra);
    private boolean hasCachedDownsample;

    public void reset() {
        synchronized (stateLock) {
            sideEmaInit = false;
            glowEmaInit = false;
            boundsInit = false;
            hadContentEver = false;
            hasCachedDownsample = false;
            lastContentLeft = 0;
            lastContentTop = 0;
            lastContentRight = 0;
            lastContentBottom = 0;
            lastFrameW = 0;
            lastFrameH = 0;
            xGridW = -1;
        }
    }

    /**
     * Convenience helper for sidebar-only processing and testing.
     */
    public void processBgraOnly(byte[] bgra, int w, int h, float intensity, boolean fillSidebars) {
        processFrame(bgra, w, h, intensity, 0.45f, 0.45f, fillSidebars, false, null, true);
    }

    /**
     * Returns [contentLeft, contentTop, contentRight, contentBottom] detected on the last frame.
     */
    public int[] getLastContentBounds() {
        synchronized (stateLock) {
            return new int[]{lastContentLeft, lastContentTop, lastContentRight, lastContentBottom};
        }
    }

    public int getLastContentLeft() {
        synchronized (stateLock) {
            return lastContentLeft;
        }
    }

    public int getLastContentTop() {
        synchronized (stateLock) {
            return lastContentTop;
        }
    }

    public int getLastContentRight() {
        synchronized (stateLock) {
            return lastContentRight;
        }
    }

    public int getLastContentBottom() {
        synchronized (stateLock) {
            return lastContentBottom;
        }
    }

    public void processFrame(
            byte[] bgra,
            int w,
            int h,
            float intensity,
            float spreadX,
            float spreadY,
            boolean fillSidebars,
            boolean generateGlow,
            int[] outAmbientAbgr,
            boolean modifyBgraForSidebars
    ) {
        if (bgra == null || w <= 0 || h <= 0 || bgra.length < w * h * 4) {
            return;
        }

        synchronized (stateLock) {
            float clampedIntensity = clamp01(intensity);
            float sxSpread = Math.max(0.001f, spreadX);
            float sySpread = Math.max(0.001f, spreadY);

            // 1. Active content bounds detection (with temporal smoothing)
            detectContentBounds(bgra, w, h);
            int contentLeft = lastContentLeft;
            int contentTop = lastContentTop;
            int contentRight = lastContentRight;
            int contentBottom = lastContentBottom;

            // 2. 9:16 / 4:3 pillarbox / letterbox ambient blur
            if (fillSidebars && modifyBgraForSidebars) {
                if (hasSignificantBars(w, h, contentLeft, contentTop, contentRight, contentBottom)) {
                    applySidebarBlur(bgra, w, h, contentLeft, contentTop, contentRight, contentBottom, clampedIntensity);
                }
            }

            // 3. Outer directional 80x45 glow texture
            if (generateGlow && outAmbientAbgr != null && outAmbientAbgr.length >= AMBIENT_W * AMBIENT_H) {
                generateOuterGlow(
                        bgra, w, h,
                        contentLeft, contentTop, contentRight, contentBottom,
                        clampedIntensity, sxSpread, sySpread,
                        outAmbientAbgr
                );
            }
        }
    }

    public boolean hasSignificantBars() {
        synchronized (stateLock) {
            if (lastFrameW <= 0 || lastFrameH <= 0) {
                return false;
            }
            return hasSignificantBars(lastFrameW, lastFrameH, lastContentLeft, lastContentTop, lastContentRight, lastContentBottom);
        }
    }

    /**
     * Zero-copy direct IntBuffer entry point: samples CEF's native BGRA buffer directly (0B full-frame copy),
     * updates 48x27 sidebar blur EMA whenever fillSidebars is enabled (even when dstAbgrInts is null on partial frames),
     * fills intersecting sidebar strips when dstAbgrInts is provided, and generates the 80x45 glow texture.
     */
    public void processFrameDirect(
            IntBuffer srcBgraInts,
            int w,
            int h,
            float intensity,
            float spreadX,
            float spreadY,
            boolean fillSidebars,
            boolean generateGlow,
            int[] outAmbientAbgr,
            IntBuffer dstAbgrInts,
            int patchX,
            int patchY,
            int patchW,
            int patchH
    ) {
        if (srcBgraInts == null || w <= 0 || h <= 0 || srcBgraInts.remaining() < w * h) {
            return;
        }

        synchronized (stateLock) {
            float clampedIntensity = clamp01(intensity);
            float sxSpread = Math.max(0.001f, spreadX);
            float sySpread = Math.max(0.001f, spreadY);

            detectContentBoundsDirect(srcBgraInts, w, h);
            int contentLeft = lastContentLeft;
            int contentTop = lastContentTop;
            int contentRight = lastContentRight;
            int contentBottom = lastContentBottom;

            if (generateGlow) {
                captureDownsampleDirect(srcBgraInts, w, h);
            }

            if (fillSidebars) {
                if (hasSignificantBars(w, h, contentLeft, contentTop, contentRight, contentBottom)) {
                    applySidebarBlurDirect(
                            srcBgraInts, dstAbgrInts, w, h,
                            patchX, patchY, patchW, patchH,
                            contentLeft, contentTop, contentRight, contentBottom,
                            clampedIntensity
                    );
                }
            }

            if (generateGlow && outAmbientAbgr != null && outAmbientAbgr.length >= AMBIENT_W * AMBIENT_H) {
                generateOuterGlowDirect(
                        srcBgraInts, w, h,
                        contentLeft, contentTop, contentRight, contentBottom,
                        clampedIntensity, sxSpread, sySpread,
                        outAmbientAbgr
                );
            }
        }
    }

    /**
     * Recomputes the 80x45 outer glow texture from the cached 160x90 downsample when settings change while paused.
     */
    public boolean recomputeGlowFromCache(float intensity, float spreadX, float spreadY, int[] outAmbientAbgr) {
        synchronized (stateLock) {
            if (!hasCachedDownsample || lastFrameW <= 0 || lastFrameH <= 0
                    || outAmbientAbgr == null || outAmbientAbgr.length < AMBIENT_W * AMBIENT_H) {
                return false;
            }
            int cL = clampInt(Math.round((lastContentLeft / (float) Math.max(1, lastFrameW - 1)) * (CACHE_W - 1)), 0, CACHE_W - 1);
            int cR = clampInt(Math.round((lastContentRight / (float) Math.max(1, lastFrameW - 1)) * (CACHE_W - 1)), cL, CACHE_W - 1);
            int cT = clampInt(Math.round((lastContentTop / (float) Math.max(1, lastFrameH - 1)) * (CACHE_H - 1)), 0, CACHE_H - 1);
            int cB = clampInt(Math.round((lastContentBottom / (float) Math.max(1, lastFrameH - 1)) * (CACHE_H - 1)), cT, CACHE_H - 1);
            generateOuterGlowDirect(
                    cachedDownsampleInts, CACHE_W, CACHE_H,
                    cL, cT, cR, cB,
                    clamp01(intensity), Math.max(0.001f, spreadX), Math.max(0.001f, spreadY),
                    outAmbientAbgr
            );
            return true;
        }
    }

    /**
     * Fills only actual >4% sidebar strips intersecting the given destination patch directly in ABGR order.
     * Costs ~0ns for normal 16:9 / 2:1 frames without bars.
     */
    public boolean applyCachedSidebarFillDirect(
            IntBuffer dstAbgrInts,
            int w,
            int h,
            int patchX,
            int patchY,
            int patchW,
            int patchH,
            float intensity
    ) {
        if (dstAbgrInts == null || w <= 0 || h <= 0 || patchW <= 0 || patchH <= 0) {
            return false;
        }
        synchronized (stateLock) {
            if (!hasSidebarsToFill(w, h)) {
                return false;
            }
            ensureXGrid(w);
            float brightness = 0.55f * (0.4f + 0.6f * clamp01(intensity));
            fillSidebarRectanglesDirect(
                    dstAbgrInts, w, h,
                    patchX, patchY, patchW, patchH,
                    lastContentLeft, lastContentTop, lastContentRight, lastContentBottom,
                    brightness
            );
            return true;
        }
    }

    /**
     * Returns true when cached sidebar colors exist for this frame dimension and active bars were detected.
     */
    public boolean hasSidebarsToFill(int w, int h) {
        synchronized (stateLock) {
            if (!sideEmaInit || w <= 0 || h <= 0 || w != lastFrameW || h != lastFrameH) {
                return false;
            }
            return hasSignificantBars(w, h, lastContentLeft, lastContentTop, lastContentRight, lastContentBottom);
        }
    }

    /**
     * Quickly fills sidebar bars on intermediate frames using the cached smoothed sidebar grid
     * without re-scanning bounds, re-sampling, or running blur.
     */
    public boolean applyCachedSidebarFill(byte[] bgra, int w, int h, float intensity) {
        if (bgra == null || w <= 0 || h <= 0 || bgra.length < w * h * 4) {
            return false;
        }
        synchronized (stateLock) {
            if (!hasSidebarsToFill(w, h)) {
                return false;
            }
            ensureXGrid(w);
            float brightness = 0.55f * (0.4f + 0.6f * clamp01(intensity));
            fillSidebarRectangles(bgra, w, h, lastContentLeft, lastContentTop, lastContentRight, lastContentBottom, brightness);
            return true;
        }
    }

    private static boolean hasSignificantBars(
            int w,
            int h,
            int contentLeft,
            int contentTop,
            int contentRight,
            int contentBottom
    ) {
        return contentLeft > w * 0.04f
                || (w - 1 - contentRight) > w * 0.04f
                || contentTop > h * 0.04f
                || (h - 1 - contentBottom) > h * 0.04f;
    }

    private void detectContentBounds(byte[] bgra, int w, int h) {
        int maxX = w - 1;
        int maxY = h - 1;
        int hScans = Math.min(16, h);
        int vScans = Math.min(16, w);
        int stepX = Math.max(1, w / 200);
        int stepY = Math.max(1, h / 200);

        int detectedLeft = -1;
        for (int x = 0; x < w; x += stepX) {
            if (columnHasContent(bgra, w, h, x, hScans)) {
                int exact = x;
                int backLimit = Math.max(0, x - stepX + 1);
                while (exact > backLimit && columnHasContent(bgra, w, h, exact - 1, hScans)) {
                    exact--;
                }
                detectedLeft = exact;
                break;
            }
        }

        int detectedRight = -1;
        if (detectedLeft >= 0) {
            for (int x = maxX; x >= detectedLeft; x -= stepX) {
                if (columnHasContent(bgra, w, h, x, hScans)) {
                    int exact = x;
                    int fwdLimit = Math.min(maxX, x + stepX - 1);
                    while (exact < fwdLimit && columnHasContent(bgra, w, h, exact + 1, hScans)) {
                        exact++;
                    }
                    detectedRight = exact;
                    break;
                }
            }
        }

        int detectedTop = -1;
        for (int y = 0; y < h; y += stepY) {
            if (rowHasContent(bgra, w, y, vScans)) {
                int exact = y;
                int backLimit = Math.max(0, y - stepY + 1);
                while (exact > backLimit && rowHasContent(bgra, w, exact - 1, vScans)) {
                    exact--;
                }
                detectedTop = exact;
                break;
            }
        }

        int detectedBottom = -1;
        if (detectedTop >= 0) {
            for (int y = maxY; y >= detectedTop; y -= stepY) {
                if (rowHasContent(bgra, w, y, vScans)) {
                    int exact = y;
                    int fwdLimit = Math.min(maxY, y + stepY - 1);
                    while (exact < fwdLimit && rowHasContent(bgra, w, exact + 1, vScans)) {
                        exact++;
                    }
                    detectedBottom = exact;
                    break;
                }
            }
        }

        boolean hasContent = detectedLeft >= 0 && detectedRight >= detectedLeft
                && detectedTop >= 0 && detectedBottom >= detectedTop;

        int minW = Math.max(1, Math.round(w * 0.20f));
        int minH = Math.max(1, Math.round(h * 0.20f));

        if (!hasContent) {
            detectedLeft = 0;
            detectedRight = maxX;
            detectedTop = 0;
            detectedBottom = maxY;
        } else {
            if (detectedRight - detectedLeft + 1 < minW) {
                int center = (detectedLeft + detectedRight) / 2;
                detectedLeft = clampInt(center - minW / 2, 0, Math.max(0, w - minW));
                detectedRight = Math.min(maxX, detectedLeft + minW - 1);
            }
            if (detectedBottom - detectedTop + 1 < minH) {
                int center = (detectedTop + detectedBottom) / 2;
                detectedTop = clampInt(center - minH / 2, 0, Math.max(0, h - minH));
                detectedBottom = Math.min(maxY, detectedTop + minH - 1);
            }
        }

        float denomX = Math.max(1.0f, maxX);
        float denomY = Math.max(1.0f, maxY);
        float lNorm = detectedLeft / denomX;
        float rNorm = detectedRight / denomX;
        float tNorm = detectedTop / denomY;
        float bNorm = detectedBottom / denomY;

        if (!boundsInit || (!hadContentEver && hasContent)) {
            smoothLeftNorm = lNorm;
            smoothRightNorm = rNorm;
            smoothTopNorm = tNorm;
            smoothBottomNorm = bNorm;
            boundsInit = true;
            if (hasContent) {
                hadContentEver = true;
            }
        } else if (hasContent) {
            smoothLeftNorm += BOUNDS_EMA_ALPHA * (lNorm - smoothLeftNorm);
            smoothRightNorm += BOUNDS_EMA_ALPHA * (rNorm - smoothRightNorm);
            smoothTopNorm += BOUNDS_EMA_ALPHA * (tNorm - smoothTopNorm);
            smoothBottomNorm += BOUNDS_EMA_ALPHA * (bNorm - smoothBottomNorm);
        }
        // During brief dark cuts (!hasContent), preserve smoothed bounds so sidebars do not jump.

        int outL = clampInt(Math.round(smoothLeftNorm * denomX), 0, maxX);
        int outR = clampInt(Math.round(smoothRightNorm * denomX), outL, maxX);
        int outT = clampInt(Math.round(smoothTopNorm * denomY), 0, maxY);
        int outB = clampInt(Math.round(smoothBottomNorm * denomY), outT, maxY);

        if (outR - outL + 1 < minW) {
            int center = (outL + outR) / 2;
            outL = clampInt(center - minW / 2, 0, Math.max(0, w - minW));
            outR = Math.min(maxX, outL + minW - 1);
        }
        if (outB - outT + 1 < minH) {
            int center = (outT + outB) / 2;
            outT = clampInt(center - minH / 2, 0, Math.max(0, h - minH));
            outB = Math.min(maxY, outT + minH - 1);
        }

        lastContentLeft = outL;
        lastContentTop = outT;
        lastContentRight = outR;
        lastContentBottom = outB;
        lastFrameW = w;
        lastFrameH = h;
    }

    private static boolean columnHasContent(byte[] bgra, int w, int h, int x, int scanCount) {
        for (int k = 0; k < scanCount; k++) {
            int y = Math.min(h - 1, (int) (((k + 0.5f) * h) / scanCount));
            int idx = (y * w + x) * 4;
            int b = bgra[idx] & 0xFF;
            int g = bgra[idx + 1] & 0xFF;
            int r = bgra[idx + 2] & 0xFF;
            if (r > BLACK_BAR_THRESHOLD || g > BLACK_BAR_THRESHOLD || b > BLACK_BAR_THRESHOLD) {
                return true;
            }
        }
        return false;
    }

    private static boolean rowHasContent(byte[] bgra, int w, int y, int scanCount) {
        int rowOffset = y * w * 4;
        for (int k = 0; k < scanCount; k++) {
            int x = Math.min(w - 1, (int) (((k + 0.5f) * w) / scanCount));
            int idx = rowOffset + x * 4;
            int b = bgra[idx] & 0xFF;
            int g = bgra[idx + 1] & 0xFF;
            int r = bgra[idx + 2] & 0xFF;
            if (r > BLACK_BAR_THRESHOLD || g > BLACK_BAR_THRESHOLD || b > BLACK_BAR_THRESHOLD) {
                return true;
            }
        }
        return false;
    }

    private void applySidebarBlur(
            byte[] bgra,
            int w,
            int h,
            int contentLeft,
            int contentTop,
            int contentRight,
            int contentBottom,
            float intensity
    ) {
        int contentW = Math.max(1, contentRight - contentLeft + 1);
        int contentH = Math.max(1, contentBottom - contentTop + 1);

        // Sample 48x27 grid strictly from the active content region
        for (int gy = 0; gy < SIDEBAR_H; gy++) {
            int sy = clampInt(contentTop + (int) (((gy + 0.5f) / SIDEBAR_H) * contentH), contentTop, contentBottom);
            int rowBase = sy * w;
            int gRow = gy * SIDEBAR_W;
            for (int gx = 0; gx < SIDEBAR_W; gx++) {
                int sx = clampInt(contentLeft + (int) (((gx + 0.5f) / SIDEBAR_W) * contentW), contentLeft, contentRight);
                int idx = (rowBase + sx) * 4;
                int gi = gRow + gx;
                sideB[gi] = bgra[idx] & 0xFF;
                sideG[gi] = bgra[idx + 1] & 0xFF;
                sideR[gi] = bgra[idx + 2] & 0xFF;
            }
        }

        // 2-pass separable box blur (radius = 4)
        boxBlur2Pass(sideR, sideG, sideB, sideTmpR, sideTmpG, sideTmpB, SIDEBAR_W, SIDEBAR_H, SIDEBAR_BLUR_RADIUS);

        // Temporal EMA (alpha = 0.22f)
        int len = SIDEBAR_W * SIDEBAR_H;
        if (!sideEmaInit) {
            System.arraycopy(sideR, 0, sideSmoothR, 0, len);
            System.arraycopy(sideG, 0, sideSmoothG, 0, len);
            System.arraycopy(sideB, 0, sideSmoothB, 0, len);
            sideEmaInit = true;
        } else {
            for (int i = 0; i < len; i++) {
                sideSmoothR[i] += TEMPORAL_ALPHA * (sideR[i] - sideSmoothR[i]);
                sideSmoothG[i] += TEMPORAL_ALPHA * (sideG[i] - sideSmoothG[i]);
                sideSmoothB[i] += TEMPORAL_ALPHA * (sideB[i] - sideSmoothB[i]);
            }
        }

        ensureXGrid(w);

        float brightness = 0.55f * (0.4f + 0.6f * intensity);
        fillSidebarRectangles(bgra, w, h, contentLeft, contentTop, contentRight, contentBottom, brightness);
    }

    private void ensureXGrid(int w) {
        if (xGrid0.length < w) {
            xGrid0 = new int[w];
            xGrid1 = new int[w];
            xFrac = new float[w];
            xGridW = -1;
        }
        if (xGridW != w) {
            float scaleX = (float) SIDEBAR_W / w;
            for (int x = 0; x < w; x++) {
                float fx = (x + 0.5f) * scaleX - 0.5f;
                int gx0;
                float tx;
                if (fx <= 0.0f) {
                    gx0 = 0;
                    tx = 0.0f;
                } else if (fx >= SIDEBAR_W - 1) {
                    gx0 = SIDEBAR_W - 1;
                    tx = 0.0f;
                } else {
                    gx0 = (int) fx;
                    tx = fx - gx0;
                }
                xGrid0[x] = gx0;
                xGrid1[x] = Math.min(SIDEBAR_W - 1, gx0 + 1);
                xFrac[x] = tx;
            }
            xGridW = w;
        }
    }

    private void fillSidebarRectangles(
            byte[] bgra,
            int w,
            int h,
            int contentLeft,
            int contentTop,
            int contentRight,
            int contentBottom,
            float brightness
    ) {
        // Top bar
        if (contentTop > 0) {
            fillSidebarRect(bgra, w, h, 0, 0, w, contentTop, contentLeft, contentTop, contentRight, contentBottom, brightness);
        }
        // Bottom bar
        if (contentBottom < h - 1) {
            fillSidebarRect(bgra, w, h, 0, contentBottom + 1, w, h, contentLeft, contentTop, contentRight, contentBottom, brightness);
        }
        // Left bar (excluding top/bottom corners already filled)
        if (contentLeft > 0) {
            fillSidebarRect(bgra, w, h, 0, contentTop, contentLeft, contentBottom + 1, contentLeft, contentTop, contentRight, contentBottom, brightness);
        }
        // Right bar (excluding top/bottom corners already filled)
        if (contentRight < w - 1) {
            fillSidebarRect(bgra, w, h, contentRight + 1, contentTop, w, contentBottom + 1, contentLeft, contentTop, contentRight, contentBottom, brightness);
        }
    }

    private void fillSidebarRect(
            byte[] bgra,
            int w,
            int h,
            int x0,
            int y0,
            int x1,
            int y1,
            int contentLeft,
            int contentTop,
            int contentRight,
            int contentBottom,
            float brightness
    ) {
        float scaleY = (float) SIDEBAR_H / h;

        for (int y = y0; y < y1; y++) {
            float fy = (y + 0.5f) * scaleY - 0.5f;
            int gy0;
            float ty;
            if (fy <= 0.0f) {
                gy0 = 0;
                ty = 0.0f;
            } else if (fy >= SIDEBAR_H - 1) {
                gy0 = SIDEBAR_H - 1;
                ty = 0.0f;
            } else {
                gy0 = (int) fy;
                ty = fy - gy0;
            }
            int gy1 = Math.min(SIDEBAR_H - 1, gy0 + 1);
            float ity = 1.0f - ty;

            int dy = (y < contentTop) ? (contentTop - y) : (y > contentBottom ? (y - contentBottom) : 0);
            int rowBase = y * w;
            int gRow0 = gy0 * SIDEBAR_W;
            int gRow1 = gy1 * SIDEBAR_W;

            for (int x = x0; x < x1; x++) {
                int gx0 = xGrid0[x];
                int gx1 = xGrid1[x];
                float tx = xFrac[x];
                float itx = 1.0f - tx;

                float w00 = itx * ity;
                float w10 = tx * ity;
                float w01 = itx * ty;
                float w11 = tx * ty;

                int i00 = gRow0 + gx0;
                int i10 = gRow0 + gx1;
                int i01 = gRow1 + gx0;
                int i11 = gRow1 + gx1;

                float r = sideSmoothR[i00] * w00 + sideSmoothR[i10] * w10 + sideSmoothR[i01] * w01 + sideSmoothR[i11] * w11;
                float g = sideSmoothG[i00] * w00 + sideSmoothG[i10] * w10 + sideSmoothG[i01] * w01 + sideSmoothG[i11] * w11;
                float b = sideSmoothB[i00] * w00 + sideSmoothB[i10] * w10 + sideSmoothB[i01] * w01 + sideSmoothB[i11] * w11;

                int dx = (x < contentLeft) ? (contentLeft - x) : (x > contentRight ? (x - contentRight) : 0);
                int dist = (dx == 0) ? dy : (dy == 0 ? dx : (dx > dy ? dx : dy));
                float feather = (dist < 13) ? FEATHER_LUT[dist] : 1.0f;

                float scale = brightness * feather;
                int idx = (rowBase + x) * 4;
                int bOut = (int) (b * scale + 0.5f);
                int gOut = (int) (g * scale + 0.5f);
                int rOut = (int) (r * scale + 0.5f);
                bgra[idx] = (byte) (bOut > 255 ? 255 : (bOut < 0 ? 0 : bOut));
                bgra[idx + 1] = (byte) (gOut > 255 ? 255 : (gOut < 0 ? 0 : gOut));
                bgra[idx + 2] = (byte) (rOut > 255 ? 255 : (rOut < 0 ? 0 : rOut));
            }
        }
    }

    private void generateOuterGlow(
            byte[] bgra,
            int w,
            int h,
            int contentLeft,
            int contentTop,
            int contentRight,
            int contentBottom,
            float intensity,
            float spreadX,
            float spreadY,
            int[] outAmbientAbgr
    ) {
        int contentW = Math.max(1, contentRight - contentLeft + 1);
        int contentH = Math.max(1, contentBottom - contentTop + 1);
        float spanX = 1.0f + 2.0f * spreadX;
        float spanY = 1.0f + 2.0f * spreadY;

        for (int gy = 0; gy < AMBIENT_H; gy++) {
            float sy = -spreadY + ((gy + 0.5f) / AMBIENT_H) * spanY;
            float vClamped = clamp01(sy);
            int gRow = gy * AMBIENT_W;

            for (int gx = 0; gx < AMBIENT_W; gx++) {
                float sx = -spreadX + ((gx + 0.5f) / AMBIENT_W) * spanX;
                float uClamped = clamp01(sx);

                float uMin, uMax, vMin, vMax;
                if (sx < 0.0f || uClamped <= EDGE_BAND) {
                    uMin = 0.01f;
                    uMax = EDGE_BAND;
                } else if (sx > 1.0f || uClamped >= 1.0f - EDGE_BAND) {
                    uMin = 1.0f - EDGE_BAND;
                    uMax = 0.99f;
                } else {
                    uMin = uClamped;
                    uMax = uClamped;
                }

                if (sy < 0.0f || vClamped <= EDGE_BAND) {
                    vMin = 0.01f;
                    vMax = EDGE_BAND;
                } else if (sy > 1.0f || vClamped >= 1.0f - EDGE_BAND) {
                    vMin = 1.0f - EDGE_BAND;
                    vMax = 0.99f;
                } else {
                    vMin = vClamped;
                    vMax = vClamped;
                }

                // If cell is inside deep center (>14% away from all edges), project to nearest edge band
                // so the blur pass never leaks center-screen colors into the outer glow.
                if (uMin == uMax && vMin == vMax) {
                    float distU = Math.min(uClamped, 1.0f - uClamped);
                    float distV = Math.min(vClamped, 1.0f - vClamped);
                    if (distU < distV) {
                        if (uClamped < 0.5f) {
                            uMin = 0.01f;
                            uMax = EDGE_BAND;
                        } else {
                            uMin = 1.0f - EDGE_BAND;
                            uMax = 0.99f;
                        }
                    } else {
                        if (vClamped < 0.5f) {
                            vMin = 0.01f;
                            vMax = EDGE_BAND;
                        } else {
                            vMin = 1.0f - EDGE_BAND;
                            vMax = 0.99f;
                        }
                    }
                }

                float u0 = uMin + 0.25f * (uMax - uMin);
                float u1 = uMin + 0.75f * (uMax - uMin);
                float v0 = vMin + 0.25f * (vMax - vMin);
                float v1 = vMin + 0.75f * (vMax - vMin);

                int px0 = clampInt(contentLeft + Math.round(u0 * (contentW - 1)), contentLeft, contentRight);
                int px1 = clampInt(contentLeft + Math.round(u1 * (contentW - 1)), contentLeft, contentRight);
                int py0 = clampInt(contentTop + Math.round(v0 * (contentH - 1)), contentTop, contentBottom);
                int py1 = clampInt(contentTop + Math.round(v1 * (contentH - 1)), contentTop, contentBottom);

                int idx00 = (py0 * w + px0) * 4;
                int idx10 = (py0 * w + px1) * 4;
                int idx01 = (py1 * w + px0) * 4;
                int idx11 = (py1 * w + px1) * 4;

                float sumB = (bgra[idx00] & 0xFF) + (bgra[idx10] & 0xFF) + (bgra[idx01] & 0xFF) + (bgra[idx11] & 0xFF);
                float sumG = (bgra[idx00 + 1] & 0xFF) + (bgra[idx10 + 1] & 0xFF) + (bgra[idx01 + 1] & 0xFF) + (bgra[idx11 + 1] & 0xFF);
                float sumR = (bgra[idx00 + 2] & 0xFF) + (bgra[idx10 + 2] & 0xFF) + (bgra[idx01 + 2] & 0xFF) + (bgra[idx11 + 2] & 0xFF);

                int gi = gRow + gx;
                glowR[gi] = sumR * 0.25f;
                glowG[gi] = sumG * 0.25f;
                glowB[gi] = sumB * 0.25f;
            }
        }

        // 2-pass separable box blur (radius = 6)
        boxBlur2Pass(glowR, glowG, glowB, glowTmpR, glowTmpG, glowTmpB, AMBIENT_W, AMBIENT_H, GLOW_BLUR_RADIUS);

        // Saturation boost (1.12x) + temporal EMA (alpha = 0.22f)
        int len = AMBIENT_W * AMBIENT_H;
        for (int i = 0; i < len; i++) {
            float r = glowR[i];
            float g = glowG[i];
            float b = glowB[i];
            float lum = 0.2126f * r + 0.7152f * g + 0.0722f * b;
            r = clamp255f(lum + (r - lum) * 1.12f);
            g = clamp255f(lum + (g - lum) * 1.12f);
            b = clamp255f(lum + (b - lum) * 1.12f);

            if (!glowEmaInit) {
                glowSmoothR[i] = r;
                glowSmoothG[i] = g;
                glowSmoothB[i] = b;
            } else {
                glowSmoothR[i] += TEMPORAL_ALPHA * (r - glowSmoothR[i]);
                glowSmoothG[i] += TEMPORAL_ALPHA * (g - glowSmoothG[i]);
                glowSmoothB[i] += TEMPORAL_ALPHA * (b - glowSmoothB[i]);
            }
        }
        glowEmaInit = true;

        // Radial falloff + black suppression + IGN debanding + ABGR packing
        for (int gy = 0; gy < AMBIENT_H; gy++) {
            float sy = -spreadY + ((gy + 0.5f) / AMBIENT_H) * spanY;
            float dy = Math.max(0.0f, Math.max(-sy, sy - 1.0f)) / spreadY;
            float dySq = dy * dy;
            int gRow = gy * AMBIENT_W;

            for (int gx = 0; gx < AMBIENT_W; gx++) {
                float sx = -spreadX + ((gx + 0.5f) / AMBIENT_W) * spanX;
                float dx = Math.max(0.0f, Math.max(-sx, sx - 1.0f)) / spreadX;
                float dSq = dx * dx + dySq;

                int gi = gRow + gx;
                float sr = glowSmoothR[gi];
                float sg = glowSmoothG[gi];
                float sb = glowSmoothB[gi];

                float alpha01 = 0.0f;
                if (dSq < 1.0f) {
                    float d = (float) Math.sqrt(dSq);
                    float inv = 1.0f - d;
                    float falloff = inv * inv * (1.0f - 0.15f * d);
                    float maxChan = Math.max(sr, Math.max(sg, sb));
                    float lumFactor = Math.min(1.0f, maxChan / 28.0f);
                    alpha01 = falloff * intensity * 0.88f * lumFactor;
                }

                // Deterministic Interleaved Gradient Noise (±1.5f / 255f)
                float dot = 0.06711056f * gx + 0.00583715f * gy;
                float frac = dot - (int) dot;
                float p = 52.9829189f * frac;
                float ign = p - (int) p;
                float dither = (ign - 0.5f) * 3.0f; // [-1.5, +1.5] in 0..255 units

                int rOut = clamp255(Math.round(sr + dither));
                int gOut = clamp255(Math.round(sg + dither));
                int bOut = clamp255(Math.round(sb + dither));
                int aOut = (alpha01 <= 0.0f) ? 0 : clamp255(Math.round(alpha01 * 255.0f + dither));

                outAmbientAbgr[gi] = (aOut << 24) | (bOut << 16) | (gOut << 8) | rOut;
            }
        }
    }

    private static void boxBlur2Pass(
            float[] r, float[] g, float[] b,
            float[] tmpR, float[] tmpG, float[] tmpB,
            int w, int h, int radius
    ) {
        for (int pass = 0; pass < 2; pass++) {
            boxBlurH(r, g, b, tmpR, tmpG, tmpB, w, h, radius);
            boxBlurV(tmpR, tmpG, tmpB, r, g, b, w, h, radius);
        }
    }

    private static void boxBlurH(
            float[] srcR, float[] srcG, float[] srcB,
            float[] dstR, float[] dstG, float[] dstB,
            int w, int h, int radius
    ) {
        float invWindow = 1.0f / (2 * radius + 1);
        for (int y = 0; y < h; y++) {
            int rowBase = y * w;
            float sumR = 0.0f;
            float sumG = 0.0f;
            float sumB = 0.0f;

            for (int k = -radius; k <= radius; k++) {
                int idx = rowBase + clampInt(k, 0, w - 1);
                sumR += srcR[idx];
                sumG += srcG[idx];
                sumB += srcB[idx];
            }

            for (int x = 0; x < w; x++) {
                int dstIdx = rowBase + x;
                dstR[dstIdx] = sumR * invWindow;
                dstG[dstIdx] = sumG * invWindow;
                dstB[dstIdx] = sumB * invWindow;

                int addIdx = rowBase + Math.min(w - 1, x + radius + 1);
                int subIdx = rowBase + Math.max(0, x - radius);
                sumR += srcR[addIdx] - srcR[subIdx];
                sumG += srcG[addIdx] - srcG[subIdx];
                sumB += srcB[addIdx] - srcB[subIdx];
            }
        }
    }

    private static void boxBlurV(
            float[] srcR, float[] srcG, float[] srcB,
            float[] dstR, float[] dstG, float[] dstB,
            int w, int h, int radius
    ) {
        float invWindow = 1.0f / (2 * radius + 1);
        for (int x = 0; x < w; x++) {
            float sumR = 0.0f;
            float sumG = 0.0f;
            float sumB = 0.0f;

            for (int k = -radius; k <= radius; k++) {
                int idx = clampInt(k, 0, h - 1) * w + x;
                sumR += srcR[idx];
                sumG += srcG[idx];
                sumB += srcB[idx];
            }

            for (int y = 0; y < h; y++) {
                int dstIdx = y * w + x;
                dstR[dstIdx] = sumR * invWindow;
                dstG[dstIdx] = sumG * invWindow;
                dstB[dstIdx] = sumB * invWindow;

                int addIdx = Math.min(h - 1, y + radius + 1) * w + x;
                int subIdx = Math.max(0, y - radius) * w + x;
                sumR += srcR[addIdx] - srcR[subIdx];
                sumG += srcG[addIdx] - srcG[subIdx];
                sumB += srcB[addIdx] - srcB[subIdx];
            }
        }
    }

    private static float clamp01(float v) {
        return v < 0.0f ? 0.0f : (v > 1.0f ? 1.0f : v);
    }

    private static float clamp255f(float v) {
        return v < 0.0f ? 0.0f : (v > 255.0f ? 255.0f : v);
    }

    private static int clamp255(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }

    private static int clampInt(int v, int min, int max) {
        return v < min ? min : (v > max ? max : v);
    }

    private void captureDownsampleDirect(IntBuffer srcInts, int w, int h) {
        int base = srcInts.position();
        for (int gy = 0; gy < CACHE_H; gy++) {
            int sy = Math.min(h - 1, (int) (((gy + 0.5f) / CACHE_H) * h));
            int sRow = base + sy * w;
            int dRow = gy * CACHE_W;
            for (int gx = 0; gx < CACHE_W; gx++) {
                int sx = Math.min(w - 1, (int) (((gx + 0.5f) / CACHE_W) * w));
                cachedDownsampleBgra[dRow + gx] = srcInts.get(sRow + sx);
            }
        }
        hasCachedDownsample = true;
    }

    private void detectContentBoundsDirect(IntBuffer srcInts, int w, int h) {
        int base = srcInts.position();
        int maxX = w - 1;
        int maxY = h - 1;
        int hScans = Math.min(16, h);
        int vScans = Math.min(16, w);
        int stepX = Math.max(1, w / 160);
        int stepY = Math.max(1, h / 160);

        int detectedLeft = -1;
        for (int x = 0; x < w; x += stepX) {
            if (columnHasContentDirect(srcInts, base, w, h, x, hScans)) {
                int exact = x;
                int backLimit = Math.max(0, x - stepX + 1);
                while (exact > backLimit && columnHasContentDirect(srcInts, base, w, h, exact - 1, hScans)) {
                    exact--;
                }
                detectedLeft = exact;
                break;
            }
        }

        int detectedRight = -1;
        if (detectedLeft >= 0) {
            for (int x = maxX; x >= detectedLeft; x -= stepX) {
                if (columnHasContentDirect(srcInts, base, w, h, x, hScans)) {
                    int exact = x;
                    int fwdLimit = Math.min(maxX, x + stepX - 1);
                    while (exact < fwdLimit && columnHasContentDirect(srcInts, base, w, h, exact + 1, hScans)) {
                        exact++;
                    }
                    detectedRight = exact;
                    break;
                }
            }
        }

        int detectedTop = -1;
        for (int y = 0; y < h; y += stepY) {
            if (rowHasContentDirect(srcInts, base, w, y, vScans)) {
                int exact = y;
                int backLimit = Math.max(0, y - stepY + 1);
                while (exact > backLimit && rowHasContentDirect(srcInts, base, w, exact - 1, vScans)) {
                    exact--;
                }
                detectedTop = exact;
                break;
            }
        }

        int detectedBottom = -1;
        if (detectedTop >= 0) {
            for (int y = maxY; y >= detectedTop; y -= stepY) {
                if (rowHasContentDirect(srcInts, base, w, y, vScans)) {
                    int exact = y;
                    int fwdLimit = Math.min(maxY, y + stepY - 1);
                    while (exact < fwdLimit && rowHasContentDirect(srcInts, base, w, exact + 1, vScans)) {
                        exact++;
                    }
                    detectedBottom = exact;
                    break;
                }
            }
        }

        boolean hasContent = detectedLeft >= 0 && detectedRight >= detectedLeft
                && detectedTop >= 0 && detectedBottom >= detectedTop;

        int minW = Math.max(1, Math.round(w * 0.20f));
        int minH = Math.max(1, Math.round(h * 0.20f));

        if (!hasContent) {
            detectedLeft = 0;
            detectedRight = maxX;
            detectedTop = 0;
            detectedBottom = maxY;
        } else {
            if (detectedRight - detectedLeft + 1 < minW) {
                int center = (detectedLeft + detectedRight) / 2;
                detectedLeft = clampInt(center - minW / 2, 0, Math.max(0, w - minW));
                detectedRight = Math.min(maxX, detectedLeft + minW - 1);
            }
            if (detectedBottom - detectedTop + 1 < minH) {
                int center = (detectedTop + detectedBottom) / 2;
                detectedTop = clampInt(center - minH / 2, 0, Math.max(0, h - minH));
                detectedBottom = Math.min(maxY, detectedTop + minH - 1);
            }
        }

        float denomX = Math.max(1.0f, maxX);
        float denomY = Math.max(1.0f, maxY);
        float lNorm = detectedLeft / denomX;
        float rNorm = detectedRight / denomX;
        float tNorm = detectedTop / denomY;
        float bNorm = detectedBottom / denomY;

        if (!boundsInit || (!hadContentEver && hasContent)) {
            smoothLeftNorm = lNorm;
            smoothRightNorm = rNorm;
            smoothTopNorm = tNorm;
            smoothBottomNorm = bNorm;
            boundsInit = true;
            if (hasContent) {
                hadContentEver = true;
            }
        } else if (hasContent) {
            smoothLeftNorm += BOUNDS_EMA_ALPHA * (lNorm - smoothLeftNorm);
            smoothRightNorm += BOUNDS_EMA_ALPHA * (rNorm - smoothRightNorm);
            smoothTopNorm += BOUNDS_EMA_ALPHA * (tNorm - smoothTopNorm);
            smoothBottomNorm += BOUNDS_EMA_ALPHA * (bNorm - smoothBottomNorm);
        }

        int outL = clampInt(Math.round(smoothLeftNorm * denomX), 0, maxX);
        int outR = clampInt(Math.round(smoothRightNorm * denomX), outL, maxX);
        int outT = clampInt(Math.round(smoothTopNorm * denomY), 0, maxY);
        int outB = clampInt(Math.round(smoothBottomNorm * denomY), outT, maxY);

        if (outR - outL + 1 < minW) {
            int center = (outL + outR) / 2;
            outL = clampInt(center - minW / 2, 0, Math.max(0, w - minW));
            outR = Math.min(maxX, outL + minW - 1);
        }
        if (outB - outT + 1 < minH) {
            int center = (outT + outB) / 2;
            outT = clampInt(center - minH / 2, 0, Math.max(0, h - minH));
            outB = Math.min(maxY, outT + minH - 1);
        }

        lastContentLeft = outL;
        lastContentTop = outT;
        lastContentRight = outR;
        lastContentBottom = outB;
        lastFrameW = w;
        lastFrameH = h;
    }

    private static boolean columnHasContentDirect(IntBuffer srcInts, int base, int w, int h, int x, int scanCount) {
        for (int k = 0; k < scanCount; k++) {
            int y = Math.min(h - 1, (int) (((k + 0.5f) * h) / scanCount));
            int p = srcInts.get(base + y * w + x);
            int b = p & 0xFF;
            int g = (p >>> 8) & 0xFF;
            int r = (p >>> 16) & 0xFF;
            if (r > BLACK_BAR_THRESHOLD || g > BLACK_BAR_THRESHOLD || b > BLACK_BAR_THRESHOLD) {
                return true;
            }
        }
        return false;
    }

    private static boolean rowHasContentDirect(IntBuffer srcInts, int base, int w, int y, int scanCount) {
        int rowOffset = base + y * w;
        for (int k = 0; k < scanCount; k++) {
            int x = Math.min(w - 1, (int) (((k + 0.5f) * w) / scanCount));
            int p = srcInts.get(rowOffset + x);
            int b = p & 0xFF;
            int g = (p >>> 8) & 0xFF;
            int r = (p >>> 16) & 0xFF;
            if (r > BLACK_BAR_THRESHOLD || g > BLACK_BAR_THRESHOLD || b > BLACK_BAR_THRESHOLD) {
                return true;
            }
        }
        return false;
    }

    private void applySidebarBlurDirect(
            IntBuffer srcBgraInts,
            IntBuffer dstAbgrInts,
            int w,
            int h,
            int patchX,
            int patchY,
            int patchW,
            int patchH,
            int contentLeft,
            int contentTop,
            int contentRight,
            int contentBottom,
            float intensity
    ) {
        int base = srcBgraInts.position();
        int contentW = Math.max(1, contentRight - contentLeft + 1);
        int contentH = Math.max(1, contentBottom - contentTop + 1);

        for (int gy = 0; gy < SIDEBAR_H; gy++) {
            int sy = clampInt(contentTop + (int) (((gy + 0.5f) / SIDEBAR_H) * contentH), contentTop, contentBottom);
            int rowBase = base + sy * w;
            int gRow = gy * SIDEBAR_W;
            for (int gx = 0; gx < SIDEBAR_W; gx++) {
                int sx = clampInt(contentLeft + (int) (((gx + 0.5f) / SIDEBAR_W) * contentW), contentLeft, contentRight);
                int p = srcBgraInts.get(rowBase + sx);
                int gi = gRow + gx;
                sideB[gi] = p & 0xFF;
                sideG[gi] = (p >>> 8) & 0xFF;
                sideR[gi] = (p >>> 16) & 0xFF;
            }
        }

        boxBlur2Pass(sideR, sideG, sideB, sideTmpR, sideTmpG, sideTmpB, SIDEBAR_W, SIDEBAR_H, SIDEBAR_BLUR_RADIUS);

        int len = SIDEBAR_W * SIDEBAR_H;
        if (!sideEmaInit) {
            System.arraycopy(sideR, 0, sideSmoothR, 0, len);
            System.arraycopy(sideG, 0, sideSmoothG, 0, len);
            System.arraycopy(sideB, 0, sideSmoothB, 0, len);
            sideEmaInit = true;
        } else {
            for (int i = 0; i < len; i++) {
                sideSmoothR[i] += TEMPORAL_ALPHA * (sideR[i] - sideSmoothR[i]);
                sideSmoothG[i] += TEMPORAL_ALPHA * (sideG[i] - sideSmoothG[i]);
                sideSmoothB[i] += TEMPORAL_ALPHA * (sideB[i] - sideSmoothB[i]);
            }
        }

        if (dstAbgrInts != null && patchW > 0 && patchH > 0) {
            ensureXGrid(w);
            float brightness = 0.55f * (0.4f + 0.6f * intensity);
            fillSidebarRectanglesDirect(
                    dstAbgrInts, w, h,
                    patchX, patchY, patchW, patchH,
                    contentLeft, contentTop, contentRight, contentBottom,
                    brightness
            );
        }
    }

    private void fillSidebarRectanglesDirect(
            IntBuffer dstAbgrInts,
            int w,
            int h,
            int patchX,
            int patchY,
            int patchW,
            int patchH,
            int contentLeft,
            int contentTop,
            int contentRight,
            int contentBottom,
            float brightness
    ) {
        if (contentTop > 0) {
            fillSidebarRectDirect(dstAbgrInts, w, h, patchX, patchY, patchW, patchH, 0, 0, w, contentTop, contentLeft, contentTop, contentRight, contentBottom, brightness);
        }
        if (contentBottom < h - 1) {
            fillSidebarRectDirect(dstAbgrInts, w, h, patchX, patchY, patchW, patchH, 0, contentBottom + 1, w, h, contentLeft, contentTop, contentRight, contentBottom, brightness);
        }
        if (contentLeft > 0) {
            fillSidebarRectDirect(dstAbgrInts, w, h, patchX, patchY, patchW, patchH, 0, contentTop, contentLeft, contentBottom + 1, contentLeft, contentTop, contentRight, contentBottom, brightness);
        }
        if (contentRight < w - 1) {
            fillSidebarRectDirect(dstAbgrInts, w, h, patchX, patchY, patchW, patchH, contentRight + 1, contentTop, w, contentBottom + 1, contentLeft, contentTop, contentRight, contentBottom, brightness);
        }
    }

    private void fillSidebarRectDirect(
            IntBuffer dstAbgrInts,
            int w,
            int h,
            int patchX,
            int patchY,
            int patchW,
            int patchH,
            int rx0,
            int ry0,
            int rx1,
            int ry1,
            int contentLeft,
            int contentTop,
            int contentRight,
            int contentBottom,
            float brightness
    ) {
        int x0 = Math.max(rx0, patchX);
        int y0 = Math.max(ry0, patchY);
        int x1 = Math.min(rx1, patchX + patchW);
        int y1 = Math.min(ry1, patchY + patchH);
        if (x0 >= x1 || y0 >= y1) {
            return;
        }

        int dstBase = dstAbgrInts.position();
        float scaleY = (float) SIDEBAR_H / h;

        for (int y = y0; y < y1; y++) {
            float fy = (y + 0.5f) * scaleY - 0.5f;
            int gy0;
            float ty;
            if (fy <= 0.0f) {
                gy0 = 0;
                ty = 0.0f;
            } else if (fy >= SIDEBAR_H - 1) {
                gy0 = SIDEBAR_H - 1;
                ty = 0.0f;
            } else {
                gy0 = (int) fy;
                ty = fy - gy0;
            }
            int gy1 = Math.min(SIDEBAR_H - 1, gy0 + 1);
            float ity = 1.0f - ty;

            int dy = (y < contentTop) ? (contentTop - y) : (y > contentBottom ? (y - contentBottom) : 0);
            int dstRowBase = dstBase + (y - patchY) * patchW - patchX;
            int gRow0 = gy0 * SIDEBAR_W;
            int gRow1 = gy1 * SIDEBAR_W;

            for (int x = x0; x < x1; x++) {
                int gx0 = xGrid0[x];
                int gx1 = xGrid1[x];
                float tx = xFrac[x];
                float itx = 1.0f - tx;

                float w00 = itx * ity;
                float w10 = tx * ity;
                float w01 = itx * ty;
                float w11 = tx * ty;

                int i00 = gRow0 + gx0;
                int i10 = gRow0 + gx1;
                int i01 = gRow1 + gx0;
                int i11 = gRow1 + gx1;

                float r = sideSmoothR[i00] * w00 + sideSmoothR[i10] * w10 + sideSmoothR[i01] * w01 + sideSmoothR[i11] * w11;
                float g = sideSmoothG[i00] * w00 + sideSmoothG[i10] * w10 + sideSmoothG[i01] * w01 + sideSmoothG[i11] * w11;
                float b = sideSmoothB[i00] * w00 + sideSmoothB[i10] * w10 + sideSmoothB[i01] * w01 + sideSmoothB[i11] * w11;

                int dx = (x < contentLeft) ? (contentLeft - x) : (x > contentRight ? (x - contentRight) : 0);
                int dist = (dx == 0) ? dy : (dy == 0 ? dx : (dx > dy ? dx : dy));
                float feather = (dist < 13) ? FEATHER_LUT[dist] : 1.0f;

                float scale = brightness * feather;
                int bOut = clamp255((int) (b * scale + 0.5f));
                int gOut = clamp255((int) (g * scale + 0.5f));
                int rOut = clamp255((int) (r * scale + 0.5f));
                dstAbgrInts.put(dstRowBase + x, 0xFF000000 | (bOut << 16) | (gOut << 8) | rOut);
            }
        }
    }

    private void generateOuterGlowDirect(
            IntBuffer srcBgraInts,
            int w,
            int h,
            int contentLeft,
            int contentTop,
            int contentRight,
            int contentBottom,
            float intensity,
            float spreadX,
            float spreadY,
            int[] outAmbientAbgr
    ) {
        int base = srcBgraInts.position();
        int contentW = Math.max(1, contentRight - contentLeft + 1);
        int contentH = Math.max(1, contentBottom - contentTop + 1);
        float spanX = 1.0f + 2.0f * spreadX;
        float spanY = 1.0f + 2.0f * spreadY;

        for (int gy = 0; gy < AMBIENT_H; gy++) {
            float sy = -spreadY + ((gy + 0.5f) / AMBIENT_H) * spanY;
            float vClamped = clamp01(sy);
            int gRow = gy * AMBIENT_W;

            for (int gx = 0; gx < AMBIENT_W; gx++) {
                float sx = -spreadX + ((gx + 0.5f) / AMBIENT_W) * spanX;
                float uClamped = clamp01(sx);

                float uMin, uMax, vMin, vMax;
                if (sx < 0.0f || uClamped <= EDGE_BAND) {
                    uMin = 0.01f;
                    uMax = EDGE_BAND;
                } else if (sx > 1.0f || uClamped >= 1.0f - EDGE_BAND) {
                    uMin = 1.0f - EDGE_BAND;
                    uMax = 0.99f;
                } else {
                    uMin = uClamped;
                    uMax = uClamped;
                }

                if (sy < 0.0f || vClamped <= EDGE_BAND) {
                    vMin = 0.01f;
                    vMax = EDGE_BAND;
                } else if (sy > 1.0f || vClamped >= 1.0f - EDGE_BAND) {
                    vMin = 1.0f - EDGE_BAND;
                    vMax = 0.99f;
                } else {
                    vMin = vClamped;
                    vMax = vClamped;
                }

                if (uMin == uMax && vMin == vMax) {
                    float distU = Math.min(uClamped, 1.0f - uClamped);
                    float distV = Math.min(vClamped, 1.0f - vClamped);
                    if (distU < distV) {
                        if (uClamped < 0.5f) {
                            uMin = 0.01f;
                            uMax = EDGE_BAND;
                        } else {
                            uMin = 1.0f - EDGE_BAND;
                            uMax = 0.99f;
                        }
                    } else {
                        if (vClamped < 0.5f) {
                            vMin = 0.01f;
                            vMax = EDGE_BAND;
                        } else {
                            vMin = 1.0f - EDGE_BAND;
                            vMax = 0.99f;
                        }
                    }
                }

                float u0 = uMin + 0.25f * (uMax - uMin);
                float u1 = uMin + 0.75f * (uMax - uMin);
                float v0 = vMin + 0.25f * (vMax - vMin);
                float v1 = vMin + 0.75f * (vMax - vMin);

                int px0 = clampInt(contentLeft + Math.round(u0 * (contentW - 1)), contentLeft, contentRight);
                int px1 = clampInt(contentLeft + Math.round(u1 * (contentW - 1)), contentLeft, contentRight);
                int py0 = clampInt(contentTop + Math.round(v0 * (contentH - 1)), contentTop, contentBottom);
                int py1 = clampInt(contentTop + Math.round(v1 * (contentH - 1)), contentTop, contentBottom);

                int p00 = srcBgraInts.get(base + py0 * w + px0);
                int p10 = srcBgraInts.get(base + py0 * w + px1);
                int p01 = srcBgraInts.get(base + py1 * w + px0);
                int p11 = srcBgraInts.get(base + py1 * w + px1);

                float sumB = (p00 & 0xFF) + (p10 & 0xFF) + (p01 & 0xFF) + (p11 & 0xFF);
                float sumG = ((p00 >>> 8) & 0xFF) + ((p10 >>> 8) & 0xFF) + ((p01 >>> 8) & 0xFF) + ((p11 >>> 8) & 0xFF);
                float sumR = ((p00 >>> 16) & 0xFF) + ((p10 >>> 16) & 0xFF) + ((p01 >>> 16) & 0xFF) + ((p11 >>> 16) & 0xFF);

                int gi = gRow + gx;
                glowR[gi] = sumR * 0.25f;
                glowG[gi] = sumG * 0.25f;
                glowB[gi] = sumB * 0.25f;
            }
        }

        boxBlur2Pass(glowR, glowG, glowB, glowTmpR, glowTmpG, glowTmpB, AMBIENT_W, AMBIENT_H, GLOW_BLUR_RADIUS);

        int len = AMBIENT_W * AMBIENT_H;
        for (int i = 0; i < len; i++) {
            float r = glowR[i];
            float g = glowG[i];
            float b = glowB[i];
            float lum = 0.2126f * r + 0.7152f * g + 0.0722f * b;
            r = clamp255f(lum + (r - lum) * 1.12f);
            g = clamp255f(lum + (g - lum) * 1.12f);
            b = clamp255f(lum + (b - lum) * 1.12f);

            if (!glowEmaInit) {
                glowSmoothR[i] = r;
                glowSmoothG[i] = g;
                glowSmoothB[i] = b;
            } else {
                glowSmoothR[i] += TEMPORAL_ALPHA * (r - glowSmoothR[i]);
                glowSmoothG[i] += TEMPORAL_ALPHA * (g - glowSmoothG[i]);
                glowSmoothB[i] += TEMPORAL_ALPHA * (b - glowSmoothB[i]);
            }
        }
        glowEmaInit = true;

        for (int gy = 0; gy < AMBIENT_H; gy++) {
            float sy = -spreadY + ((gy + 0.5f) / AMBIENT_H) * spanY;
            float dy = Math.max(0.0f, Math.max(-sy, sy - 1.0f)) / spreadY;
            float dySq = dy * dy;
            int gRow = gy * AMBIENT_W;

            for (int gx = 0; gx < AMBIENT_W; gx++) {
                float sx = -spreadX + ((gx + 0.5f) / AMBIENT_W) * spanX;
                float dx = Math.max(0.0f, Math.max(-sx, sx - 1.0f)) / spreadX;
                float dSq = dx * dx + dySq;

                int gi = gRow + gx;
                float sr = glowSmoothR[gi];
                float sg = glowSmoothG[gi];
                float sb = glowSmoothB[gi];

                float alpha01 = 0.0f;
                if (dSq < 1.0f) {
                    float d = (float) Math.sqrt(dSq);
                    float inv = 1.0f - d;
                    float falloff = inv * inv * (1.0f - 0.15f * d);
                    float maxChan = Math.max(sr, Math.max(sg, sb));
                    float lumFactor = Math.min(1.0f, maxChan / 28.0f);
                    alpha01 = falloff * intensity * 0.88f * lumFactor;
                }

                float dot = 0.06711056f * gx + 0.00583715f * gy;
                float frac = dot - (int) dot;
                float p = 52.9829189f * frac;
                float ign = p - (int) p;
                float dither = (ign - 0.5f) * 3.0f;

                int rOut = clamp255(Math.round(sr + dither));
                int gOut = clamp255(Math.round(sg + dither));
                int bOut = clamp255(Math.round(sb + dither));
                int aOut = (alpha01 <= 0.0f) ? 0 : clamp255(Math.round(alpha01 * 255.0f + dither));

                outAmbientAbgr[gi] = (aOut << 24) | (bOut << 16) | (gOut << 8) | rOut;
            }
        }
    }

}
