package com.cinemamod.fabric.util;

import com.cinemamod.fabric.CinemaMod;
import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.cef.Platform;
import com.cinemamod.fabric.gui.CinemaUiManager;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModOrigin;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Checks GitHub Releases asynchronously on startup, notifies the user in chat and inside
 * CinemaMod GUI screens, and supports one-click download, verification, staging, and
 * restart-time JAR swap.
 */
public final class UpdateChecker {

    public enum AutoUpdateStatus {
        IDLE,
        DOWNLOADING,
        VERIFYING,
        STAGED_READY,
        FAILED
    }

    private static final String RELEASES_API =
            "https://api.github.com/repos/tuptop16-ux/CinemaMod-Fabric-26.3/releases/latest";
    private static final String DEFAULT_RELEASES_URL =
            "https://github.com/tuptop16-ux/CinemaMod-Fabric-26.3/releases";
    private static final Set<String> ALLOWED_DOWNLOAD_HOSTS = Set.of(
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com"
    );
    private static final int MAX_REDIRECTS = 5;
    private static final long MIN_PROD_JAR_BYTES = 1_048_576L;

    private static final AtomicBoolean STARTED = new AtomicBoolean(false);
    private static final AtomicBoolean CHAT_NOTIFIED = new AtomicBoolean(false);
    private static final AtomicBoolean UPDATE_IN_PROGRESS = new AtomicBoolean(false);
    private static final AtomicBoolean SWAP_LAUNCHED = new AtomicBoolean(false);
    private static final AtomicBoolean SHUTDOWN_HOOK_REGISTERED = new AtomicBoolean(false);

    private static volatile boolean updateAvailable;
    private static volatile String latestVersion = "";
    private static volatile String releaseUrl = DEFAULT_RELEASES_URL;

    private static volatile AutoUpdateStatus autoUpdateStatus = AutoUpdateStatus.IDLE;
    private static final AtomicInteger DOWNLOAD_PROGRESS = new AtomicInteger(0);
    private static final AtomicLong DOWNLOADED_BYTES = new AtomicLong(0L);
    private static final AtomicLong TOTAL_BYTES = new AtomicLong(0L);
    private static volatile String autoUpdateError = "";
    private static volatile String downloadAssetName = "";
    private static volatile String downloadAssetUrl = "";
    private static volatile long downloadAssetSize = 0L;
    private static volatile String downloadAssetDigest = "";

    private static volatile Path stagedJarPath;
    private static volatile Path stagedModsDir;
    private static volatile Path currentModJarPath;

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

    public static AutoUpdateStatus getAutoUpdateStatus() {
        return autoUpdateStatus;
    }

    public static int getDownloadProgress() {
        return DOWNLOAD_PROGRESS.get();
    }

    public static long getDownloadedBytes() {
        return DOWNLOADED_BYTES.get();
    }

    public static long getTotalBytes() {
        return TOTAL_BYTES.get();
    }

    public static String getAutoUpdateError() {
        return autoUpdateError != null ? autoUpdateError : "";
    }

    public static String getDownloadAssetName() {
        return downloadAssetName != null ? downloadAssetName : "";
    }

    public static boolean canAutoUpdate() {
        return updateAvailable
                && downloadAssetName != null && !downloadAssetName.isBlank()
                && downloadAssetUrl != null && !downloadAssetUrl.isBlank()
                && isAllowedDownloadUrl(downloadAssetUrl);
    }

    public static boolean isAllowedDownloadUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return false;
        }
        try {
            URI uri = URI.create(rawUrl.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme())) {
                return false;
            }
            if (uri.getUserInfo() != null) {
                return false;
            }
            int port = uri.getPort();
            if (port != -1 && port != 443) {
                return false;
            }
            String host = uri.getHost();
            if (host == null || host.isBlank()) {
                return false;
            }
            String lowerHost = host.toLowerCase(Locale.ROOT);
            if (!ALLOWED_DOWNLOAD_HOSTS.contains(lowerHost)) {
                return false;
            }
            String path = uri.getPath();
            return path != null && !path.isEmpty();
        } catch (IllegalArgumentException e) {
            return false;
        }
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
            String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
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

                String tag = getJsonString(obj, "tag_name");
                String htmlUrl = getJsonString(obj, "html_url");
                if (tag.isEmpty()) return;

                String current = getCurrentVersion();
                if (isNewerVersion(tag, current)) {
                    latestVersion = tag;
                    releaseUrl = htmlUrl.isEmpty() ? DEFAULT_RELEASES_URL : htmlUrl;
                    parsePlatformAsset(obj);
                    updateAvailable = true;
                    CinemaMod.LOGGER.info("[CinemaMod] Update available: " + current + " -> " + latestVersion
                            + (canAutoUpdate() ? (" (asset: " + downloadAssetName + ")") : ""));

                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null) {
                        mc.execute(() -> {
                            notifyPlayerOnce(mc);
                            CinemaUiManager.notifyStateChanged();
                        });
                    }
                }
            } catch (Exception e) {
                CinemaMod.LOGGER.info("[CinemaMod] Update check skipped: " + e.getMessage());
            }
        });
    }

    private static void parsePlatformAsset(JsonObject releaseObj) {
        if (!releaseObj.has("assets") || !releaseObj.get("assets").isJsonArray()) {
            return;
        }
        String platformTag;
        try {
            platformTag = Platform.getPlatform().getNormalizedName().toLowerCase(Locale.ROOT);
        } catch (Throwable t) {
            return;
        }
        JsonArray assets = releaseObj.getAsJsonArray("assets");
        JsonObject matched = null;
        for (JsonElement elem : assets) {
            if (!elem.isJsonObject()) continue;
            JsonObject asset = elem.getAsJsonObject();
            String name = getJsonString(asset, "name");
            String lowerName = name.toLowerCase(Locale.ROOT);
            if (!lowerName.endsWith(".jar")
                    || lowerName.contains("-sources")
                    || lowerName.contains("-dev")
                    || !lowerName.contains(platformTag)) {
                continue;
            }
            String url = getJsonString(asset, "browser_download_url");
            if (!isAllowedDownloadUrl(url)) {
                continue;
            }
            matched = asset;
            if (lowerName.startsWith("cinemamod-")) {
                break;
            }
        }
        if (matched != null) {
            downloadAssetName = getJsonString(matched, "name");
            downloadAssetUrl = getJsonString(matched, "browser_download_url");
            downloadAssetSize = matched.has("size") && !matched.get("size").isJsonNull()
                    ? matched.get("size").getAsLong()
                    : 0L;
            downloadAssetDigest = parseSha256Digest(getJsonString(matched, "digest"));
            TOTAL_BYTES.set(Math.max(0L, downloadAssetSize));
        }
    }

    private static String parseSha256Digest(String rawDigest) {
        if (rawDigest == null || rawDigest.isBlank()) {
            return "";
        }
        String trimmed = rawDigest.trim().toLowerCase(Locale.ROOT);
        if (trimmed.startsWith("sha256:")) {
            trimmed = trimmed.substring("sha256:".length()).trim();
        }
        if (trimmed.length() != 64) {
            return "";
        }
        for (int i = 0; i < 64; i++) {
            char c = trimmed.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'))) {
                return "";
            }
        }
        return trimmed;
    }

    public static void startAutoUpdate() {
        if (autoUpdateStatus == AutoUpdateStatus.STAGED_READY
                && stagedJarPath != null && Files.isRegularFile(stagedJarPath)) {
            sendStagedReadyChatNotification();
            return;
        }
        if (!canAutoUpdate()) {
            autoUpdateStatus = AutoUpdateStatus.FAILED;
            autoUpdateError = "현재 플랫폼용 자동 업데이트 파일을 찾지 못했습니다.";
            CinemaUiManager.notifyStateChanged();
            return;
        }
        if (!UPDATE_IN_PROGRESS.compareAndSet(false, true)) {
            return;
        }

        final String targetUrl = downloadAssetUrl;
        final String assetName = downloadAssetName;
        final long expectedSize = downloadAssetSize;
        final String expectedSha256 = downloadAssetDigest;

        autoUpdateStatus = AutoUpdateStatus.DOWNLOADING;
        autoUpdateError = "";
        DOWNLOAD_PROGRESS.set(0);
        DOWNLOADED_BYTES.set(0L);
        TOTAL_BYTES.set(Math.max(0L, expectedSize));
        CinemaUiManager.notifyStateChanged();

        CompletableFuture.runAsync(() -> {
            try {
                Path modsDir = resolveModsDir();
                if (modsDir == null) {
                    throw new IOException("mods 폴더 경로를 확인할 수 없습니다.");
                }
                Path updateDir = modsDir.resolve(".cinemamod-update");
                Path currentJar = resolveCurrentModJar();
                long minBytes = expectedSize > 0L ? Math.min(MIN_PROD_JAR_BYTES, expectedSize) : MIN_PROD_JAR_BYTES;

                boolean ok = downloadAndStageInternal(
                        URI.create(targetUrl),
                        updateDir,
                        assetName,
                        expectedSize,
                        expectedSha256,
                        minBytes,
                        true
                );
                if (ok) {
                    stagedModsDir = modsDir;
                    currentModJarPath = currentJar;
                    registerShutdownHookOnce();
                    sendStagedReadyChatNotification();
                }
            } catch (Exception e) {
                autoUpdateStatus = AutoUpdateStatus.FAILED;
                autoUpdateError = e.getMessage() != null ? e.getMessage() : "업데이트 준비 실패";
                CinemaMod.LOGGER.warning("[CinemaMod] Auto-update failed: " + autoUpdateError);
                CinemaUiManager.notifyStateChanged();
            } finally {
                UPDATE_IN_PROGRESS.set(false);
            }
        });
    }

    static boolean downloadAndStageForTest(
            URI uri,
            Path updateDir,
            String assetName,
            long expectedSize,
            String expectedSha256
    ) {
        long minBytes = expectedSize > 0L ? expectedSize : 1L;
        return downloadAndStageForTest(uri, updateDir, assetName, expectedSize, expectedSha256, minBytes);
    }

    static boolean downloadAndStageForTest(
            URI uri,
            Path updateDir,
            String assetName,
            long expectedSize,
            String expectedSha256,
            long minBytes
    ) {
        autoUpdateStatus = AutoUpdateStatus.DOWNLOADING;
        autoUpdateError = "";
        DOWNLOAD_PROGRESS.set(0);
        DOWNLOADED_BYTES.set(0L);
        TOTAL_BYTES.set(Math.max(0L, expectedSize));
        downloadAssetName = assetName != null ? assetName : "";
        return downloadAndStageInternal(uri, updateDir, assetName, expectedSize, expectedSha256, minBytes, false);
    }

    private static boolean downloadAndStageInternal(
            URI uri,
            Path updateDir,
            String assetName,
            long expectedSize,
            String expectedSha256,
            long minBytes,
            boolean enforceWhitelist
    ) {
        Path partFile = null;
        try {
            if (uri == null || updateDir == null || assetName == null || assetName.isBlank()) {
                throw new IOException("잘못된 업데이트 대상 정보입니다.");
            }
            String safeName = Path.of(assetName).getFileName().toString();
            if (!safeName.equals(assetName) || !safeName.toLowerCase(Locale.ROOT).endsWith(".jar")) {
                throw new IOException("유효하지 않은 애셋 파일명입니다: " + assetName);
            }

            Files.createDirectories(updateDir);
            partFile = updateDir.resolve(safeName + ".part");
            Path stagedFile = updateDir.resolve(safeName + ".staged");
            Files.deleteIfExists(partFile);

            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(15))
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .build();

            HttpResponse<InputStream> resp = sendWithVerifiedRedirects(client, uri, enforceWhitelist);
            try (InputStream in = resp.body()) {
                if (resp.statusCode() != 200) {
                    throw new IOException("다운로드 HTTP 오류 (" + resp.statusCode() + ")");
                }
                long contentLen = resp.headers().firstValueAsLong("Content-Length").orElse(-1L);
                long knownTotal = expectedSize > 0L ? expectedSize : Math.max(0L, contentLen);
                TOTAL_BYTES.set(knownTotal);

                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                long downloaded = 0L;
                int lastNotifiedPct = -5;
                byte[] buf = new byte[65536];

                try (OutputStream out = Files.newOutputStream(partFile)) {
                    int read;
                    while ((read = in.read(buf)) != -1) {
                        out.write(buf, 0, read);
                        digest.update(buf, 0, read);
                        downloaded += read;
                        DOWNLOADED_BYTES.set(downloaded);
                        if (knownTotal > 0L) {
                            int pct = (int) Math.min(99L, (downloaded * 100L) / knownTotal);
                            if (pct >= lastNotifiedPct + 5 || pct == 99) {
                                DOWNLOAD_PROGRESS.set(pct);
                                lastNotifiedPct = pct;
                                CinemaUiManager.notifyStateChanged();
                            }
                        }
                    }
                }

                autoUpdateStatus = AutoUpdateStatus.VERIFYING;
                CinemaUiManager.notifyStateChanged();

                long actualSize = Files.size(partFile);
                if (expectedSize > 0L && actualSize != expectedSize) {
                    throw new IOException("파일 크기 불일치 (기대: " + expectedSize + ", 실제: " + actualSize + ")");
                }
                if (minBytes > 0L && actualSize < minBytes) {
                    throw new IOException("다운로드 파일 크기가 너무 작습니다 (" + actualSize + " bytes)");
                }

                String normalizedExpectedHash = parseSha256Digest(expectedSha256);
                if (expectedSha256 != null && !expectedSha256.isBlank() && normalizedExpectedHash.isEmpty()) {
                    throw new IOException("유효하지 않은 SHA-256 다이제스트 형식입니다.");
                }
                if (!normalizedExpectedHash.isEmpty()) {
                    String actualHash = HexFormat.of().formatHex(digest.digest());
                    if (!actualHash.equalsIgnoreCase(normalizedExpectedHash)) {
                        throw new IOException("SHA-256 무결성 검증 실패");
                    }
                }

                verifyCinemaModJar(partFile);

                try {
                    Files.move(partFile, stagedFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(partFile, stagedFile, StandardCopyOption.REPLACE_EXISTING);
                }

                stagedJarPath = stagedFile;
                downloadAssetName = safeName;
                DOWNLOADED_BYTES.set(actualSize);
                TOTAL_BYTES.set(actualSize);
                DOWNLOAD_PROGRESS.set(100);
                autoUpdateStatus = AutoUpdateStatus.STAGED_READY;
                autoUpdateError = "";
                CinemaMod.LOGGER.info("[CinemaMod] Update staged and verified: " + stagedFile);
                CinemaUiManager.notifyStateChanged();
                return true;
            }
        } catch (Exception e) {
            if (partFile != null) {
                try {
                    Files.deleteIfExists(partFile);
                } catch (IOException ignored) {
                }
            }
            autoUpdateStatus = AutoUpdateStatus.FAILED;
            autoUpdateError = e.getMessage() != null ? e.getMessage() : "업데이트 다운로드/검증 실패";
            CinemaMod.LOGGER.warning("[CinemaMod] Auto-update stage failed: " + autoUpdateError);
            CinemaUiManager.notifyStateChanged();
            return false;
        }
    }

    private static HttpResponse<InputStream> sendWithVerifiedRedirects(
            HttpClient client,
            URI initialUri,
            boolean enforceWhitelist
    ) throws IOException, InterruptedException {
        URI currentUri = initialUri;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            if (enforceWhitelist && !isAllowedDownloadUrl(currentUri.toString())) {
                throw new IOException("허용되지 않은 다운로드 URL입니다: " + currentUri);
            }
            HttpRequest req = HttpRequest.newBuilder(currentUri)
                    .timeout(Duration.ofSeconds(30))
                    .header("User-Agent", "CinemaMod-Fabric-26.3/" + getCurrentVersion())
                    .header("Accept", "application/octet-stream")
                    .GET()
                    .build();
            HttpResponse<InputStream> resp = client.send(req, HttpResponse.BodyHandlers.ofInputStream());
            int status = resp.statusCode();
            if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                String location = resp.headers().firstValue("Location").orElse("");
                try {
                    resp.body().close();
                } catch (IOException ignored) {
                }
                if (location.isBlank()) {
                    throw new IOException("리다이렉트 Location 헤더가 비어 있습니다.");
                }
                currentUri = currentUri.resolve(location.trim());
                if (enforceWhitelist && !isAllowedDownloadUrl(currentUri.toString())) {
                    throw new IOException("리다이렉트 대상이 허용 목록에 없습니다: " + currentUri);
                }
                continue;
            }
            return resp;
        }
        throw new IOException("리다이렉트 횟수 초과");
    }

    private static void verifyCinemaModJar(Path jarPath) throws IOException {
        try (ZipFile zip = new ZipFile(jarPath.toFile())) {
            ZipEntry entry = zip.getEntry("fabric.mod.json");
            if (entry == null) {
                throw new IOException("JAR 내부에 fabric.mod.json이 없습니다.");
            }
            try (InputStreamReader reader = new InputStreamReader(zip.getInputStream(entry), StandardCharsets.UTF_8)) {
                JsonElement el = JsonParser.parseReader(reader);
                if (!el.isJsonObject()) {
                    throw new IOException("fabric.mod.json 형식이 올바르지 않습니다.");
                }
                String modId = getJsonString(el.getAsJsonObject(), "id");
                if (!CinemaMod.MODID.equals(modId)) {
                    throw new IOException("잘못된 모드 ID입니다: " + modId);
                }
            }
        }
    }

    public static void requestExitAndApplyUpdate() {
        if (autoUpdateStatus != AutoUpdateStatus.STAGED_READY) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.execute(mc::stop);
        }
    }

    public static void launchStagedSwapIfPending() {
        if (autoUpdateStatus != AutoUpdateStatus.STAGED_READY) {
            return;
        }
        Path staged = stagedJarPath;
        if (staged == null || !Files.isRegularFile(staged)) {
            return;
        }
        if (!SWAP_LAUNCHED.compareAndSet(false, true)) {
            return;
        }

        Path modsDir = stagedModsDir != null ? stagedModsDir : resolveModsDir();
        if (modsDir == null) {
            CinemaMod.LOGGER.warning("[CinemaMod] Cannot launch update swap: mods directory unavailable");
            return;
        }
        String assetName = (downloadAssetName != null && !downloadAssetName.isBlank())
                ? downloadAssetName
                : staged.getFileName().toString().replaceFirst("\\.staged$", "");
        Path currentJar = currentModJarPath != null ? currentModJarPath : resolveCurrentModJar();

        try {
            String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
            if (os.contains("win")) {
                Path updateDir = staged.getParent() != null ? staged.getParent() : modsDir.resolve(".cinemamod-update");
                Files.createDirectories(updateDir);
                Path scriptPath = updateDir.resolve("apply-update.ps1");
                long pid = ProcessHandle.current().pid();
                writeWindowsSwapScript(scriptPath, pid, modsDir, staged, assetName, currentJar);

                new ProcessBuilder(
                        "powershell.exe",
                        "-NoProfile",
                        "-ExecutionPolicy", "Bypass",
                        "-WindowStyle", "Hidden",
                        "-File", scriptPath.toAbsolutePath().toString()
                )
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .start();
                CinemaMod.LOGGER.info("[CinemaMod] Launched Windows update swap helper for PID " + pid);
            } else {
                applyPosixSwap(modsDir, staged, assetName, currentJar);
            }
        } catch (Throwable t) {
            CinemaMod.LOGGER.warning("[CinemaMod] Failed to launch staged update swap: " + t.getMessage());
        }
    }

    public static void writeWindowsSwapScript(
            Path scriptPath,
            long pid,
            Path modsDir,
            Path stagedJar,
            String assetName,
            Path currentJar
    ) {
        try {
            if (scriptPath.getParent() != null) {
                Files.createDirectories(scriptPath.getParent());
            }
            Path updateDir = stagedJar.getParent() != null ? stagedJar.getParent() : modsDir.resolve(".cinemamod-update");
            Path backupDir = updateDir.resolve("backup");
            Path targetJar = modsDir.resolve(assetName);

            String psModsDir = escapePsSingleQuoted(modsDir.toAbsolutePath().toString());
            String psUpdateDir = escapePsSingleQuoted(updateDir.toAbsolutePath().toString());
            String psBackupDir = escapePsSingleQuoted(backupDir.toAbsolutePath().toString());
            String psStagedJar = escapePsSingleQuoted(stagedJar.toAbsolutePath().toString());
            String psTargetJar = escapePsSingleQuoted(targetJar.toAbsolutePath().toString());
            String psCurrentJar = currentJar != null ? escapePsSingleQuoted(currentJar.toAbsolutePath().toString()) : "";

            StringBuilder sb = new StringBuilder();
            sb.append("$ErrorActionPreference = 'Stop'\n");
            sb.append("$targetPid = ").append(pid).append("\n");
            sb.append("$modsDir = '").append(psModsDir).append("'\n");
            sb.append("$updateDir = '").append(psUpdateDir).append("'\n");
            sb.append("$backupDir = '").append(psBackupDir).append("'\n");
            sb.append("$stagedJar = '").append(psStagedJar).append("'\n");
            sb.append("$targetJar = '").append(psTargetJar).append("'\n");
            sb.append("$currentJar = '").append(psCurrentJar).append("'\n");
            sb.append("\n");
            sb.append("for ($i = 0; $i -lt 240; $i++) {\n");
            sb.append("    if (-not (Get-Process -Id $targetPid -ErrorAction SilentlyContinue)) { break }\n");
            sb.append("    Start-Sleep -Milliseconds 250\n");
            sb.append("}\n");
            sb.append("Start-Sleep -Milliseconds 300\n");
            sb.append("\n");
            sb.append("function Wait-FileUnlocked([string]$filePath) {\n");
            sb.append("    for ($r = 0; $r -lt 40; $r++) {\n");
            sb.append("        if (-not (Test-Path -LiteralPath $filePath)) { return }\n");
            sb.append("        try {\n");
            sb.append("            $stream = [System.IO.File]::Open($filePath, 'Open', 'ReadWrite', 'None')\n");
            sb.append("            $stream.Close()\n");
            sb.append("            return\n");
            sb.append("        } catch {\n");
            sb.append("            Start-Sleep -Milliseconds 250\n");
            sb.append("        }\n");
            sb.append("    }\n");
            sb.append("}\n");
            sb.append("\n");
            sb.append("if (-not (Test-Path -LiteralPath $stagedJar)) { exit 1 }\n");
            sb.append("New-Item -ItemType Directory -Path $backupDir -Force | Out-Null\n");
            sb.append("\n");
            sb.append("$oldJars = @(Get-ChildItem -LiteralPath $modsDir -Filter 'cinemamod-*.jar' -File -ErrorAction SilentlyContinue)\n");
            sb.append("foreach ($jar in $oldJars) {\n");
            sb.append("    Wait-FileUnlocked $jar.FullName\n");
            sb.append("    $dest = Join-Path $backupDir $jar.Name\n");
            sb.append("    Move-Item -LiteralPath $jar.FullName -Destination $dest -Force\n");
            sb.append("}\n");
            sb.append("\n");
            sb.append("if ($currentJar -ne '' -and (Test-Path -LiteralPath $currentJar)) {\n");
            sb.append("    $curParent = Split-Path -Parent $currentJar\n");
            sb.append("    if ($curParent -eq $modsDir) {\n");
            sb.append("        Wait-FileUnlocked $currentJar\n");
            sb.append("        $curDest = Join-Path $backupDir (Split-Path -Leaf $currentJar)\n");
            sb.append("        Move-Item -LiteralPath $currentJar -Destination $curDest -Force\n");
            sb.append("    }\n");
            sb.append("}\n");
            sb.append("\n");
            sb.append("Move-Item -LiteralPath $stagedJar -Destination $targetJar -Force\n");
            sb.append("Get-ChildItem -LiteralPath $updateDir -Filter '*.part' -File -ErrorAction SilentlyContinue | Remove-Item -Force -ErrorAction SilentlyContinue\n");
            sb.append("Remove-Item -LiteralPath $PSCommandPath -Force -ErrorAction SilentlyContinue\n");

            Files.writeString(scriptPath, sb.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void applyPosixSwap(Path modsDir, Path stagedJar, String assetName, Path currentJar) throws IOException {
        Path updateDir = stagedJar.getParent() != null ? stagedJar.getParent() : modsDir.resolve(".cinemamod-update");
        Path backupDir = updateDir.resolve("backup");
        Files.createDirectories(backupDir);

        try (DirectoryStream<Path> stream = Files.newDirectoryStream(modsDir, "cinemamod-*.jar")) {
            for (Path jar : stream) {
                if (Files.isRegularFile(jar)) {
                    Files.move(jar, backupDir.resolve(jar.getFileName()), StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
        if (currentJar != null && Files.isRegularFile(currentJar)
                && modsDir.toAbsolutePath().normalize().equals(currentJar.toAbsolutePath().normalize().getParent())) {
            Files.move(currentJar, backupDir.resolve(currentJar.getFileName()), StandardCopyOption.REPLACE_EXISTING);
        }

        Path targetJar = modsDir.resolve(assetName);
        try {
            Files.move(stagedJar, targetJar, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(stagedJar, targetJar, StandardCopyOption.REPLACE_EXISTING);
        }

        try (DirectoryStream<Path> parts = Files.newDirectoryStream(updateDir, "*.part")) {
            for (Path part : parts) {
                Files.deleteIfExists(part);
            }
        }
        CinemaMod.LOGGER.info("[CinemaMod] Applied POSIX update swap -> " + targetJar);
    }

    private static String escapePsSingleQuoted(String value) {
        return value == null ? "" : value.replace("'", "''");
    }

    private static void registerShutdownHookOnce() {
        if (SHUTDOWN_HOOK_REGISTERED.compareAndSet(false, true)) {
            Runtime.getRuntime().addShutdownHook(new Thread(
                    UpdateChecker::launchStagedSwapIfPending,
                    "CinemaMod-UpdateSwapHook"
            ));
        }
    }

    private static Path resolveModsDir() {
        try {
            Path gameDir = FabricLoader.getInstance().getGameDir();
            if (gameDir != null) {
                return gameDir.resolve("mods");
            }
        } catch (Throwable ignored) {
        }
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.gameDirectory != null) {
                return mc.gameDirectory.toPath().resolve("mods");
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Path resolveCurrentModJar() {
        try {
            Optional<ModContainer> containerOpt = FabricLoader.getInstance().getModContainer(CinemaMod.MODID);
            if (containerOpt.isPresent()) {
                ModOrigin origin = containerOpt.get().getOrigin();
                if (origin != null && origin.getKind() == ModOrigin.Kind.PATH) {
                    for (Path p : origin.getPaths()) {
                        if (p != null && Files.isRegularFile(p)
                                && p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar")) {
                            return p;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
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

        MutableComponent msg = Component.literal("[CinemaMod] ")
                .withStyle(ChatFormatting.RED, ChatFormatting.BOLD)
                .append(Component.translatable("gui.cinemamod.update.chat_available", latestVersion, getCurrentVersion())
                        .withStyle(ChatFormatting.YELLOW));

        if (canAutoUpdate()) {
            MutableComponent autoBtn = Component.literal("[지금 자동 업데이트]")
                    .withStyle(style -> style
                            .withColor(ChatFormatting.GREEN)
                            .withUnderlined(true)
                            .withClickEvent(new ClickEvent.RunCommand("/cmclient update"))
                            .withHoverEvent(new HoverEvent.ShowText(Component.literal("클릭하여 " + downloadAssetName + " 다운로드"))));

            MutableComponent releaseBtn = Component.literal("[릴리스 페이지]")
                    .withStyle(style -> {
                        var s = style.withColor(ChatFormatting.AQUA).withUnderlined(true);
                        try {
                            s = s.withClickEvent(new ClickEvent.OpenUrl(URI.create(releaseUrl)));
                            s = s.withHoverEvent(new HoverEvent.ShowText(Component.literal(releaseUrl)));
                        } catch (Throwable ignored) {
                        }
                        return s;
                    });

            msg.append(Component.literal(" "))
                    .append(autoBtn)
                    .append(Component.literal(" "))
                    .append(releaseBtn);
        } else {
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
            msg.append(Component.literal(" ")).append(link);
        }

        client.player.sendSystemMessage(msg);
    }

    private static void sendStagedReadyChatNotification() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        mc.execute(() -> {
            if (mc.player == null) {
                return;
            }
            MutableComponent restartBtn = Component.literal("[지금 게임 종료 후 자동 교체]")
                    .withStyle(style -> style
                            .withColor(ChatFormatting.GREEN)
                            .withBold(true)
                            .withUnderlined(true)
                            .withClickEvent(new ClickEvent.RunCommand("/cmclient update-restart"))
                            .withHoverEvent(new HoverEvent.ShowText(Component.literal("게임을 종료하고 새 버전으로 자동 교체합니다"))));

            MutableComponent msg = Component.literal("[CinemaMod] ")
                    .withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD)
                    .append(Component.literal("업데이트 파일 검증 완료! (" + downloadAssetName + ") ")
                            .withStyle(ChatFormatting.YELLOW))
                    .append(restartBtn);
            mc.player.sendSystemMessage(msg);
        });
    }

    private static String getJsonString(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) {
            return "";
        }
        return obj.get(key).getAsString().trim();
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
