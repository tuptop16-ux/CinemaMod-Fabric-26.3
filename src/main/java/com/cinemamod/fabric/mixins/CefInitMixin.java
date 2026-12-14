package com.cinemamod.fabric.mixins;

import com.cinemamod.fabric.CinemaMod;
import com.cinemamod.fabric.cef.CefUtil;
import com.cinemamod.fabric.cef.Platform;
import net.minecraft.client.main.Main;
import org.cef.SystemBootstrap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Scanner;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Loads JCEF native libraries, cleans lingering orphan CEF processes/locks,
 * and initializes CEF at the earliest point of Minecraft bootstrap.
 */
@Mixin(Main.class)
public class CefInitMixin {

    private static final String[] CEF_HELPER_MARKERS = {
            "jcef_helper",
            "jcef helper"
    };

    private static final String[] CEF_LOCK_FILES = {
            "SingletonLock",
            "SingletonCookie",
            "SingletonSocket",
            "LOCK"
    };

    private static void setUnixExecutable(File file) {
        Set<PosixFilePermission> perms = new HashSet<>();
        perms.add(PosixFilePermission.OWNER_READ);
        perms.add(PosixFilePermission.OWNER_WRITE);
        perms.add(PosixFilePermission.OWNER_EXECUTE);
        try {
            Files.setPosixFilePermissions(file.toPath(), perms);
        } catch (IOException ignored) {
        }
    }

    private static String readResourceString(URL url) throws IOException {
        if (url == null) return "";
        try (InputStream in = url.openStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).trim();
        }
    }

    private static void killLingeringCefProcesses() {
        long selfPid = ProcessHandle.current().pid();
        try {
            ProcessHandle.allProcesses().forEach(handle -> {
                try {
                    if (handle.pid() == selfPid || !handle.isAlive()) {
                        return;
                    }
                    if (!isCefHelper(handle)) {
                        return;
                    }
                    if (isOrphan(handle)) {
                        CinemaMod.LOGGER.warning("[CinemaMod] Terminating lingering orphan CEF helper PID " + handle.pid());
                        handle.destroy();
                        try {
                            Thread.sleep(50);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                        }
                        if (handle.isAlive()) {
                            handle.destroyForcibly();
                        }
                    }
                } catch (Throwable ignored) {
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private static boolean isCefHelper(ProcessHandle handle) {
        ProcessHandle.Info info = handle.info();
        Optional<String> cmd = info.command();
        if (cmd.isPresent()) {
            String lower = cmd.get().toLowerCase(Locale.ROOT);
            for (String marker : CEF_HELPER_MARKERS) {
                if (lower.contains(marker)) {
                    return true;
                }
            }
        }
        Optional<String> cmdLine = info.commandLine();
        if (cmdLine.isPresent()) {
            String lower = cmdLine.get().toLowerCase(Locale.ROOT);
            for (String marker : CEF_HELPER_MARKERS) {
                if (lower.contains(marker)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isOrphan(ProcessHandle handle) {
        Optional<ProcessHandle> parent = handle.parent();
        return parent.isEmpty() || !parent.get().isAlive();
    }

    private static void cleanupLockFilesInDir(File dir) {
        if (dir == null || !dir.isDirectory()) return;
        for (String name : CEF_LOCK_FILES) {
            File f = new File(dir, name);
            if (f.exists()) {
                for (int attempt = 0; attempt < 5; attempt++) {
                    if (f.delete() || !f.exists()) {
                        break;
                    }
                    try {
                        Thread.sleep(100);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }
    }

    private static void cleanupStaleInstances(File librariesDir) {
        cleanupLockFilesInDir(librariesDir);
        File[] children = librariesDir.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (!child.isDirectory() || !child.getName().startsWith("instance-")) {
                continue;
            }
            String pidStr = child.getName().substring("instance-".length());
            boolean alive = false;
            try {
                long pid = Long.parseLong(pidStr);
                alive = ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false);
            } catch (NumberFormatException ignored) {
            }
            if (!alive) {
                cleanupLockFilesInDir(child);
                try (Stream<java.nio.file.Path> walk = Files.walk(child.toPath())) {
                    walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException ignored) {
                        }
                    });
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static File setupLibraryPath(Platform platform) throws IOException {
        File cefPlatformDir = new File("../build/cef/" + platform.getNormalizedName());
        if (cefPlatformDir.exists()) {
            System.setProperty("jcef.path", cefPlatformDir.getCanonicalPath());
            return cefPlatformDir.getCanonicalFile();
        }

        File cinemaModLibrariesDir = new File("mods/cinemamod-libraries");
        if (!cinemaModLibrariesDir.exists()) {
            cinemaModLibrariesDir.mkdirs();
        }
        System.setProperty("jcef.path", cinemaModLibrariesDir.getCanonicalPath());

        killLingeringCefProcesses();
        cleanupStaleInstances(cinemaModLibrariesDir);

        ClassLoader cl = CefInitMixin.class.getClassLoader();
        URL cefManifestURL = cl.getResource("cef/manifest.txt");
        if (cefManifestURL == null) {
            return cinemaModLibrariesDir.getCanonicalFile();
        }

        URL bundleVersionURL = cl.getResource("cef/.bundle-version");
        String targetBundleVersion = readResourceString(bundleVersionURL);
        if (targetBundleVersion.isEmpty()) {
            targetBundleVersion = "cinemamod-26.3-jcef150";
        }

        File localVersionFile = new File(cinemaModLibrariesDir, ".bundle-version");
        String existingBundleVersion = localVersionFile.exists()
                ? Files.readString(localVersionFile.toPath(), StandardCharsets.UTF_8).trim()
                : "";
        boolean forceOverwrite = !targetBundleVersion.equals(existingBundleVersion);

        try (InputStream cefManifestInputStream = cefManifestURL.openStream();
             Scanner scanner = new Scanner(cefManifestInputStream, StandardCharsets.UTF_8)) {
            while (scanner.hasNextLine()) {
                String line = scanner.nextLine().trim();
                if (line.isEmpty()) continue;
                String[] parts = line.split(" {2}", 2);
                String relFilePath = parts.length == 2 ? parts[1].trim() : line;
                if (relFilePath.startsWith("instance-")) {
                    continue;
                }
                URL cefResourceURL = cl.getResource("cef/" + relFilePath);
                if (cefResourceURL == null) {
                    continue;
                }

                File cefResourceFile = new File(cinemaModLibrariesDir, relFilePath);
                if (cefResourceFile.exists() && !forceOverwrite) {
                    continue;
                }

                if (cefResourceFile.getParentFile() != null) {
                    cefResourceFile.getParentFile().mkdirs();
                }
                try (InputStream cefResourceInputStream = cefResourceURL.openStream()) {
                    Files.copy(cefResourceInputStream, cefResourceFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
                if (platform.isLinux()) {
                    if (cefResourceFile.getName().contains("chrome-sandbox")
                            || cefResourceFile.getName().contains("jcef_helper")) {
                        setUnixExecutable(cefResourceFile);
                    }
                }
            }
        }

        Files.writeString(localVersionFile.toPath(), targetBundleVersion, StandardCharsets.UTF_8);
        return cinemaModLibrariesDir.getCanonicalFile();
    }

    @Inject(at = @At("HEAD"), method = "main", remap = false)
    private static void cefInit(String[] args, CallbackInfo info) {
        System.setProperty("java.awt.headless", "false");
        Platform platform = Platform.getPlatform();

        File librariesDir;
        try {
            librariesDir = setupLibraryPath(platform);
        } catch (IOException e) {
            throw new RuntimeException("Failed to setup CinemaMod JCEF libraries", e);
        }

        final File nativeDir = librariesDir;
        SystemBootstrap.setLoader(libName -> {
            File mapped = new File(nativeDir, System.mapLibraryName(libName));
            if (mapped.exists()) {
                System.load(mapped.getAbsolutePath());
            } else {
                System.loadLibrary(libName);
            }
        });

        if (platform.isLinux()) {
            try {
                System.loadLibrary("jawt");
            } catch (Throwable ignored) {
            }
        }

        if (platform.isLinux() || platform.isWindows()) {
            if (CefUtil.init()) {
                CinemaMod.LOGGER.info("Chromium Embedded Framework initialized (JCEF 150)");
            } else {
                CinemaMod.LOGGER.warning("Could not initialize Chromium Embedded Framework");
            }
        }
    }

}
