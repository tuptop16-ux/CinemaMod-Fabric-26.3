package com.cinemamod.fabric;

import com.cinemamod.fabric.util.UpdateChecker;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class UpdateCheckerAutoUpdateTest {

    private static byte[] buildJarBytes(String modId) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.putNextEntry(new ZipEntry("fabric.mod.json"));
            String json = "{\"schemaVersion\":1,\"id\":\"" + modId + "\",\"version\":\"26.3.6\"}";
            zos.write(json.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        return baos.toByteArray();
    }

    private static String sha256Hex(byte[] data) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
    }

    private static boolean invokeDownloadAndStage(
            URI uri,
            Path updateDir,
            String assetName,
            long expectedSize,
            String expectedSha256
    ) throws Exception {
        Method m = UpdateChecker.class.getDeclaredMethod(
                "downloadAndStageForTest",
                URI.class, Path.class, String.class, long.class, String.class
        );
        m.setAccessible(true);
        return (boolean) m.invoke(null, uri, updateDir, assetName, expectedSize, expectedSha256);
    }

    @Test
    void testIsAllowedDownloadUrlWhitelist() {
        assertTrue(UpdateChecker.isAllowedDownloadUrl(
                "https://github.com/tuptop16-ux/CinemaMod-Fabric-26.3/releases/download/v26.3.6/cinemamod.jar"));
        assertTrue(UpdateChecker.isAllowedDownloadUrl(
                "https://objects.githubusercontent.com/github-production-release-asset/asset.jar"));
        assertTrue(UpdateChecker.isAllowedDownloadUrl(
                "https://release-assets.githubusercontent.com/github-production-release-asset/asset.jar"));

        assertFalse(UpdateChecker.isAllowedDownloadUrl(
                "http://github.com/tuptop16-ux/CinemaMod-Fabric-26.3/releases/download/v26.3.6/cinemamod.jar"));
        assertFalse(UpdateChecker.isAllowedDownloadUrl("https://evil.example.com/cinemamod.jar"));
        assertFalse(UpdateChecker.isAllowedDownloadUrl("https://github.com.evil.com/cinemamod.jar"));
        assertFalse(UpdateChecker.isAllowedDownloadUrl("https://user@github.com/foo/bar.jar"));
        assertFalse(UpdateChecker.isAllowedDownloadUrl("https://github.com:8443/foo/bar.jar"));
        assertFalse(UpdateChecker.isAllowedDownloadUrl(null));
        assertFalse(UpdateChecker.isAllowedDownloadUrl(""));
    }

    @Test
    void testDownloadAndStageVerificationCases(@TempDir Path tempDir) throws Exception {
        byte[] validJar = buildJarBytes("cinemamod");
        String validHash = sha256Hex(validJar);
        byte[] wrongIdJar = buildJarBytes("other_mod");
        String wrongIdHash = sha256Hex(wrongIdJar);
        byte[] corruptBytes = "NOT_A_ZIP_FILE_AT_ALL".getBytes(StandardCharsets.UTF_8);
        String corruptHash = sha256Hex(corruptBytes);

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/valid.jar", ex -> {
            ex.sendResponseHeaders(200, validJar.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(validJar);
            }
        });
        server.createContext("/wrong-id.jar", ex -> {
            ex.sendResponseHeaders(200, wrongIdJar.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(wrongIdJar);
            }
        });
        server.createContext("/corrupt.jar", ex -> {
            ex.sendResponseHeaders(200, corruptBytes.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(corruptBytes);
            }
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            String base = "http://127.0.0.1:" + port;

            // 1. Valid JAR + exact size & SHA-256 -> true and .staged created
            Path dir1 = tempDir.resolve("case1");
            boolean ok1 = invokeDownloadAndStage(
                    URI.create(base + "/valid.jar"),
                    dir1,
                    "cinemamod-26.3.6-windows_amd64.jar",
                    validJar.length,
                    validHash
            );
            assertTrue(ok1);
            assertEquals(UpdateChecker.AutoUpdateStatus.STAGED_READY, UpdateChecker.getAutoUpdateStatus());
            Path staged1 = dir1.resolve("cinemamod-26.3.6-windows_amd64.jar.staged");
            assertTrue(Files.isRegularFile(staged1));
            assertArrayEquals(validJar, Files.readAllBytes(staged1));

            // 2. SHA-256 mismatch -> false and .staged not created
            Path dir2 = tempDir.resolve("case2");
            boolean ok2 = invokeDownloadAndStage(
                    URI.create(base + "/valid.jar"),
                    dir2,
                    "cinemamod-26.3.6-windows_amd64.jar",
                    validJar.length,
                    "0".repeat(64)
            );
            assertFalse(ok2);
            assertEquals(UpdateChecker.AutoUpdateStatus.FAILED, UpdateChecker.getAutoUpdateStatus());
            assertFalse(Files.exists(dir2.resolve("cinemamod-26.3.6-windows_amd64.jar.staged")));

            // 3a. Corrupted ZIP -> false
            Path dir3a = tempDir.resolve("case3a");
            boolean ok3a = invokeDownloadAndStage(
                    URI.create(base + "/corrupt.jar"),
                    dir3a,
                    "cinemamod-26.3.6-windows_amd64.jar",
                    corruptBytes.length,
                    corruptHash
            );
            assertFalse(ok3a);
            assertFalse(Files.exists(dir3a.resolve("cinemamod-26.3.6-windows_amd64.jar.staged")));

            // 3b. Wrong mod id ("other_mod") -> false
            Path dir3b = tempDir.resolve("case3b");
            boolean ok3b = invokeDownloadAndStage(
                    URI.create(base + "/wrong-id.jar"),
                    dir3b,
                    "cinemamod-26.3.6-windows_amd64.jar",
                    wrongIdJar.length,
                    wrongIdHash
            );
            assertFalse(ok3b);
            assertFalse(Files.exists(dir3b.resolve("cinemamod-26.3.6-windows_amd64.jar.staged")));

            // 4. Size mismatch -> false
            Path dir4 = tempDir.resolve("case4");
            boolean ok4 = invokeDownloadAndStage(
                    URI.create(base + "/valid.jar"),
                    dir4,
                    "cinemamod-26.3.6-windows_amd64.jar",
                    validJar.length + 128L,
                    validHash
            );
            assertFalse(ok4);
            assertFalse(Files.exists(dir4.resolve("cinemamod-26.3.6-windows_amd64.jar.staged")));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void testWriteWindowsSwapScriptEscapingAndCommands(@TempDir Path tempDir) throws Exception {
        Path specialRoot = tempDir.resolve("한글 경로 '테스트' 폴더");
        Path modsDir = specialRoot.resolve("mods");
        Path updateDir = modsDir.resolve(".cinemamod-update");
        Path stagedJar = updateDir.resolve("cinemamod-26.3.6-windows_amd64.jar.staged");
        Path currentJar = modsDir.resolve("cinemamod-26.3.5-windows_amd64.jar");
        Path scriptPath = updateDir.resolve("apply-update.ps1");

        UpdateChecker.writeWindowsSwapScript(
                scriptPath,
                98765L,
                modsDir,
                stagedJar,
                "cinemamod-26.3.6-windows_amd64.jar",
                currentJar
        );

        assertTrue(Files.isRegularFile(scriptPath));
        String ps = Files.readString(scriptPath, StandardCharsets.UTF_8);

        assertTrue(ps.contains("$targetPid = 98765"));
        assertTrue(ps.contains("한글 경로 ''테스트'' 폴더"),
                "Single quotes in PowerShell single-quoted strings must be escaped as ''");
        assertTrue(ps.contains("Get-Process -Id $targetPid"),
                "Script must wait for target PID to exit");
        assertTrue(ps.contains("-LiteralPath $stagedJar"));
        assertTrue(ps.contains("-LiteralPath $modsDir"));
        assertTrue(ps.contains("Join-Path $backupDir"));
        assertTrue(ps.contains("Move-Item -LiteralPath $jar.FullName -Destination $dest -Force"));
        assertTrue(ps.contains("Move-Item -LiteralPath $stagedJar -Destination $targetJar -Force"));
    }
}
