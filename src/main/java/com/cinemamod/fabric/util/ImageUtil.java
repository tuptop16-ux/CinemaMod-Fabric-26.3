package com.cinemamod.fabric.util;

import com.cinemamod.fabric.CinemaMod;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public final class ImageUtil {

    private static final AtomicInteger COUNTER = new AtomicInteger(1);
    private static final Map<String, CompletableFuture<Identifier>> TEXTURE_CACHE = new ConcurrentHashMap<>();

    private ImageUtil() {}

    @Nullable
    public static Identifier getCachedTextureIfReady(@Nullable String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        CompletableFuture<Identifier> future = TEXTURE_CACHE.computeIfAbsent(url, ImageUtil::loadAsync);
        return future.isDone() ? future.getNow(null) : null;
    }

    private static CompletableFuture<Identifier> loadAsync(String url) {
        return CompletableFuture.supplyAsync(() -> {
            try (InputStream stream = URI.create(url).toURL().openStream()) {
                return NativeImage.read(stream);
            } catch (Exception e) {
                CinemaMod.LOGGER.warning("[CinemaMod] 이미지 로드 실패 (" + url + "): " + e.getMessage());
                return null;
            }
        }).thenCompose(nativeImage -> {
            if (nativeImage == null) {
                return CompletableFuture.completedFuture(null);
            }
            CompletableFuture<Identifier> registered = new CompletableFuture<>();
            Minecraft client = Minecraft.getInstance();
            if (client == null) {
                nativeImage.close();
                registered.complete(null);
                return registered;
            }
            client.execute(() -> {
                try {
                    if (RenderSystem.tryGetDevice() == null) {
                        nativeImage.close();
                        registered.complete(null);
                        return;
                    }
                    Identifier texId = Identifier.fromNamespaceAndPath(
                            CinemaMod.MODID,
                            "remote_image/" + COUNTER.getAndIncrement()
                    );
                    DynamicTexture dyn = new DynamicTexture(() -> "cinemamod_img_" + texId.getPath(), nativeImage);
                    client.getTextureManager().register(texId, dyn);
                    registered.complete(texId);
                } catch (Exception e) {
                    nativeImage.close();
                    registered.complete(null);
                }
            });
            return registered;
        });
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
    }

}
