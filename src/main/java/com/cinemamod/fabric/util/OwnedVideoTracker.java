package com.cinemamod.fabric.util;

import com.cinemamod.fabric.video.VideoInfo;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tracks videos requested by the local player (via queue owner flags, /rq or /request commands,
 * VideoRequestBrowser, and VideoInfo poster match) so seek/pause UI controls are restricted
 * to the player's own requested videos.
 */
public final class OwnedVideoTracker {

    private static final long SELF_REQUEST_WINDOW_MS = 8_000L;
    private static final Pattern YT_ID_PATTERN = Pattern.compile(
            "(?:youtube\\.com/(?:watch\\?[^\\s]*?v=|shorts/|live/|embed/)|youtu\\.be/)([A-Za-z0-9_-]{11})"
    );
    private static final Pattern TWITCH_VIDEO_PATTERN = Pattern.compile(
            "twitch\\.tv/videos/(\\d+)", Pattern.CASE_INSENSITIVE
    );
    private static final Pattern TWITCH_CHANNEL_PATTERN = Pattern.compile(
            "twitch\\.tv/([A-Za-z0-9_]+)(?:[/?#]|$)", Pattern.CASE_INSENSITIVE
    );
    private static final Pattern BARE_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{11}$");

    private static final Set<String> OWNED_IDS = ConcurrentHashMap.newKeySet();
    private static volatile long lastSelfRequestAtMs = 0L;
    private static volatile String lastLoadedVideoId = "";

    private OwnedVideoTracker() {}

    public static void clear() {
        OWNED_IDS.clear();
        lastSelfRequestAtMs = 0L;
        lastLoadedVideoId = "";
    }

    public static void markOwnedId(@Nullable String videoId) {
        if (videoId != null && !videoId.isBlank()) {
            OWNED_IDS.add(videoId.trim());
        }
    }

    public static void onLocalRequestCommand(@Nullable String rawCommand) {
        if (rawCommand == null || rawCommand.isBlank()) {
            return;
        }
        String trimmed = rawCommand.trim();
        if (trimmed.startsWith("/")) {
            trimmed = trimmed.substring(1).trim();
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (!(lower.startsWith("rq ") || lower.startsWith("request ") || lower.startsWith("rqlist "))) {
            return;
        }
        lastSelfRequestAtMs = System.currentTimeMillis();

        int sp = trimmed.indexOf(' ');
        if (sp > 0 && sp + 1 < trimmed.length()) {
            String arg = trimmed.substring(sp + 1).trim();
            markFromUrlOrArg(arg);
        }
    }

    public static void markFromUrlOrArg(@Nullable String urlOrArg) {
        if (urlOrArg == null || urlOrArg.isBlank()) {
            return;
        }
        lastSelfRequestAtMs = System.currentTimeMillis();
        String trimmed = urlOrArg.trim();

        Matcher yt = YT_ID_PATTERN.matcher(trimmed);
        if (yt.find()) {
            markOwnedId(yt.group(1));
            return;
        }

        Matcher twVideo = TWITCH_VIDEO_PATTERN.matcher(trimmed);
        if (twVideo.find()) {
            markOwnedId(twVideo.group(1));
            return;
        }

        Matcher twChannel = TWITCH_CHANNEL_PATTERN.matcher(trimmed);
        if (twChannel.find()) {
            markOwnedId(twChannel.group(1));
            return;
        }

        if (BARE_ID_PATTERN.matcher(trimmed).matches()) {
            markOwnedId(trimmed);
            return;
        }

        // Direct FILE / HLS URLs use the normalized URL as the VideoInfo id
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if ((lower.startsWith("http://") || lower.startsWith("https://")) && !trimmed.contains(" ")) {
            int hash = trimmed.indexOf('#');
            String normalizedUrl = hash >= 0 ? trimmed.substring(0, hash) : trimmed;
            markOwnedId(normalizedUrl);
        }
    }

    /**
     * Called when LOAD_SCREEN loads a video. If a new video starts right after the local player
     * ran /rq (e.g. searching by keyword on an empty queue), claim ownership for that video ID.
     */
    public static void onScreenVideoLoaded(@Nullable VideoInfo info) {
        if (info == null || info.getId() == null || info.getId().isBlank()) {
            return;
        }
        String id = info.getId().trim();
        if (!id.equals(lastLoadedVideoId)) {
            lastLoadedVideoId = id;
            long now = System.currentTimeMillis();
            if (lastSelfRequestAtMs > 0L && (now - lastSelfRequestAtMs) <= SELF_REQUEST_WINDOW_MS) {
                OWNED_IDS.add(id);
                lastSelfRequestAtMs = 0L;
            }
        }
    }

    public static boolean isOwnedByLocalPlayer(@Nullable VideoInfo info) {
        if (info == null) {
            return false;
        }
        String id = info.getId();
        if (id != null && OWNED_IDS.contains(id.trim())) {
            return true;
        }
        String poster = info.getPoster();
        if (poster != null && !poster.isBlank()) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) {
                if (mc.player != null && poster.equalsIgnoreCase(mc.player.getName().getString())) {
                    return true;
                }
                if (mc.getUser() != null && poster.equalsIgnoreCase(mc.getUser().getName())) {
                    return true;
                }
            }
        }
        return false;
    }

}
