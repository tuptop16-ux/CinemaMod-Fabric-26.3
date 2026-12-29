package com.cinemamod.fabric.cef;

import com.cinemamod.fabric.CinemaMod;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Configures Chromium's isolated profile "Local State" to use AdGuard DNS-over-HTTPS
 * without modifying system-wide DNS settings.
 */
public final class CefDnsHelper {

    private static final String ADGUARD_DOH_TEMPLATE = "https://dns.adguard-dns.com/dns-query";
    private static final Gson GSON = new Gson();

    private CefDnsHelper() {}

    public static void applyAdguardDns(Path userDataDir, boolean enabled) {
        if (userDataDir == null) {
            return;
        }
        Path localState = userDataDir.resolve("Local State");
        try {
            Files.createDirectories(userDataDir);
            JsonObject root;
            if (Files.exists(localState)) {
                String existing = Files.readString(localState, StandardCharsets.UTF_8);
                if (existing.isBlank()) {
                    root = new JsonObject();
                } else {
                    JsonElement parsed = JsonParser.parseString(existing);
                    if (!parsed.isJsonObject()) {
                        CinemaMod.LOGGER.warning("[CinemaMod] Invalid CEF Local State; refusing to overwrite it");
                        return;
                    }
                    root = parsed.getAsJsonObject();
                }
            } else {
                if (!enabled) {
                    return;
                }
                root = new JsonObject();
            }

            if (enabled) {
                JsonObject doh = new JsonObject();
                doh.addProperty("mode", "automatic");
                doh.addProperty("templates", ADGUARD_DOH_TEMPLATE);
                root.add("dns_over_https", doh);
            } else {
                root.remove("dns_over_https");
            }

            Path tmp = userDataDir.resolve("dns-settings-" + System.nanoTime() + ".tmp");
            Files.writeString(tmp, GSON.toJson(root), StandardCharsets.UTF_8);
            Files.move(tmp, localState, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            CinemaMod.LOGGER.warning("[CinemaMod] Cannot configure browser DNS: " + e.getMessage());
        }
    }

}
