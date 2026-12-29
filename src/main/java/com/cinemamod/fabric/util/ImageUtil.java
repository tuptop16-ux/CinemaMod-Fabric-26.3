package com.cinemamod.fabric.util;

import com.cinemamod.fabric.CinemaMod;
import com.cinemamod.fabric.block.render.RenderUtil;
import com.cinemamod.fabric.video.VideoInfo;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Asynchronous remote image loader supporting JPEG, PNG, GIF, and BMP via ImageIO
 * (Minecraft's NativeImage.read only supports PNG, which broke YouTube .jpg thumbnails).
 */
public final class ImageUtil {

    private static final int MAX_CACHED_TEXTURES = 192;
    private static final AtomicInteger COUNTER = new AtomicInteger(1);
    private static final AtomicLong CACHE_GENERATION = new AtomicLong(0L);
    private static final Object CACHE_LOCK = new Object();
    private static final Map<String, CompletableFuture<Identifier>> TEXTURE_CACHE =
            new LinkedHashMap<>(64, 0.75f, true);
    private static final Map<String, Long> FAILED_UNTIL = new ConcurrentHashMap<>();
    private static final long RETRY_COOLDOWN_MS = 15_000L;

    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(6))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private ImageUtil() {}

    @Nullable
    public static Identifier getThumbnailForVideo(@Nullable VideoInfo info) {
        if (info == null) {
            return null;
        }
        String url = resolveThumbnailUrl(info);
        if (url == null || url.isBlank()) {
            return null;
        }
        Identifier primary = getCachedTextureIfReady(url);
        if (primary != null) {
            return primary;
        }
        // If primary YouTube thumbnail failed (e.g. maxresdefault 404), fall back to hqdefault.jpg
        if (isYoutube(info) && FAILED_UNTIL.containsKey(url)) {
            String fallback = "https://i.ytimg.com/vi/" + info.getId() + "/hqdefault.jpg";
            if (!fallback.equals(url)) {
                return getCachedTextureIfReady(fallback);
            }
        }
        return null;
    }

    @Nullable
    public static String resolveThumbnailUrl(@Nullable VideoInfo info) {
        if (info == null) {
            return null;
        }
        String url = info.getThumbnailUrl();
        if (url != null && !url.isBlank()) {
            // Upgrade webp thumbnails on ytimg to jpg because standard Java ImageIO natively decodes JPEG
            if (url.contains("i.ytimg.com/vi_webp/") && url.endsWith(".webp")) {
                url = url.replace("/vi_webp/", "/vi/").replace(".webp", ".jpg");
            }
            return url;
        }
        if (isYoutube(info) && info.getId() != null && !info.getId().isBlank()) {
            return "https://i.ytimg.com/vi/" + info.getId() + "/hqdefault.jpg";
        }
        return null;
    }

    private static boolean isYoutube(VideoInfo info) {
        return info.getVideoService() != null
                && info.getVideoService().getName() != null
                && info.getVideoService().getName().equalsIgnoreCase("YOUTUBE");
    }

    @Nullable
    public static Identifier getCachedTextureIfReady(@Nullable String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        Long retryAfter = FAILED_UNTIL.get(url);
        if (retryAfter != null) {
            if (System.currentTimeMillis() < retryAfter) {
                return null;
            }
            FAILED_UNTIL.remove(url);
        }
        CompletableFuture<Identifier> future;
        CompletableFuture<Identifier> newFuture = null;
        long gen = CACHE_GENERATION.get();
        List<Identifier> evicted = null;
        synchronized (CACHE_LOCK) {
            future = TEXTURE_CACHE.get(url);
            if (future == null) {
                newFuture = new CompletableFuture<>();
                future = newFuture;
                TEXTURE_CACHE.put(url, future);
                evicted = evictOverflowLocked();
            }
        }
        if (evicted != null) {
            releaseTexturesOnClientThread(evicted);
        }
        if (newFuture != null) {
            startLoadAsync(url, gen, newFuture);
        }
        return future.isDone() ? future.getNow(null) : null;
    }

    private static List<Identifier> evictOverflowLocked() {
        List<Identifier> evicted = null;
        Iterator<Map.Entry<String, CompletableFuture<Identifier>>> it = TEXTURE_CACHE.entrySet().iterator();
        while (TEXTURE_CACHE.size() > MAX_CACHED_TEXTURES && it.hasNext()) {
            Map.Entry<String, CompletableFuture<Identifier>> eldest = it.next();
            it.remove();
            CompletableFuture<Identifier> f = eldest.getValue();
            Identifier id = f != null && f.isDone() ? f.getNow(null) : null;
            if (id != null) {
                if (evicted == null) {
                    evicted = new ArrayList<>();
                }
                evicted.add(id);
            }
        }
        return evicted;
    }

    private static boolean isCurrentCacheEntry(String url, CompletableFuture<Identifier> targetFuture) {
        synchronized (CACHE_LOCK) {
            return TEXTURE_CACHE.get(url) == targetFuture;
        }
    }

    private static void removeIfSameEntry(String url, CompletableFuture<Identifier> targetFuture) {
        synchronized (CACHE_LOCK) {
            if (TEXTURE_CACHE.get(url) == targetFuture) {
                TEXTURE_CACHE.remove(url);
            }
        }
    }

    private static void startLoadAsync(String url, long generation, CompletableFuture<Identifier> targetFuture) {
        CompletableFuture.supplyAsync(() -> {
            if (CACHE_GENERATION.get() != generation || !isCurrentCacheEntry(url, targetFuture)) {
                return null;
            }
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                        .timeout(Duration.ofSeconds(8))
                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36")
                        .header("Accept", "image/jpeg,image/png,image/*;q=0.8")
                        .GET()
                        .build();
                HttpResponse<byte[]> resp = HTTP_CLIENT.send(req, HttpResponse.BodyHandlers.ofByteArray());
                if (CACHE_GENERATION.get() != generation || !isCurrentCacheEntry(url, targetFuture)) {
                    return null;
                }
                if (resp.statusCode() < 200 || resp.statusCode() >= 300 || resp.body() == null || resp.body().length == 0) {
                    CinemaMod.LOGGER.warning("[CinemaMod] 썸네일 HTTP 오류 (" + resp.statusCode() + "): " + url);
                    return null;
                }
                byte[] bytes = resp.body();
                BufferedImage bi = ImageIO.read(new ByteArrayInputStream(bytes));
                if (CACHE_GENERATION.get() != generation || !isCurrentCacheEntry(url, targetFuture)) {
                    return null;
                }
                if (bi != null) {
                    return bufferedToNativeImage(bi);
                }
                // Fallback to NativeImage.read for PNGs if ImageIO returns null
                return NativeImage.read(new ByteArrayInputStream(bytes));
            } catch (Exception e) {
                CinemaMod.LOGGER.warning("[CinemaMod] 이미지 로드 실패 (" + url + "): " + e.getMessage());
                return null;
            }
        }).thenAccept(nativeImage -> {
            if (nativeImage == null) {
                removeIfSameEntry(url, targetFuture);
                if (CACHE_GENERATION.get() == generation) {
                    FAILED_UNTIL.put(url, System.currentTimeMillis() + RETRY_COOLDOWN_MS);
                }
                targetFuture.complete(null);
                return;
            }
            if (CACHE_GENERATION.get() != generation || !isCurrentCacheEntry(url, targetFuture)) {
                nativeImage.close();
                targetFuture.complete(null);
                return;
            }
            Minecraft client = Minecraft.getInstance();
            if (client == null) {
                nativeImage.close();
                removeIfSameEntry(url, targetFuture);
                targetFuture.complete(null);
                return;
            }
            client.execute(() -> {
                try {
                    if (CACHE_GENERATION.get() != generation
                            || !isCurrentCacheEntry(url, targetFuture)
                            || RenderSystem.tryGetDevice() == null
                            || client.getTextureManager() == null) {
                        nativeImage.close();
                        removeIfSameEntry(url, targetFuture);
                        targetFuture.complete(null);
                        return;
                    }
                    Identifier texId = Identifier.fromNamespaceAndPath(
                            CinemaMod.MODID,
                            "remote_image/" + COUNTER.getAndIncrement()
                    );
                    DynamicTexture dyn = new DynamicTexture(() -> "cinemamod_img_" + texId.getPath(), nativeImage) {
                        {
                            this.sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
                        }
                    };
                    dyn.upload();
                    client.getTextureManager().register(texId, dyn);
                    targetFuture.complete(texId);
                } catch (Exception e) {
                    nativeImage.close();
                    removeIfSameEntry(url, targetFuture);
                    targetFuture.complete(null);
                }
            });
        });
    }

    private static NativeImage bufferedToNativeImage(BufferedImage src) {
        int w = src.getWidth();
        int h = src.getHeight();
        NativeImage out = new NativeImage(w, h, false);
        int[] argb = src.getRGB(0, 0, w, h, null, 0, w);
        int idx = 0;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int c = argb[idx++];
                int a = (c >>> 24) & 0xFF;
                int r = (c >>> 16) & 0xFF;
                int g = (c >>> 8) & 0xFF;
                int b = c & 0xFF;
                // NativeImage.setPixelABGR expects 0xAABBGGRR
                int abgr = (a << 24) | (b << 16) | (g << 8) | r;
                out.setPixelABGR(x, y, abgr);
            }
        }
        return out;
    }

    private static void releaseTexturesOnClientThread(List<Identifier> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        for (Identifier id : ids) {
            RenderUtil.invalidateTextureRenderTypes(id);
        }
        Minecraft client = Minecraft.getInstance();
        if (client == null) {
            return;
        }
        Runnable task = () -> {
            if (RenderSystem.tryGetDevice() != null && client.getTextureManager() != null) {
                for (Identifier id : ids) {
                    RenderUtil.invalidateTextureRenderTypes(id);
                    try {
                        client.getTextureManager().release(id);
                    } catch (Throwable ignored) {
                    }
                }
            }
        };
        if (client.isSameThread()) {
            task.run();
        } else {
            client.execute(task);
        }
    }

    public static void clearCache() {
        CACHE_GENERATION.incrementAndGet();
        List<Identifier> toRelease = new ArrayList<>();
        synchronized (CACHE_LOCK) {
            for (CompletableFuture<Identifier> future : TEXTURE_CACHE.values()) {
                Identifier id = future != null && future.isDone() ? future.getNow(null) : null;
                if (id != null) {
                    toRelease.add(id);
                }
            }
            TEXTURE_CACHE.clear();
        }
        FAILED_UNTIL.clear();
        releaseTexturesOnClientThread(toRelease);
    }

}
