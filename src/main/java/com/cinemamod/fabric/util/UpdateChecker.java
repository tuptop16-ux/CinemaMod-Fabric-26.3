package com.cinemamod.fabric.util;

import com.cinemamod.fabric.CinemaMod;
import com.cinemamod.fabric.CinemaModClient;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Checks GitHub Releases asynchronously on startup and notifies the user
 * in chat and inside CinemaMod GUI screens when a newer release exists.
 */
public final class UpdateChecker {

    private static final String RELEASES_API =
            "https://api.github.com/repos/tuptop16-ux/CinemaMod-Fabric-26.3/releases/latest";
    private static final String DEFAULT_RELEASES_URL =
            "https://github.com/tuptop16-ux/CinemaMod-Fabric-26.3/releases";

    private static final AtomicBoolean STARTED = new AtomicBoolean(false);
    private static final AtomicBoolean CHAT_NOTIFIED = new AtomicBoolean(false);

    private static volatile boolean updateAvailable;
    private static volatile String latestVersion = "";
    private static volatile String releaseUrl = DEFAULT_RELEASES_URL;

    private UpdateChecker() {}

    public static String getCurrentVersion() {
        return FabricLoader.getInstance()
                .getModContainer(CinemaMod.MODID)
                .map(c -> c.getMetadata().getVersion().getFriendlyString())
                .orElse("26.3.0");
    }

    public static boolean isUpdateAvailable() {
        return updateAvailable;
    }

    public static String getLatestVersion() {
        return latestVersion;
    }

    public static String getReleaseUrl() {
        return releaseUrl;
    }

    public static void openReleasePage() {
        String url = getReleaseUrl();
        try {
            if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
                java.awt.Desktop.getDesktop().browse(URI.create(url));
                return;
            }
        } catch (Throwable ignored) {
        }
        try {
            String os = System.getProperty("os.name", "").toLowerCase();
            if (os.contains("win")) {
                new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url).start();
            } else if (os.contains("mac")) {
                new ProcessBuilder("open", url).start();
            } else {
                new ProcessBuilder("xdg-open", url).start();
            }
        } catch (Throwable ignored) {
        }
    }

    public static void checkAsync() {
        CinemaModClient modClient = CinemaModClient.getInstance();
        if (modClient != null && modClient.getVideoSettings() != null && !modClient.getVideoSettings().isCheckUpdates()) {
            return;
        }
        if (!STARTED.compareAndSet(false, true)) {
            return;
        }
        CompletableFuture.runAsync(() -> {
            try {
                HttpClient http = HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(5))
                        .followRedirects(HttpClient.Redirect.NORMAL)
                        .build();
                HttpRequest req = HttpRequest.newBuilder(URI.create(RELEASES_API))
                        .timeout(Duration.ofSeconds(5))
                        .header("User-Agent", "CinemaMod-Fabric-26.3/" + getCurrentVersion())
                        .header("Accept", "application/vnd.github+json")
                        .GET()
                        .build();
                HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() != 200 || resp.body() == null || resp.body().isBlank()) {
                    return;
                }
                JsonElement el = JsonParser.parseString(resp.body());
                if (!el.isJsonObject()) return;
                JsonObject obj = el.getAsJsonObject();

                String tag = obj.has("tag_name") && !obj.get("tag_name").isJsonNull()
                        ? obj.get("tag_name").getAsString().trim()
                        : "";
                String htmlUrl = obj.has("html_url") && !obj.get("html_url").isJsonNull()
                        ? obj.get("html_url").getAsString().trim()
                        : DEFAULT_RELEASES_URL;

                if (tag.isEmpty()) return;

                String current = getCurrentVersion();
                if (isNewerVersion(tag, current)) {
                    latestVersion = tag;
                    releaseUrl = htmlUrl.isEmpty() ? DEFAULT_RELEASES_URL : htmlUrl;
                    updateAvailable = true;
                    CinemaMod.LOGGER.info("[CinemaMod] Update available: " + current + " -> " + latestVersion);

                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null) {
                        mc.execute(() -> notifyPlayerOnce(mc));
                    }
                }
            } catch (Exception e) {
                CinemaMod.LOGGER.info("[CinemaMod] Update check skipped: " + e.getMessage());
            }
        });
    }

    public static void notifyPlayerOnce(Minecraft client) {
        if (!updateAvailable || client == null || client.player == null) {
            return;
        }
        CinemaModClient modClient = CinemaModClient.getInstance();
        if (modClient != null && modClient.getVideoSettings() != null && !modClient.getVideoSettings().isCheckUpdates()) {
            return;
        }
        if (!CHAT_NOTIFIED.compareAndSet(false, true)) {
            return;
        }
        MutableComponent link = Component.translatable("gui.cinemamod.update.open_link")
                .withStyle(style -> {
                    var s = style.withColor(ChatFormatting.AQUA).withUnderlined(true);
                    try {
                        s = s.withClickEvent(new ClickEvent.OpenUrl(URI.create(releaseUrl)));
                        s = s.withHoverEvent(new HoverEvent.ShowText(Component.literal(releaseUrl)));
                    } catch (Throwable ignored) {
                    }
                    return s;
                });

        MutableComponent msg = Component.literal("[CinemaMod] ")
                .withStyle(ChatFormatting.RED, ChatFormatting.BOLD)
                .append(Component.translatable("gui.cinemamod.update.chat_available", latestVersion, getCurrentVersion())
                        .withStyle(ChatFormatting.YELLOW))
                .append(Component.literal(" "))
                .append(link);

        client.player.sendSystemMessage(msg);
    }

    static boolean isNewerVersion(String remoteRaw, String localRaw) {
        int[] r = parseVersionParts(remoteRaw);
        int[] l = parseVersionParts(localRaw);
        int len = Math.max(r.length, l.length);
        for (int i = 0; i < len; i++) {
            int rv = i < r.length ? r[i] : 0;
            int lv = i < l.length ? l[i] : 0;
            if (rv != lv) {
                return rv > lv;
            }
        }
        return false;
    }

    private static int[] parseVersionParts(String version) {
        if (version == null) return new int[]{0};
        String clean = version.trim();
        if (clean.startsWith("v") || clean.startsWith("V")) {
            clean = clean.substring(1);
        }
        int dash = clean.indexOf('-');
        if (dash >= 0) {
            clean = clean.substring(0, dash);
        }
        String[] parts = clean.split("\\.");
        int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            String digits = parts[i].replaceAll("[^0-9]", "");
            out[i] = digits.isEmpty() ? 0 : Integer.parseInt(digits);
        }
        return out;
    }

}
