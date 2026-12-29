package com.cinemamod.fabric;

import com.cinemamod.fabric.cef.AmbientGlowProcessor;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class AmbientGlowConcurrencyTest {

    private static IntBuffer allocateDirectInts(int count) {
        return ByteBuffer.allocateDirect(count * 4)
                .order(ByteOrder.LITTLE_ENDIAN)
                .asIntBuffer();
    }

    private static int packBgra(int r, int g, int b, int a) {
        return ((a & 0xFF) << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    private static void fillVertical9x16Bgra(IntBuffer buf, int w, int h, int contentLeft, int contentRight, int bgraColor) {
        for (int y = 0; y < h; y++) {
            int row = y * w;
            for (int x = 0; x < w; x++) {
                int pixel = (x >= contentLeft && x <= contentRight) ? bgraColor : 0xFF000000;
                buf.put(row + x, pixel);
            }
        }
    }

    private static void assertFloatArrayFiniteInRange(float[] arr, float min, float max, String name) {
        for (int i = 0; i < arr.length; i++) {
            float v = arr[i];
            assertFalse(Float.isNaN(v), name + "[" + i + "] must not be NaN");
            assertFalse(Float.isInfinite(v), name + "[" + i + "] must not be Infinite");
            assertTrue(v >= min && v <= max, name + "[" + i + "] out of range [" + min + "," + max + "]: " + v);
        }
    }

    @Test
    void testConcurrentStressAcrossFourThreadsZeroExceptionsAndNoNaN() throws Exception {
        final AmbientGlowProcessor processor = new AmbientGlowProcessor();
        final int w = 160;
        final int h = 90;
        final int threads = 4;
        final int iterations = 250;

        CyclicBarrier startGate = new CyclicBarrier(threads);
        CountDownLatch doneLatch = new CountDownLatch(threads);
        AtomicReference<Throwable> firstError = new AtomicReference<>();

        List<Thread> workers = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            final int tid = t;
            Thread worker = new Thread(() -> {
                IntBuffer src = allocateDirectInts(w * h);
                IntBuffer dst = allocateDirectInts(w * h);
                int[] outGlow = new int[AmbientGlowProcessor.AMBIENT_W * AmbientGlowProcessor.AMBIENT_H];
                try {
                    startGate.await(5, TimeUnit.SECONDS);
                    for (int i = 0; i < iterations; i++) {
                        int r = (40 + (i * 7 + tid * 31) % 210);
                        int g = (30 + (i * 11 + tid * 17) % 210);
                        int b = (50 + (i * 13 + tid * 23) % 200);
                        fillVertical9x16Bgra(src, w, h, 54, 105, packBgra(r, g, b, 255));

                        if (tid == 0) {
                            processor.processFrameDirect(src, w, h, 0.75f, 0.45f, 0.45f, true, true, outGlow, dst, 0, 0, w, h);
                        } else if (tid == 1) {
                            processor.processFrameDirect(src, w, h, 0.60f, 0.35f, 0.50f, true, true, outGlow, null, 0, 0, 0, 0);
                        } else if (tid == 2) {
                            processor.applyCachedSidebarFillDirect(dst, w, h, 0, 0, w, h, 0.75f);
                            processor.recomputeGlowFromCache(0.80f, 0.45f, 0.45f, outGlow);
                        } else {
                            if (i % 40 == 0) {
                                processor.reset();
                            }
                            processor.processFrameDirect(src, w, h, 0.90f, 0.60f, 0.60f, true, true, outGlow, dst, 0, 0, 50, h);
                            processor.hasSidebarsToFill(w, h);
                            int[] bounds = processor.getLastContentBounds();
                            assertEquals(4, bounds.length);
                        }
                    }
                } catch (Throwable ex) {
                    firstError.compareAndSet(null, ex);
                } finally {
                    doneLatch.countDown();
                }
            }, "AmbientStress-" + tid);
            workers.add(worker);
            worker.start();
        }

        assertTrue(doneLatch.await(30, TimeUnit.SECONDS), "Concurrency test timed out");
        assertNull(firstError.get(), "Unexpected exception in concurrent stress: " + firstError.get());

        // Inspect internal float EMA buffers to verify 0 NaNs and 0 out-of-range values
        String[] arrayFields = {"sideSmoothR", "sideSmoothG", "sideSmoothB", "glowSmoothR", "glowSmoothG", "glowSmoothB"};
        for (String fieldName : arrayFields) {
            Field f = AmbientGlowProcessor.class.getDeclaredField(fieldName);
            f.setAccessible(true);
            float[] arr = (float[]) f.get(processor);
            assertFloatArrayFiniteInRange(arr, 0.0f, 255.0f, fieldName);
        }

        for (String normField : new String[]{"smoothLeftNorm", "smoothRightNorm", "smoothTopNorm", "smoothBottomNorm"}) {
            Field f = AmbientGlowProcessor.class.getDeclaredField(normField);
            f.setAccessible(true);
            float v = f.getFloat(processor);
            assertFalse(Float.isNaN(v), normField + " must not be NaN");
            assertTrue(v >= 0.0f && v <= 1.0f, normField + " out of [0,1]: " + v);
        }
    }

    @Test
    void testPartialFrameCacheAndSidebarFillFor9x16VerticalVideo() {
        AmbientGlowProcessor processor = new AmbientGlowProcessor();
        int w = 160;
        int h = 90;
        IntBuffer src = allocateDirectInts(w * h);
        // Active 9:16 region in the center [55..104], black pillarbox bars on left & right
        fillVertical9x16Bgra(src, w, h, 55, 104, packBgra(220, 90, 45, 255));

        int[] outGlow = new int[AmbientGlowProcessor.AMBIENT_W * AmbientGlowProcessor.AMBIENT_H];
        // Simulate !forceFull: dstAbgrInts == null, fillSidebars == true
        processor.processFrameDirect(src, w, h, 0.85f, 0.45f, 0.45f, true, true, outGlow, null, 0, 0, 0, 0);

        assertTrue(processor.hasSidebarsToFill(w, h),
                "hasSidebarsToFill must be true after !forceFull frame with 9:16 pillarboxes");
        assertTrue(processor.getLastContentLeft() >= 50);
        assertTrue(processor.getLastContentRight() <= 110);

        // Apply cached sidebar fill to a fresh black ABGR buffer
        IntBuffer dstAbgr = allocateDirectInts(w * h);
        for (int i = 0; i < w * h; i++) {
            dstAbgr.put(i, 0xFF000000);
        }

        boolean applied = processor.applyCachedSidebarFillDirect(dstAbgr, w, h, 0, 0, w, h, 0.85f);
        assertTrue(applied, "applyCachedSidebarFillDirect should return true and paint sidebars");

        int leftBarPixel = dstAbgr.get(45 * w + 10);
        int rightBarPixel = dstAbgr.get(45 * w + 150);
        int centerPixel = dstAbgr.get(45 * w + 80);

        assertNotEquals(0, leftBarPixel & 0x00FFFFFF, "Left sidebar pixel should receive non-black ambient blur");
        assertNotEquals(0, rightBarPixel & 0x00FFFFFF, "Right sidebar pixel should receive non-black ambient blur");
        assertEquals(0xFF000000, centerPixel, "Active center region must not be overwritten by sidebar fill");
    }
}
