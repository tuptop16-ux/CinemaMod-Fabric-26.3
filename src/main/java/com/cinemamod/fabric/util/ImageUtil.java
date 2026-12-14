package com.cinemamod.fabric.util;

import com.cinemamod.fabric.CinemaMod;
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
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Asynchronous remote image loader supporting JPEG, PNG, GIF, and BMP via ImageIO
 * (Minecraft's NativeImage.read only supports PNG, which broke YouTube .jpg thumbnails).
 */
public final class ImageUtil {

    private static final AtomicInteger COUNTER = new AtomicInteger(1);
    private static final Map<String, CompletableFuture<Identifier>> TEXTURE_CACHE = new ConcurrentHashMap<>();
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
        CompletableFuture<Identifier> future = TEXTURE_CACHE.computeIfAbsent(url, ImageUtil::loadAsync);
        return future.isDone() ? future.getNow(null) : null;
    }

    private static CompletableFuture<Identifier> loadAsync(String url) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                        .timeout(Duration.ofSeconds(8))
                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36")
                        .header("Accept", "image/jpeg,image/png,image/*;q=0.8")
                        .GET()
                        .build();
                HttpResponse<byte[]> resp = HTTP_CLIENT.send(req, HttpResponse.BodyHandlers.ofByteArray());
                if (resp.statusCode() < 200 || resp.statusCode() >= 300 || resp.body() == null || resp.body().length == 0) {
                    CinemaMod.LOGGER.warning("[CinemaMod] 썸네일 HTTP 오류 (" + resp.statusCode() + "): " + url);
                    return null;
                }
                byte[] bytes = resp.body();
                BufferedImage bi = ImageIO.read(new ByteArrayInputStream(bytes));
                if (bi != null) {
                    return bufferedToNativeImage(bi);
                }
                // Fallback to NativeImage.read for PNGs if ImageIO returns null
                return NativeImage.read(new ByteArrayInputStream(bytes));
            } catch (Exception e) {
                CinemaMod.LOGGER.warning("[CinemaMod] 이미지 로드 실패 (" + url + "): " + e.getMessage());
                return null;
            }
        }).thenCompose(nativeImage -> {
            if (nativeImage == null) {
                TEXTURE_CACHE.remove(url);
                FAILED_UNTIL.put(url, System.currentTimeMillis() + RETRY_COOLDOWN_MS);
                return CompletableFuture.completedFuture(null);
            }
            CompletableFuture<Identifier> registered = new CompletableFuture<>();
            Minecraft client = Minecraft.getInstance();
            if (client == null) {
                nativeImage.close();
                TEXTURE_CACHE.remove(url);
                registered.complete(null);
                return registered;
            }
            client.execute(() -> {
                try {
                    if (RenderSystem.tryGetDevice() == null) {
                        nativeImage.close();
                        TEXTURE_CACHE.remove(url);
                        registered.complete(null);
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
                    registered.complete(texId);
                } catch (Exception e) {
                    nativeImage.close();
                    TEXTURE_CACHE.remove(url);
                    registered.complete(null);
                }
            });
            return registered;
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

    public static void clearCache() {
        Minecraft client = Minecraft.getInstance();
        for (CompletableFuture<Identifier> future : TEXTURE_CACHE.values()) {
            Identifier id = future.getNow(null);
            if (id != null && client != null) {
                client.execute(() -> client.getTextureManager().release(id));
            }
        }
        TEXTURE_CACHE.clear();
        FAILED_UNTIL.clear();
    }

}
