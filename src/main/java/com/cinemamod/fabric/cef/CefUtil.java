package com.cinemamod.fabric.cef;

import com.cinemamod.fabric.CinemaMod;
import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.VideoSettings;
import com.cinemamod.fabric.screen.Screen;
import org.cef.CefApp;
import org.cef.CefClient;
import org.cef.CefSettings;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.browser.CefMessageRouter;
import org.cef.callback.CefCommandLine;
import org.cef.callback.CefSchemeRegistrar;
import org.cef.handler.CefAppHandlerAdapter;
import org.cef.handler.CefDisplayHandlerAdapter;
import org.cef.handler.CefLifeSpanHandlerAdapter;
import org.cef.handler.CefLoadHandlerAdapter;
import org.cef.handler.CefMessageRouterHandler;
import org.cef.handler.CefRequestHandlerAdapter;

import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;

public final class CefUtil {

    private static final int MAX_STARTUP_ATTEMPTS = 3;
    private static final long RETRY_DELAY_MS = 2000L;
    private static final String TELEMETRY_PREFIX = "[CINEMA_STATE]";
    private static final boolean DEBUG_JS = Boolean.getBoolean("cinemamod.debug.js");
    private static final String DISABLE_FEATURES_VALUE =
            "MediaSessionService,CalculateNativeWinOcclusion,IntensiveWakeUpThrottling";
    private static final int MAX_NOISY_LOGS_PER_SEC = 2;
    private static final long DUPLICATE_SUPPRESS_WINDOW_MS = 10_000L;
    private static final String[] LOCK_FILE_NAMES = {
            "SingletonLock",
            "SingletonCookie",
            "SingletonSocket",
            "LOCK"
    };

    private CefUtil() {}

    private static volatile boolean init;
    private static final AtomicBoolean DISPOSED = new AtomicBoolean(false);
    private static final AtomicBoolean SHUTDOWN_HOOK_ADDED = new AtomicBoolean(false);
    private static final CompletableFuture<Void> CEF_READY = new CompletableFuture<>();
    private static final AtomicLong SUPPRESSED_CONSOLE_COUNT = new AtomicLong(0L);
    private static final AtomicInteger RENDERER_TERMINATION_COUNT = new AtomicInteger(0);

    private static CefApp cefAppInstance;
    private static CefClient cefClientInstance;
    private static CefClient uiCefClientInstance;
    private static CefMessageRouter uiMessageRouter;
    private static volatile String uiBaseUrl = CinemaUiSchemeHandlerFactory.BASE_URL;
    private static volatile Runnable uiLoadEndListener;
    private static volatile BiConsumer<Integer, String> uiLoadErrorListener;
    private static volatile Runnable uiRendererTerminatedListener;

    private static FileChannel profileLockChannel;
    private static FileLock profileLock;

    // Rate limiter state for noisy CSP/WebGPU console messages
    private static final Object CONSOLE_RATE_LOCK = new Object();
    private static long noisyWindowStartMs = 0L;
    private static int noisyCountInWindow = 0;
    private static String lastNoisyMessage = null;
    private static long lastNoisyMessageMs = 0L;

    public static synchronized boolean init() {
        if (init) {
            return true;
        }
        DISPOSED.set(false);
        try {
            File jcefDir = new File(System.getProperty("jcef.path", "mods/cinemamod-libraries")).getCanonicalFile();
            File instanceDir = resolveUserDataDir(jcefDir);

            VideoSettings earlySettings = VideoSettings.loadEarlyForCef();
            boolean hwAccel = earlySettings.isHardwareAcceleration();
            boolean adguardDns = earlySettings.isAdguardDns();
            String lang = earlySettings.getBrowserLanguage();

            CefDnsHelper.applyAdguardDns(instanceDir.toPath(), adguardDns);

            List<String> switchList = new ArrayList<>();
            if (!hwAccel) {
                switchList.add("--disable-gpu");
                switchList.add("--disable-gpu-compositing");
            } else {
                switchList.add("--enable-widevine-cdm");
            }
            switchList.add("--autoplay-policy=no-user-gesture-required");
            switchList.add("--disable-web-security");
            switchList.add("--disable-background-timer-throttling");
            switchList.add("--disable-backgrounding-occluded-windows");
            switchList.add("--disable-renderer-backgrounding");
            switchList.add("--disable-features=" + DISABLE_FEATURES_VALUE);
            switchList.add("--lang=" + lang);
            switchList.add("--accept-lang=" + lang + ",en-US;q=0.9,en;q=0.8");
            switchList.add("--user-data-dir=" + instanceDir.getAbsolutePath());

            String[] cefSwitches = switchList.toArray(new String[0]);
            CinemaMod.LOGGER.info("[CinemaMod] CEF switches (hwAccel=" + hwAccel
                    + ", adguardDns=" + adguardDns
                    + ", lang=" + lang
                    + ", userDataDir=" + instanceDir.getName() + ")");

            // Must register AppHandler (custom schemes + command line flags) BEFORE CefApp.startup(...)
            try {
                CefApp.addAppHandler(new CefAppHandlerAdapter(cefSwitches) {
                    @Override
                    public void onBeforeCommandLineProcessing(String processType, CefCommandLine commandLine) {
                        if (commandLine == null) {
                            return;
                        }
                        ensureSwitchWithValue(commandLine, "autoplay-policy", "no-user-gesture-required");
                        ensureSwitch(commandLine, "disable-web-security");
                        ensureSwitch(commandLine, "disable-background-timer-throttling");
                        ensureSwitch(commandLine, "disable-backgrounding-occluded-windows");
                        ensureSwitch(commandLine, "disable-renderer-backgrounding");
                        ensureDisabledFeatures(commandLine);
                    }

                    @Override
                    public void onRegisterCustomSchemes(CefSchemeRegistrar registrar) {
                        try {
                            registrar.addCustomScheme(
                                    CinemaUiSchemeHandlerFactory.SCHEME,
                                    true,  // isStandard
                                    true,  // isLocal
                                    false, // isDisplayIsolated
                                    true,  // isSecure
                                    true,  // isCorsEnabled
                                    false, // isCspBypassing
                                    true   // isFetchEnabled
                            );
                        } catch (Throwable t) {
                            CinemaMod.LOGGER.warning("[CinemaMod] Failed to register cinemamod:// scheme: " + t.getMessage());
                        }
                    }
                });
            } catch (Throwable t) {
                CinemaMod.LOGGER.warning("[CinemaMod] Could not add CefAppHandler: " + t.getMessage());
            }

            boolean started = false;
            for (int attempt = 1; attempt <= MAX_STARTUP_ATTEMPTS; attempt++) {
                try {
                    if (CefApp.startup(cefSwitches)) {
                        started = true;
                        break;
                    }
                    CinemaMod.LOGGER.warning("[CinemaMod] CefApp.startup() returned false on attempt " + attempt);
                } catch (Throwable t) {
                    CinemaMod.LOGGER.warning("[CinemaMod] CefApp.startup() threw on attempt " + attempt + ": " + t.getMessage());
                }
                if (attempt < MAX_STARTUP_ATTEMPTS) {
                    try {
                        Thread.sleep(RETRY_DELAY_MS);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }

            if (!started) {
                CinemaMod.LOGGER.warning("[CinemaMod] CefApp.startup() failed after " + MAX_STARTUP_ATTEMPTS + " attempts.");
                releaseProfileLock();
                return false;
            }

            CefSettings cefSettings = new CefSettings();
            cefSettings.windowless_rendering_enabled = true;
            cefSettings.no_sandbox = true;
            cefSettings.cache_path = instanceDir.getAbsolutePath();
            cefSettings.resources_dir_path = jcefDir.getAbsolutePath();
            cefSettings.locale = lang;
            File localesDir = new File(jcefDir, "locales");
            if (localesDir.exists()) {
                cefSettings.locales_dir_path = localesDir.getAbsolutePath();
            }
            File helperExe = new File(jcefDir, "jcef_helper.exe");
            if (helperExe.exists()) {
                cefSettings.browser_subprocess_path = helperExe.getAbsolutePath();
            }
            // Alpha=0 so transparent HTML5 UI OSR renders true transparency.
            // World video screens remain opaque because CefBrowserCinemaRenderer forces A=255 when transparent=false.
            cefSettings.background_color = cefSettings.new ColorType(0, 0, 0, 0);

            cefAppInstance = CefApp.getInstance(cefSwitches, cefSettings, jcefDir);
            cefAppInstance.onInitialization(state -> {
                if (state == CefApp.CefAppState.INITIALIZED) {
                    CEF_READY.complete(null);
                }
            });
            if (CefApp.getState() == CefApp.CefAppState.INITIALIZED) {
                CEF_READY.complete(null);
            }

            // Register custom scheme handler for bundled UI; fall back to loopback HTTP if registration fails
            boolean schemeOk = false;
            try {
                schemeOk = cefAppInstance.registerSchemeHandlerFactory(
                        CinemaUiSchemeHandlerFactory.SCHEME,
                        CinemaUiSchemeHandlerFactory.DOMAIN,
                        new CinemaUiSchemeHandlerFactory()
                );
            } catch (Throwable t) {
                CinemaMod.LOGGER.warning("[CinemaMod] registerSchemeHandlerFactory threw: " + t.getMessage());
            }
            if (schemeOk) {
                uiBaseUrl = CinemaUiSchemeHandlerFactory.BASE_URL;
                CinemaMod.LOGGER.info("[CinemaMod] Custom UI scheme registered: " + uiBaseUrl);
            } else {
                try {
                    uiBaseUrl = CinemaUiSchemeHandlerFactory.ensureLoopbackServer();
                } catch (Throwable t) {
                    CinemaMod.LOGGER.warning("[CinemaMod] Loopback HTTP fallback failed: " + t.getMessage());
                }
            }

            cefClientInstance = cefAppInstance.createClient();
            cefClientInstance.addLoadHandler(new CefBrowserCinemaLoadHandler());
            cefClientInstance.addLifeSpanHandler(new CefLifeSpanHandlerAdapter() {
                @Override
                public boolean doClose(CefBrowser browser) {
                    // Always allow immediate native destruction so audio never lingers
                    return false;
                }

                @Override
                public void onBeforeClose(CefBrowser browser) {
                    CefBrowserCinema.unregisterOwner(browser);
                    int id = browser != null ? browser.getIdentifier() : -1;
                    CinemaMod.LOGGER.info("[CinemaMod] Browser closed (id=" + id + ")");
                }
            });
            cefClientInstance.addRequestHandler(new CefRequestHandlerAdapter() {
                @Override
                public void onRenderProcessTerminated(
                        CefBrowser browser,
                        TerminationStatus status,
                        int errorCode,
                        String errorString
                ) {
                    RENDERER_TERMINATION_COUNT.incrementAndGet();
                    String statusName = status != null ? status.name() : "TS_ABNORMAL_TERMINATION";
                    String safeError = errorString != null ? errorString : "";
                    CinemaMod.LOGGER.warning("[CinemaMod] Renderer process terminated ("
                            + statusName + ", code=" + errorCode + "): " + safeError);
                    CefBrowserCinemaLoadHandler.runOnClientOrInline(() -> {
                        Screen screen = CefBrowserCinemaLoadHandler.resolveScreen(browser);
                        if (screen != null) {
                            screen.onRendererTerminated(statusName, errorCode, safeError);
                        }
                    });
                }
            });
            cefClientInstance.addDisplayHandler(new CefDisplayHandlerAdapter() {
                @Override
                public boolean onConsoleMessage(
                        CefBrowser browser,
                        CefSettings.LogSeverity level,
                        String message,
                        String source,
                        int line
                ) {
                    if (message != null && message.startsWith(TELEMETRY_PREFIX)) {
                        String payload = message.substring(TELEMETRY_PREFIX.length()).trim();
                        CefBrowserCinemaLoadHandler.runOnClientOrInline(() -> {
                            Screen screen = CefBrowserCinemaLoadHandler.resolveScreen(browser);
                            if (screen != null) {
                                screen.onJsPlaybackTelemetry(payload);
                            }
                        });
                        return true;
                    }
                    return handleConsoleMessage("[CinemaMod-JS]", level, message, source, line);
                }
            });

            // Isolated CefClient for HTML5 Cinema UI (never collides with world video LoadHandler)
            uiCefClientInstance = cefAppInstance.createClient();
            uiCefClientInstance.addLifeSpanHandler(new CefLifeSpanHandlerAdapter() {
                @Override
                public boolean doClose(CefBrowser browser) {
                    return false;
                }

                @Override
                public void onBeforeClose(CefBrowser browser) {
                    int id = browser != null ? browser.getIdentifier() : -1;
                    CinemaMod.LOGGER.info("[CinemaMod-UI] UI browser closed (id=" + id + ")");
                }
            });
            uiCefClientInstance.addRequestHandler(new CefRequestHandlerAdapter() {
                @Override
                public void onRenderProcessTerminated(
                        CefBrowser browser,
                        TerminationStatus status,
                        int errorCode,
                        String errorString
                ) {
                    RENDERER_TERMINATION_COUNT.incrementAndGet();
                    String statusName = status != null ? status.name() : "TS_ABNORMAL_TERMINATION";
                    CinemaMod.LOGGER.warning("[CinemaMod-UI] Renderer process terminated ("
                            + statusName + ", code=" + errorCode + "): " + errorString);
                    Runnable listener = uiRendererTerminatedListener;
                    if (listener != null) {
                        CefBrowserCinemaLoadHandler.runOnClientOrInline(listener);
                    }
                }
            });
            uiCefClientInstance.addLoadHandler(new CefLoadHandlerAdapter() {
                @Override
                public void onLoadEnd(CefBrowser browser, CefFrame frame, int httpStatusCode) {
                    if (frame != null && frame.isMain()) {
                        Runnable listener = uiLoadEndListener;
                        if (listener != null) {
                            listener.run();
                        }
                    }
                }

                @Override
                public void onLoadError(CefBrowser browser, CefFrame frame, ErrorCode errorCode, String errorText, String failedUrl) {
                    if (errorCode == ErrorCode.ERR_ABORTED) {
                        return;
                    }
                    CinemaMod.LOGGER.warning("[CinemaMod-UI] Load error " + errorCode + ": " + errorText + " (" + failedUrl + ")");
                    BiConsumer<Integer, String> listener = uiLoadErrorListener;
                    if (listener != null && (frame == null || frame.isMain())) {
                        int code = errorCode != null ? errorCode.getCode() : -1;
                        String text = errorText != null ? errorText : "";
                        listener.accept(code, text);
                    }
                }
            });
            uiCefClientInstance.addDisplayHandler(new CefDisplayHandlerAdapter() {
                @Override
                public boolean onConsoleMessage(
                        CefBrowser browser,
                        CefSettings.LogSeverity level,
                        String message,
                        String source,
                        int line
                ) {
                    return handleConsoleMessage("[CinemaMod-UI-JS]", level, message, source, line);
                }
            });

            if (SHUTDOWN_HOOK_ADDED.compareAndSet(false, true)) {
                Runtime.getRuntime().addShutdownHook(new Thread(CefUtil::dispose, "cinemamod-cef-shutdown"));
            }
            init = true;
            return true;
        } catch (Throwable t) {
            CinemaMod.LOGGER.warning("JCEF initialization failed: " + t.getMessage());
            t.printStackTrace();
            releaseProfileLock();
            return false;
        }
    }

    private static void ensureSwitch(CefCommandLine commandLine, String name) {
        if (!commandLine.hasSwitch(name)) {
            commandLine.appendSwitch(name);
        }
    }

    private static void ensureSwitchWithValue(CefCommandLine commandLine, String name, String value) {
        if (!commandLine.hasSwitch(name)) {
            commandLine.appendSwitchWithValue(name, value);
        }
    }

    private static void ensureDisabledFeatures(CefCommandLine commandLine) {
        if (!commandLine.hasSwitch("disable-features")) {
            commandLine.appendSwitchWithValue("disable-features", DISABLE_FEATURES_VALUE);
            return;
        }
        String existing = commandLine.getSwitchValue("disable-features");
        if (existing == null || existing.isBlank()) {
            commandLine.appendSwitchWithValue("disable-features", DISABLE_FEATURES_VALUE);
            return;
        }
        StringBuilder merged = new StringBuilder(existing);
        boolean changed = false;
        for (String feat : DISABLE_FEATURES_VALUE.split(",")) {
            if (!existing.contains(feat)) {
                merged.append(',').append(feat);
                changed = true;
            }
        }
        if (changed) {
            commandLine.appendSwitchWithValue("disable-features", merged.toString());
        }
    }

    private static boolean handleConsoleMessage(
            String tag,
            CefSettings.LogSeverity level,
            String message,
            String source,
            int line
    ) {
        boolean isErrorOrFatal = level == CefSettings.LogSeverity.LOGSEVERITY_ERROR
                || level == CefSettings.LogSeverity.LOGSEVERITY_FATAL;
        if (!DEBUG_JS && !isErrorOrFatal) {
            SUPPRESSED_CONSOLE_COUNT.incrementAndGet();
            return true;
        }

        String safeMsg = message != null ? message : "";
        boolean isNoisyPattern = safeMsg.contains("Content Security Policy")
                || safeMsg.contains("No available adapters")
                || safeMsg.contains("powerPreference");

        if (isNoisyPattern) {
            long now = System.currentTimeMillis();
            synchronized (CONSOLE_RATE_LOCK) {
                if (safeMsg.equals(lastNoisyMessage) && (now - lastNoisyMessageMs) < DUPLICATE_SUPPRESS_WINDOW_MS) {
                    SUPPRESSED_CONSOLE_COUNT.incrementAndGet();
                    return true;
                }
                if (now - noisyWindowStartMs >= 1000L) {
                    noisyWindowStartMs = now;
                    noisyCountInWindow = 0;
                }
                if (noisyCountInWindow >= MAX_NOISY_LOGS_PER_SEC) {
                    SUPPRESSED_CONSOLE_COUNT.incrementAndGet();
                    return true;
                }
                noisyCountInWindow++;
                lastNoisyMessage = safeMsg;
                lastNoisyMessageMs = now;
            }
        }

        if (isErrorOrFatal) {
            CinemaMod.LOGGER.warning(tag + "[" + level + "] " + safeMsg + " (" + source + ":" + line + ")");
        } else {
            CinemaMod.LOGGER.info(tag + "[" + level + "] " + safeMsg + " (" + source + ":" + line + ")");
        }
        return true;
    }

    private static File resolveUserDataDir(File jcefDir) {
        File profileDir = new File(jcefDir, "profile");
        if (!profileDir.exists()) {
            profileDir.mkdirs();
        }
        if (profileDir.isDirectory() && tryAcquireProfileDir(profileDir)) {
            return profileDir;
        }
        File fallbackDir = new File(jcefDir, "instance-" + ProcessHandle.current().pid());
        if (!fallbackDir.exists()) {
            fallbackDir.mkdirs();
        }
        CinemaMod.LOGGER.info("[CinemaMod] Profile directory busy/locked; using isolated instance directory: " + fallbackDir.getName());
        return fallbackDir;
    }

    private static boolean tryAcquireProfileDir(File profileDir) {
        if (isExternalProcessHoldingProfile(profileDir)) {
            return false;
        }
        File advisoryLockFile = new File(profileDir, ".cinemamod-profile.lock");
        try {
            FileChannel ch = FileChannel.open(advisoryLockFile.toPath(),
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            FileLock lock = ch.tryLock();
            if (lock == null) {
                ch.close();
                return false;
            }
            profileLockChannel = ch;
            profileLock = lock;
        } catch (OverlappingFileLockException | IOException e) {
            return false;
        }

        // Remove any stale Chromium lock files left by a previous crashed run
        for (String name : LOCK_FILE_NAMES) {
            File f = new File(profileDir, name);
            if (f.exists() || Files.isSymbolicLink(f.toPath())) {
                if (!f.delete()) {
                    releaseProfileLock();
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean isExternalProcessHoldingProfile(File profileDir) {
        long selfPid = ProcessHandle.current().pid();
        File singletonLock = new File(profileDir, "SingletonLock");

        if (Files.isSymbolicLink(singletonLock.toPath())) {
            try {
                String target = Files.readSymbolicLink(singletonLock.toPath()).toString();
                int dashIdx = target.lastIndexOf('-');
                if (dashIdx >= 0 && dashIdx + 1 < target.length()) {
                    long pid = Long.parseLong(target.substring(dashIdx + 1));
                    if (pid != selfPid && ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false)) {
                        return true;
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        if (isOsFileLocked(singletonLock) || isOsFileLocked(new File(profileDir, "LOCK"))) {
            return true;
        }

        String profilePathLower;
        try {
            profilePathLower = profileDir.getCanonicalPath().toLowerCase(Locale.ROOT);
        } catch (IOException e) {
            profilePathLower = profileDir.getAbsolutePath().toLowerCase(Locale.ROOT);
        }
        final String needle = profilePathLower;
        try {
            return ProcessHandle.allProcesses().anyMatch(handle -> {
                try {
                    if (handle.pid() == selfPid || !handle.isAlive()) {
                        return false;
                    }
                    Optional<String> cmdLine = handle.info().commandLine();
                    if (cmdLine.isEmpty()) {
                        return false;
                    }
                    String lower = cmdLine.get().toLowerCase(Locale.ROOT);
                    return (lower.contains("jcef_helper") || lower.contains("jcef helper"))
                            && lower.contains(needle);
                } catch (Throwable ignored) {
                    return false;
                }
            });
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isOsFileLocked(File file) {
        if (!file.exists() || Files.isSymbolicLink(file.toPath())) {
            return false;
        }
        try (FileChannel ch = FileChannel.open(file.toPath(), StandardOpenOption.READ, StandardOpenOption.WRITE);
             FileLock lock = ch.tryLock()) {
            return lock == null;
        } catch (OverlappingFileLockException | IOException e) {
            return true;
        }
    }

    private static void releaseProfileLock() {
        try {
            if (profileLock != null && profileLock.isValid()) {
                profileLock.release();
            }
        } catch (Throwable ignored) {
        } finally {
            profileLock = null;
        }
        try {
            if (profileLockChannel != null) {
                profileLockChannel.close();
            }
        } catch (Throwable ignored) {
        } finally {
            profileLockChannel = null;
        }
    }

    public static synchronized void dispose() {
        if (!init || !DISPOSED.compareAndSet(false, true)) {
            releaseProfileLock();
            return;
        }
        init = false;
        try {
            CinemaUiSchemeHandlerFactory.stopLoopbackServer();
        } catch (Throwable ignored) {
        }
        try {
            if (uiCefClientInstance != null) {
                if (uiMessageRouter != null) {
                    uiCefClientInstance.removeMessageRouter(uiMessageRouter);
                    uiMessageRouter.dispose();
                    uiMessageRouter = null;
                }
                uiCefClientInstance.dispose();
                uiCefClientInstance = null;
            }
        } catch (Throwable ignored) {
        }
        try {
            if (cefClientInstance != null) {
                cefClientInstance.dispose();
                cefClientInstance = null;
            }
        } catch (Throwable ignored) {
        }
        CefApp appToDispose = cefAppInstance;
        cefAppInstance = null;
        boolean appTerminated = false;
        try {
            if (appToDispose != null) {
                appToDispose.dispose();
                long waitDeadline = System.currentTimeMillis() + 4500L;
                while (!appToDispose.isTerminated() && System.currentTimeMillis() < waitDeadline) {
                    try {
                        Thread.sleep(50L);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
                appTerminated = appToDispose.isTerminated();
                CinemaMod.LOGGER.info("[CinemaMod] CefApp.dispose completed (terminated=" + appTerminated
                        + ", state=" + CefApp.getState() + ")");
            } else {
                appTerminated = true;
            }
        } catch (Throwable ignored) {
        }
        releaseProfileLock();
        // Wait briefly for CEF child helpers to finish exiting naturally.
        // Only run a single gentle destroy pass on exit; aggressive multi-pass kills while libcef.dll is
        // still loaded in-process trigger Chromium's GPU/network service auto-respawn storm.
        if (waitForHelpersExit(1500L)) {
            return;
        }
        terminateDescendantHelpers();
    }

    private static boolean waitForHelpersExit(long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            boolean anyAlive = false;
            try {
                anyAlive = ProcessHandle.current().descendants().anyMatch(h -> {
                    try {
                        return h.isAlive() && isHelperProcess(h);
                    } catch (Throwable ignored) {
                        return false;
                    }
                });
            } catch (Throwable ignored) {
            }
            if (!anyAlive) {
                return true;
            }
            try {
                Thread.sleep(100L);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    private static void terminateDescendantHelpers() {
        List<ProcessHandle> alive = new ArrayList<>();
        try {
            ProcessHandle.current().descendants().forEach(h -> {
                try {
                    if (h.isAlive() && isHelperProcess(h)) {
                        alive.add(h);
                    }
                } catch (Throwable ignored) {
                }
            });
        } catch (Throwable ignored) {
        }
        if (alive.isEmpty()) {
            return;
        }
        CinemaMod.LOGGER.info("[CinemaMod] Reaping " + alive.size() + " remaining jcef_helper process(es)");
        for (ProcessHandle h : alive) {
            try {
                h.destroy();
            } catch (Throwable ignored) {
            }
        }
    }

    private static boolean isHelperProcess(ProcessHandle h) {
        String cmd = h.info().command().orElse("").toLowerCase(Locale.ROOT);
        if (cmd.contains("jcef_helper") || cmd.contains("jcef helper")) {
            return true;
        }
        String cmdLine = h.info().commandLine().orElse("").toLowerCase(Locale.ROOT);
        return cmdLine.contains("jcef_helper") || cmdLine.contains("jcef helper");
    }

    public static boolean isInit() {
        return init;
    }

    public static boolean isReady() {
        if (!init) {
            return false;
        }
        if (CEF_READY.isDone()) {
            return true;
        }
        if (CefApp.getState() == CefApp.CefAppState.INITIALIZED) {
            CEF_READY.complete(null);
            return true;
        }
        return false;
    }

    public static void whenReady(Runnable r) {
        if (r == null) {
            return;
        }
        if (isReady()) {
            r.run();
            return;
        }
        CEF_READY.thenRun(r);
    }

    public static long getSuppressedConsoleCount() {
        return SUPPRESSED_CONSOLE_COUNT.get();
    }

    public static int getRendererTerminationCount() {
        return RENDERER_TERMINATION_COUNT.get();
    }

    public static CefApp getCefApp() {
        return cefAppInstance;
    }

    public static CefClient getCefClient() {
        return cefClientInstance;
    }

    public static CefClient getUiCefClient() {
        return uiCefClientInstance;
    }

    public static String getUiBaseUrl() {
        return uiBaseUrl;
    }

    public static void setUiLoadEndListener(Runnable listener) {
        uiLoadEndListener = listener;
    }

    public static void setUiLoadErrorListener(BiConsumer<Integer, String> listener) {
        uiLoadErrorListener = listener;
    }

    public static void setUiRendererTerminatedListener(Runnable listener) {
        uiRendererTerminatedListener = listener;
    }

    public static synchronized boolean attachUiMessageRouter(CefMessageRouterHandler handler) {
        if (!init || uiCefClientInstance == null || handler == null) {
            return false;
        }
        detachUiMessageRouter();
        try {
            CefMessageRouter.CefMessageRouterConfig cfg =
                    new CefMessageRouter.CefMessageRouterConfig("cinemaQuery", "cinemaQueryCancel");
            uiMessageRouter = CefMessageRouter.create(cfg, handler);
            uiCefClientInstance.addMessageRouter(uiMessageRouter);
            return true;
        } catch (Throwable t) {
            CinemaMod.LOGGER.warning("[CinemaMod-UI] Failed to attach CefMessageRouter: " + t.getMessage());
            return false;
        }
    }

    public static synchronized void detachUiMessageRouter() {
        if (uiMessageRouter != null && uiCefClientInstance != null) {
            try {
                uiCefClientInstance.removeMessageRouter(uiMessageRouter);
            } catch (Throwable ignored) {
            }
            try {
                uiMessageRouter.dispose();
            } catch (Throwable ignored) {
            }
            uiMessageRouter = null;
        }
    }

    public static CefBrowserUi createUiBrowser(String startUrl, int widthPx, int heightPx) {
        if (!init || uiCefClientInstance == null) {
            return null;
        }
        return CefBrowserUi.create(uiCefClientInstance, startUrl, widthPx, heightPx);
    }

    public static CefBrowserUi createUiBrowser(String startUrl, int widthPx, int heightPx, int targetFps) {
        if (!init || uiCefClientInstance == null) {
            return null;
        }
        return CefBrowserUi.create(uiCefClientInstance, startUrl, widthPx, heightPx, targetFps);
    }

    public static CefBrowserCinema createBrowser(String startUrl, int widthPx, int heightPx) {
        if (!init || cefClientInstance == null) return null;
        final int w = Math.max(16, widthPx);
        final int h = Math.max(16, heightPx);
        CefBrowserCinema browser = new CefBrowserCinema(cefClientInstance, startUrl, false, null, w, h);
        browser.renderer.setAmbientSupport(false);
        browser.setCloseAllowed();
        browser.createImmediately();
        browser.resize(w, h);
        browser.setWindowVisibility(true);
        browser.setFocus(true);
        if (!isReady()) {
            whenReady(() -> {
                if (!browser.isClosed()) {
                    browser.resize(w, h);
                    browser.setWindowVisibility(true);
                    browser.setFocus(true);
                }
            });
        }
        return browser;
    }

    public static CefBrowserCinema createBrowser(String startUrl, Screen screen) {
        if (!init || cefClientInstance == null || screen == null) return null;
        float widthBlocks = Math.max(1f, screen.getWidth());
        float heightBlocks = Math.max(1f, screen.getHeight());
        float scale = widthBlocks / heightBlocks;

        CinemaModClient modClient = CinemaModClient.getInstance();
        VideoSettings settings = modClient != null ? modClient.getVideoSettings() : null;
        int baseResolution = settings != null ? settings.getBrowserResolution() : 720;
        boolean hwAccel = settings != null && settings.isHardwareAcceleration();

        int height = Math.max(16, baseResolution);
        int width = Math.max(16, (int) Math.floor(height * scale));
        if (!hwAccel && (width > 1920 || height > 1080)) {
            double factor = Math.min(1920.0 / width, 1080.0 / height);
            width = Math.max(16, (int) Math.floor(width * factor));
            height = Math.max(16, (int) Math.floor(height * factor));
        }

        final int finalW = width;
        final int finalH = height;
        CefBrowserCinema browser = new CefBrowserCinema(cefClientInstance, startUrl, false, null, finalW, finalH, screen);
        browser.setCloseAllowed();
        browser.createImmediately();
        browser.resize(finalW, finalH);
        browser.setWindowVisibility(true);
        browser.setFocus(true);
        if (!isReady()) {
            whenReady(() -> {
                if (!browser.isClosed()) {
                    browser.resize(finalW, finalH);
                    browser.setWindowVisibility(true);
                    browser.setFocus(true);
                }
            });
        }
        return browser;
    }

}
