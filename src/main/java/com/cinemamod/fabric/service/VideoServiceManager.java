package com.cinemamod.fabric.service;

import com.cinemamod.fabric.CinemaMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class VideoServiceManager {

    private final Map<String, VideoService> registry;

    public VideoServiceManager() {
        registry = new ConcurrentHashMap<>();
    }

    public void register(VideoService videoService) {
        if (videoService != null && videoService.getName() != null) {
            registry.put(videoService.getName(), videoService);
        }
    }

    public void unregisterAll() {
        registry.clear();
    }

    public VideoService getByName(String name) {
        VideoService service = registry.get(name);
        if (service != null) {
            return service;
        }
        return buildFallbackService(name);
    }

    private VideoService buildFallbackService(String name) {
        if (name == null) {
            return null;
        }
        String host = resolveServerHost();
        String base = "http://" + host + ":57987/web/service/v1/";
        VideoService fallback = switch (name.toUpperCase()) {
            case "YOUTUBE" -> new VideoService("YOUTUBE", base + "youtube.html", "th_volume(%d);", "th_video('%s', %b);", "th_seek(%d);");
            case "TWITCH" -> new VideoService("TWITCH", base + "twitch.html", "th_volume(%d);", "th_video('%s');", "");
            case "FILE" -> new VideoService("FILE", base + "file.html", "th_volume(%d);", "th_video('%s');", "th_seek(%d);");
            case "HLS" -> new VideoService("HLS", base + "hls.html", "th_volume(%d);", "th_video('%s');", "");
            default -> null;
        };
        if (fallback != null) {
            CinemaMod.LOGGER.info("[CinemaMod] Using fallback VideoService '" + name + "' -> " + fallback.getUrl());
        }
        return fallback;
    }

    private static String resolveServerHost() {
        try {
            Minecraft client = Minecraft.getInstance();
            if (client != null) {
                ServerData serverData = client.getCurrentServer();
                if (serverData != null && serverData.ip != null && !serverData.ip.isBlank()) {
                    String raw = serverData.ip.trim();
                    if (raw.startsWith("[")) {
                        int end = raw.indexOf(']');
                        if (end > 1) {
                            return raw.substring(1, end);
                        }
                    }
                    int colon = raw.indexOf(':');
                    return colon > 0 ? raw.substring(0, colon) : raw;
                }
            }
        } catch (Throwable ignored) {
        }
        return "127.0.0.1";
    }

}
