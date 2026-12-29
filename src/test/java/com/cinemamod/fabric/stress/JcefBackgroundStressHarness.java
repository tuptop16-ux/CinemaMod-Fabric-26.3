package com.cinemamod.fabric.stress;

import com.cinemamod.fabric.cef.CefBrowserCinema;
import com.cinemamod.fabric.cef.CefBrowserUi;
import com.cinemamod.fabric.cef.CefUtil;
import com.cinemamod.fabric.cef.CinemaUiSchemeHandlerFactory;
import com.cinemamod.fabric.screen.Screen;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.cef.SystemBootstrap;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.callback.CefQueryCallback;
import org.cef.handler.CefMessageRouterHandlerAdapter;

import javax.imageio.ImageIO;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Layer 2 standalone headless JCEF 150 OSR stress harness.
 *
 * <p>Runs directly via {@code main()} with {@code Minecraft.getInstance() == null}.
 * Exercises real {@link CefUtil}, {@link CefBrowserCinema}, {@link CefBrowserUi},
 * {@link com.cinemamod.fabric.cef.CefBrowserCinemaLoadHandler}, and
 * {@link com.cinemamod.fabric.cef.CefUiRenderer} across 8 extreme scenarios.</p>
 *
 * <p>System properties:</p>
 * <ul>
 *   <li>{@code jcef.path} — path to cinemamod-libraries (defaults to Modrinth Fabric 26.3 profile)</li>
 *   <li>{@code cinemamod.stress.outDir} — output directory for captured UI PNGs</li>
 * </ul>
 */
public final class JcefBackgroundStressHarness {

    private static final String DEFAULT_JCEF_PATH =
            "C:\\Users\\김엄준식\\AppData\\Roaming\\ModrinthApp\\profiles\\Fabric 26.3\\mods\\cinemamod-libraries";
    private static final String DEFAULT_OUT_DIR =
            "C:\\Users\\김엄준식\\.gemini\\antigravity\\brain\\61a16e8b-065c-45ee-ac66-f0f498aa526e\\scratch";

    private static final long CEF_INIT_TIMEOUT_MS = 20_000L;
    private static final Pattern JSON_STR_VIDEO_ID = Pattern.compile("\"videoId\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern JSON_STR_STATE = Pattern.compile("\"state\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern JSON_NUM_GEN = Pattern.compile("\"gen\"\\s*:\\s*(\\d+)");
    private static final Pattern JSON_NUM_TICK = Pattern.compile("\"tick\"\\s*:\\s*(\\d+)");
    private static final Pattern JSON_NUM_RAF = Pattern.compile("\"raf\"\\s*:\\s*(\\d+)");
    private static final Pattern JSON_NUM_ELAPSED = Pattern.compile("\"elapsedMs\"\\s*:\\s*([0-9.]+)");
    private static final Pattern JSON_NUM_T = Pattern.compile("\"t\"\\s*:\\s*([0-9.]+)");
    private static final Pattern JSON_NUM_COUNT = Pattern.compile("\"count\"\\s*:\\s*(\\d+)");
    private static final Pattern JSON_BOOL_FOCUSED = Pattern.compile("\"focused\"\\s*:\\s*(true|false)");
    private static final Pattern JSON_STR_ACTION = Pattern.compile("\"action\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern JSON_STR_PRESET = Pattern.compile("\"preset\"\\s*:\\s*\"([^\"]+)\"");

    private final Path outDir;
    private final String onlyScenario;
    private final List<ScenarioResult> results = new ArrayList<>();
    private HttpServer mockServer;
    private ExecutorService mockExecutor;
    private String mockBaseUrl;

    private JcefBackgroundStressHarness(Path outDir, String onlyScenario) {
        this.outDir = outDir;
        this.onlyScenario = onlyScenario;
    }

    public static void main(String[] args) throws Exception {
        long suiteStart = System.currentTimeMillis();
        System.setProperty("java.awt.headless", "false");

        File jcefDir = new File(System.getProperty("jcef.path", DEFAULT_JCEF_PATH)).getCanonicalFile();
        System.setProperty("jcef.path", jcefDir.getAbsolutePath());

        Path outDir = Path.of(System.getProperty("cinemamod.stress.outDir", DEFAULT_OUT_DIR));
        Files.createDirectories(outDir);

        System.out.println("=== CinemaMod Layer 2 JCEF 150 Headless OSR Stress Harness ===");
        System.out.println("jcef.path : " + jcefDir.getAbsolutePath());
        System.out.println("outDir    : " + outDir.toAbsolutePath());

        configureSystemBootstrap(jcefDir);

        String onlyScenario = null;
        for (String arg : args) {
            if (arg.startsWith("--only=")) {
                onlyScenario = arg.substring("--only=".length()).trim();
            }
        }
        JcefBackgroundStressHarness harness = new JcefBackgroundStressHarness(outDir, onlyScenario);
        boolean allPassed = false;
        try {
            allPassed = harness.runAll();
        } catch (Throwable t) {
            System.err.println("FATAL harness exception: " + t);
            t.printStackTrace();
            allPassed = false;
        } finally {
            harness.stopMockServer();
            try {
                CefUtil.dispose();
            } catch (Throwable ignored) {
            }
        }

        long suiteMs = System.currentTimeMillis() - suiteStart;
        System.out.println("\n=== SUMMARY (" + suiteMs + " ms) ===");
        int passCount = 0;
        int failCount = 0;
        for (ScenarioResult r : harness.results) {
            if (r.passed) {
                passCount++;
            } else {
                failCount++;
            }
            System.out.printf("[%s] %-28s (%5d ms) %s%n",
                    r.passed ? "PASS" : "FAIL", r.name, r.durationMs, r.metrics);
        }
        System.out.printf("TOTAL: %d passed, %d failed (of %d recorded)%n",
                passCount, failCount, harness.results.size());

        if (!allPassed || failCount > 0 || (harness.onlyScenario == null && harness.results.size() < 9)) {
            System.exit(1);
        }
        System.exit(0);
    }

    private static void configureSystemBootstrap(File jcefDir) {
        SystemBootstrap.setLoader(libName -> {
            File mapped = new File(jcefDir, System.mapLibraryName(libName));
            if (mapped.exists()) {
                System.load(mapped.getAbsolutePath());
            } else {
                System.loadLibrary(libName);
            }
        });
    }

    private boolean runAll() throws Exception {
        startMockServer();

        boolean initOk = CefUtil.init();
        if (!initOk) {
            record("cef_bootstrap", false, 0, "CefUtil.init() returned false");
            return false;
        }

        long readyStart = System.currentTimeMillis();
        boolean ready = waitUntil(CefUtil::isReady, CEF_INIT_TIMEOUT_MS, 100);
        long readyMs = System.currentTimeMillis() - readyStart;
        System.out.println("CEF ready=" + ready + " in " + readyMs + " ms (uiBaseUrl=" + CefUtil.getUiBaseUrl() + ")");
        if (!ready) {
            record("cef_bootstrap", false, readyMs, "CefUtil.isReady() timed out after " + CEF_INIT_TIMEOUT_MS + " ms");
            return false;
        }

        runScenario("rapid_switch", this::scenarioRapidSwitch);
        runScenario("network_errors", this::scenarioNetworkErrors);
        runScenario("black_screen_watchdog", this::scenarioBlackScreenWatchdog);
        runScenario("renderer_crash_recovery", this::scenarioRendererCrashRecovery);
        runScenario("background_low_fps", this::scenarioBackgroundLowFps);
        runScenario("csp_spam_filter", this::scenarioCspSpamFilter);
        runScenario("html_ui_osr_and_png", this::scenarioHtmlUiOsrAndPng);
        runScenario("ui_scroll_and_scrollbar_drag", this::scenarioUiScrollAndScrollbarDrag);
        runScenario("lifecycle_zombie_check", this::scenarioLifecycleZombieCheck);

        return results.stream().allMatch(r -> r.passed);
    }

    private void runScenario(String name, ScenarioTask task) {
        if (onlyScenario != null && !onlyScenario.equalsIgnoreCase(name)) {
            return;
        }
        long t0 = System.currentTimeMillis();
        System.out.println("\n--- Scenario: " + name + " ---");
        try {
            ScenarioOutcome outcome = task.run();
            long elapsed = System.currentTimeMillis() - t0;
            record(name, outcome.passed, elapsed, outcome.metrics);
            System.out.printf("-> [%s] %s (%d ms): %s%n",
                    outcome.passed ? "PASS" : "FAIL", name, elapsed, outcome.metrics);
        } catch (Throwable t) {
            long elapsed = System.currentTimeMillis() - t0;
            String msg = t.getClass().getSimpleName() + ": " + (t.getMessage() != null ? t.getMessage() : "");
            t.printStackTrace();
            record(name, false, elapsed, msg);
            System.out.printf("-> [FAIL] %s (%d ms): %s%n", name, elapsed, msg);
        }
    }

    private void record(String name, boolean passed, long durationMs, String metrics) {
        results.add(new ScenarioResult(name, passed, durationMs, metrics));
    }

    // =========================================================================
    // Scenario 1: rapid_switch (20 rapid transitions + concurrent th_seek)
    // =========================================================================
    private ScenarioOutcome scenarioRapidSwitch() throws Exception {
        HarnessScreen screen = new HarnessScreen();
        InspectableCinemaBrowser browser = createInspectableBrowser(mockBaseUrl + "/mock/player.html", 800, 450, screen);
        try {
            boolean loaded = waitUntil(() -> screen.loadEndCount.get() > 0, 10_000L, 50);
            if (!loaded) {
                return ScenarioOutcome.fail("Initial player.html load timed out");
            }
            sleep(250);

            int totalSwitches = 20;
            for (int i = 1; i <= totalSwitches; i++) {
                String videoId = String.format(Locale.ROOT, "video_%02d", i);
                int seekSec = i * 7;
                String js = String.format(Locale.ROOT,
                        "try{window.th_video('%s',%d);window.th_seek(%d);}catch(e){console.error('switch_err:'+e);}",
                        videoId, seekSec, seekSec + 3);
                browser.executeJsAllFrames(js);
                long delayMs = 100L + ((i * 53L) % 201L); // 100..300 ms deterministic jitter
                sleep(delayMs);
            }

            // Record convergence window after final video_20 switch
            long settleStartMs = System.currentTimeMillis();
            boolean converged = waitUntil(() -> "video_20".equals(screen.lastVideoId.get()), 5_000L, 50);
            sleep(1_500L);

            int finalGen = screen.lastGen.get();
            String finalVideoId = screen.lastVideoId.get();
            int staleAfterConverge = 0;
            int lateOldGenEvents = 0;
            long convergeCutoff = settleStartMs + 500L;
            for (TelemetryEvent ev : screen.telemetryEvents) {
                if ("stale_interference".equals(ev.state)) {
                    staleAfterConverge++;
                }
                if (ev.timestampMs >= convergeCutoff && ev.videoId != null && !"video_20".equals(ev.videoId)) {
                    lateOldGenEvents++;
                }
                if (ev.timestampMs >= convergeCutoff && ev.gen >= 0 && finalGen > 0 && ev.gen < finalGen) {
                    lateOldGenEvents++;
                }
            }

            long paints = browser.renderer.getTotalPaints();
            boolean passed = converged
                    && "video_20".equals(finalVideoId)
                    && staleAfterConverge == 0
                    && lateOldGenEvents == 0
                    && paints > 0;

            String metrics = String.format(Locale.ROOT,
                    "switches=%d finalVideo=%s finalGen=%d staleInterference=%d lateOldGen=%d telemetry=%d paints=%d",
                    totalSwitches, finalVideoId, finalGen, staleAfterConverge, lateOldGenEvents,
                    screen.telemetryEvents.size(), paints);
            return new ScenarioOutcome(passed, metrics);
        } finally {
            safeClose(browser);
        }
    }

    // =========================================================================
    // Scenario 2: network_errors (HTTP 502 / 404 / 8s slow / premature_ended)
    // =========================================================================
    private ScenarioOutcome scenarioNetworkErrors() throws Exception {
        HarnessScreen screen = new HarnessScreen();
        InspectableCinemaBrowser browser = createInspectableBrowser("about:blank", 800, 450, screen);
        try {
            // 1) HTTP 502
            screen.loadFailures.clear();
            browser.loadURL(mockBaseUrl + "/mock/http502");
            boolean got502 = waitUntil(() -> hasFailureCode(screen, "HTTP_502"), 8_000L, 50);

            // 2) HTTP 404
            browser.loadURL(mockBaseUrl + "/mock/http404");
            boolean got404 = waitUntil(() -> hasFailureCode(screen, "HTTP_404"), 8_000L, 50);

            // 3) 8-second slow response — verify non-blocking navigation abort + recovery
            int loadsBeforeSlow = screen.loadEndCount.get();
            long slowStart = System.currentTimeMillis();
            browser.loadURL(mockBaseUrl + "/mock/slow");
            sleep(1_800L);
            boolean slowStillPending = screen.loadEndCount.get() == loadsBeforeSlow;
            long slowWaitMs = System.currentTimeMillis() - slowStart;

            // 4) Premature ended telemetry
            browser.loadURL(mockBaseUrl + "/mock/premature_end");
            boolean gotPrematureEnd = waitUntil(() ->
                    screen.telemetryEvents.stream().anyMatch(e -> "premature_ended".equals(e.state)),
                    8_000L, 50);

            // 5) Recovery to healthy player
            long paintsBeforeRecover = browser.renderer.getTotalPaints();
            int loadsBeforeRecover = screen.loadEndCount.get();
            browser.loadURL(mockBaseUrl + "/mock/player.html?id=recovered");
            boolean recoveredLoad = waitUntil(() ->
                    screen.loadEndCount.get() > loadsBeforeRecover
                            && "recovered".equals(screen.lastVideoId.get()),
                    10_000L, 50);
            boolean recoveredPaint = waitUntil(() ->
                    browser.renderer.getTotalPaints() > paintsBeforeRecover && browser.hasSeenNonBlackPaint(),
                    5_000L, 50);

            long recoverPaintDelta = browser.renderer.getTotalPaints() - paintsBeforeRecover;
            boolean passed = got502 && got404 && slowStillPending && gotPrematureEnd && recoveredLoad && recoveredPaint;
            String metrics = String.format(Locale.ROOT,
                    "http502=%s http404=%s slowPendingAt%dms=%s prematureEnd=%s recoveredLoad=%s recoverPaints=%d failures=%s",
                    got502, got404, slowWaitMs, slowStillPending, gotPrematureEnd, recoveredLoad,
                    recoverPaintDelta, screen.loadFailures);
            return new ScenarioOutcome(passed, metrics);
        } finally {
            safeClose(browser);
        }
    }

    // =========================================================================
    // Scenario 3: black_screen_watchdog (solid #000000 -> animated color recovery)
    // =========================================================================
    private ScenarioOutcome scenarioBlackScreenWatchdog() throws Exception {
        HarnessScreen screen = new HarnessScreen();
        InspectableCinemaBrowser browser = createInspectableBrowser(mockBaseUrl + "/mock/black", 800, 450, screen);
        try {
            waitUntil(() -> browser.renderer.getTotalPaints() > 0 && screen.loadEndCount.get() > 0, 10_000L, 50);
            sleep(800L);

            boolean uploadedNonBlackOnBlack = browser.renderer.hasUploadedNonBlackFrame();
            boolean rawNonBlackOnBlack = browser.hasSeenNonBlackPaint();
            long blackPaints = browser.renderer.getTotalPaints();

            // Recover to colorful animated page
            browser.resetRawPaintObservation();
            long paintsBeforeColor = browser.renderer.getTotalPaints();
            int loadsBeforeColor = screen.loadEndCount.get();
            browser.loadURL(mockBaseUrl + "/mock/color");

            boolean colorLoaded = waitUntil(() -> screen.loadEndCount.get() > loadsBeforeColor, 8_000L, 50);
            boolean colorNonBlack = waitUntil(browser::hasSeenNonBlackPaint, 8_000L, 50);
            long colorPaintDelta = browser.renderer.getTotalPaints() - paintsBeforeColor;
            boolean uploadedNonBlackOnColorHeadless = browser.renderer.hasUploadedNonBlackFrame();

            // Note: CefBrowserCinemaRenderer.hasUploadedNonBlackFrame() is only flipped inside
            // getTextureIdentifier() after GPU upload (requires Minecraft RenderSystem.tryGetDevice() != null).
            // In headless mode we verify raw OSR BGRA buffers directly alongside renderer.getTotalPaints().
            boolean passed = !uploadedNonBlackOnBlack
                    && !rawNonBlackOnBlack
                    && blackPaints > 0
                    && colorLoaded
                    && colorNonBlack
                    && colorPaintDelta > 0;

            String metrics = String.format(Locale.ROOT,
                    "blackPaints=%d blackUploadedNonBlack=%s blackRawNonBlack=%s colorLoaded=%s colorPaintsDelta=%d colorRawNonBlack=%s colorUploadedNonBlackHeadless=%s",
                    blackPaints, uploadedNonBlackOnBlack, rawNonBlackOnBlack,
                    colorLoaded, colorPaintDelta, colorNonBlack, uploadedNonBlackOnColorHeadless);
            return new ScenarioOutcome(passed, metrics);
        } finally {
            safeClose(browser);
        }
    }

    // =========================================================================
    // Scenario 4: renderer_crash_recovery (kill --type=renderer jcef_helper)
    // =========================================================================
    private ScenarioOutcome scenarioRendererCrashRecovery() throws Exception {
        HarnessScreen screen1 = new HarnessScreen();
        InspectableCinemaBrowser browser1 = createInspectableBrowser(mockBaseUrl + "/mock/color", 800, 450, screen1);
        InspectableCinemaBrowser browser2 = null;
        try {
            boolean initialPainted = waitUntil(
                    () -> browser1.renderer.getTotalPaints() > 0 && browser1.hasSeenNonBlackPaint(),
                    10_000L, 50);
            if (!initialPainted) {
                return ScenarioOutcome.fail("Initial color frame did not paint before renderer kill");
            }
            sleep(300L);

            List<ProcessHandle> renderers = findRendererHelperProcesses();
            if (renderers.isEmpty()) {
                List<ProcessHandle> allHelpers = findAllHelperProcesses();
                StringBuilder diag = new StringBuilder("helpers=" + allHelpers.size());
                for (ProcessHandle h : allHelpers) {
                    diag.append(" [pid=").append(h.pid())
                            .append(" cmd=").append(h.info().command().orElse("?"))
                            .append(" args=").append(h.info().commandLine().orElse("?")).append("]");
                }
                return ScenarioOutcome.fail("No jcef_helper --type=renderer descendant process found (" + diag + ")");
            }

            int beforeTermCount = CefUtil.getRendererTerminationCount();
            List<Long> killedPids = new ArrayList<>();
            for (ProcessHandle h : renderers) {
                killedPids.add(h.pid());
                h.destroyForcibly();
            }

            boolean termDetected = waitUntil(() ->
                    CefUtil.getRendererTerminationCount() > beforeTermCount
                            || screen1.rendererTerminatedCount.get() > 0,
                    8_000L, 50);
            int termDelta = CefUtil.getRendererTerminationCount() - beforeTermCount;

            safeClose(browser1);
            sleep(300L);

            HarnessScreen screen2 = new HarnessScreen();
            InspectableCinemaBrowser b2 = createInspectableBrowser(mockBaseUrl + "/mock/color", 800, 450, screen2);
            browser2 = b2;
            boolean recovered = waitUntil(
                    () -> b2.renderer.getTotalPaints() > 0 && b2.hasSeenNonBlackPaint(),
                    12_000L, 50);
            long recoveredPaints = b2.renderer.getTotalPaints();

            boolean passed = termDetected && recovered && recoveredPaints > 0;
            String metrics = String.format(Locale.ROOT,
                    "killedPids=%s termDelta=%d screenTermEvents=%d recovered=%s recoveredPaints=%d",
                    killedPids, termDelta, screen1.rendererTerminatedCount.get(), recovered, recoveredPaints);
            return new ScenarioOutcome(passed, metrics);
        } finally {
            safeClose(browser1);
            safeClose(browser2);
        }
    }

    // =========================================================================
    // Scenario 5: background_low_fps (5fps Soft-Suspend timer continuity -> 60fps)
    // =========================================================================
    private ScenarioOutcome scenarioBackgroundLowFps() throws Exception {
        HarnessScreen screen = new HarnessScreen();
        InspectableCinemaBrowser browser = createInspectableBrowser(mockBaseUrl + "/mock/timer", 800, 450, screen);
        try {
            boolean started = waitUntil(() -> screen.lastTick.get() >= 2, 10_000L, 50);
            if (!started) {
                return ScenarioOutcome.fail("Timer page did not emit initial ticks");
            }

            // Soft-suspend: keep visibility=true, throttle windowless frame rate to 5fps
            browser.setWindowVisibility(true);
            browser.setWindowlessFrameRate(5);
            sleep(400L);

            int tickStart = screen.lastTick.get();
            double pageElapsedStart = screen.lastPageElapsedMs.get();
            long wallStartMs = System.currentTimeMillis();
            long paints5Start = browser.renderer.getTotalPaints();

            sleep(8_500L);

            long wallLowMs = System.currentTimeMillis() - wallStartMs;
            int tickDelta = screen.lastTick.get() - tickStart;
            double pageElapsedDelta = screen.lastPageElapsedMs.get() - pageElapsedStart;
            long paints5Delta = browser.renderer.getTotalPaints() - paints5Start;
            double fps5 = paints5Delta / (wallLowMs / 1000.0);
            double expectedTicks = (wallLowMs / 1000.0) * 10.0; // 100ms setInterval
            double tickRatio = expectedTicks > 0 ? (tickDelta / expectedTicks) : 0.0;

            // Restore 60fps
            long paints60Start = browser.renderer.getTotalPaints();
            long wall60StartMs = System.currentTimeMillis();
            browser.setWindowlessFrameRate(60);
            sleep(3_000L);
            long wall60Ms = System.currentTimeMillis() - wall60StartMs;
            long paints60Delta = browser.renderer.getTotalPaints() - paints60Start;
            double fps60 = paints60Delta / (wall60Ms / 1000.0);

            boolean timerHealthy = tickRatio >= 0.80 && pageElapsedDelta >= wallLowMs * 0.75;
            boolean fpsRecovered = paints60Delta > paints5Delta * (wall60Ms / (double) wallLowMs) && fps60 >= 12.0;
            boolean passed = timerHealthy && fpsRecovered;

            String metrics = String.format(Locale.ROOT,
                    "lowMs=%d tickDelta=%d expected=%.1f ratio=%.1f%% pageElapsed=%.0fms fps5=%.2f(paints=%d) fps60=%.2f(paints=%d)",
                    wallLowMs, tickDelta, expectedTicks, tickRatio * 100.0, pageElapsedDelta,
                    fps5, paints5Delta, fps60, paints60Delta);
            return new ScenarioOutcome(passed, metrics);
        } finally {
            safeClose(browser);
        }
    }

    // =========================================================================
    // Scenario 6: csp_spam_filter (500 CSP/WebGPU console violations)
    // =========================================================================
    private ScenarioOutcome scenarioCspSpamFilter() throws Exception {
        HarnessScreen screen = new HarnessScreen();
        long suppressedBefore = CefUtil.getSuppressedConsoleCount();
        int threadsBefore = Thread.activeCount();

        InspectableCinemaBrowser browser = createInspectableBrowser(mockBaseUrl + "/mock/csp_spam", 640, 360, screen);
        try {
            boolean done = waitUntil(() ->
                    screen.telemetryEvents.stream().anyMatch(e -> "csp_spam_done".equals(e.state)),
                    10_000L, 50);
            sleep(500L);

            long suppressedDelta = CefUtil.getSuppressedConsoleCount() - suppressedBefore;
            int threadsAfter = Thread.activeCount();
            int threadDelta = threadsAfter - threadsBefore;

            boolean passed = done && suppressedDelta >= 450 && threadDelta < 30;
            String metrics = String.format(Locale.ROOT,
                    "done=%s suppressedDelta=%d threadsBefore=%d threadsAfter=%d threadDelta=%d",
                    done, suppressedDelta, threadsBefore, threadsAfter, threadDelta);
            return new ScenarioOutcome(passed, metrics);
        } finally {
            safeClose(browser);
        }
    }

    // =========================================================================
    // Scenario 7: html_ui_osr_and_png (real CefBrowserUi + 4 PNG captures)
    // =========================================================================
    private ScenarioOutcome scenarioHtmlUiOsrAndPng() throws Exception {
        CountDownLatch uiLoadLatch = new CountDownLatch(1);
        AtomicInteger uiLoadErrCode = new AtomicInteger(0);
        AtomicReference<String> uiLoadErrText = new AtomicReference<>("");

        AtomicInteger inputFocusTrueCount = new AtomicInteger(0);
        AtomicInteger inputFocusFalseCount = new AtomicInteger(0);
        AtomicReference<Boolean> lastInputFocused = new AtomicReference<>(null);
        AtomicInteger applyPresetCount = new AtomicInteger(0);
        AtomicReference<String> lastPreset = new AtomicReference<>("");
        List<String> rpcLog = new CopyOnWriteArrayList<>();

        CefUtil.setUiLoadEndListener(uiLoadLatch::countDown);
        CefUtil.setUiLoadErrorListener((code, text) -> {
            uiLoadErrCode.set(code);
            uiLoadErrText.set(text);
        });
        boolean routerAttached = CefUtil.attachUiMessageRouter(new CefMessageRouterHandlerAdapter() {
            @Override
            public boolean onQuery(
                    CefBrowser browser,
                    CefFrame frame,
                    long queryId,
                    String request,
                    boolean persistent,
                    CefQueryCallback callback
            ) {
                rpcLog.add(request);
                String action = extractString(JSON_STR_ACTION, request);
                if ("inputFocused".equals(action)) {
                    String f = extractString(JSON_BOOL_FOCUSED, request);
                    boolean focused = "true".equalsIgnoreCase(f);
                    lastInputFocused.set(focused);
                    if (focused) {
                        inputFocusTrueCount.incrementAndGet();
                    } else {
                        inputFocusFalseCount.incrementAndGet();
                    }
                } else if ("applyPreset".equals(action)) {
                    applyPresetCount.incrementAndGet();
                    lastPreset.set(extractString(JSON_STR_PRESET, request));
                }
                if (callback != null) {
                    callback.success("{\"ok\":true}");
                }
                return true;
            }
        });

        String uiUrl = CefUtil.getUiBaseUrl();
        CefBrowserUi ui = CefUtil.createUiBrowser(uiUrl, 1920, 1080, 60);
        if (ui == null) {
            return ScenarioOutcome.fail("CefUtil.createUiBrowser() returned null");
        }
        try {
            ui.renderer.setCaptureEnabled(true);
            ui.setVisibleAndRate(true, 60);

            boolean loaded = uiLoadLatch.await(8, TimeUnit.SECONDS);
            if (!loaded) {
                // Fallback to loopback HTTP server if custom scheme failed to load
                String fallbackUrl = CinemaUiSchemeHandlerFactory.ensureLoopbackServer();
                System.out.println("UI custom scheme did not complete (" + uiLoadErrCode.get() + ": "
                        + uiLoadErrText.get() + "); trying loopback: " + fallbackUrl);
                uiLoadLatch = new CountDownLatch(1);
                CefUtil.setUiLoadEndListener(uiLoadLatch::countDown);
                ui.loadURL(fallbackUrl);
                loaded = uiLoadLatch.await(8, TimeUnit.SECONDS);
                uiUrl = fallbackUrl;
            }
            if (!loaded) {
                return ScenarioOutcome.fail("UI failed to load: " + uiUrl + " err=" + uiLoadErrCode.get()
                        + " " + uiLoadErrText.get());
            }

            sleep(400L);

            // Inject mock state via window.__cinemaOpen (and verify __cinemaPush live update).
            // Note: app.js exposes __cinemaOpen / __cinemaPush / __cinemaHide (not __cinemaUpdateState).
            String mockStateJson1 = buildMockUiStateJson(1.0, "BUFFERING", 0, 0.62, "DOWNLOADING", "teto");
            long pBefore1 = ui.renderer.getTotalPaints();
            ui.executeJs("window.__cinemaOpen('queue', " + mockStateJson1 + ");"
                    + "if(typeof window.__cinemaPush==='function'){window.__cinemaPush(" + mockStateJson1 + ");}");
            waitForNewPaint(ui, pBefore1, 5_000L);
            sleep(350L);

            Path png1 = outDir.resolve("ui_01_queue_1080p.png");
            PngStats s1 = captureAndSavePng(ui, png1, 1920, 1080, 50_000, 32);

            // Shot 2: Settings tab + Background Playback + open custom language dropdown
            long pBefore2 = ui.renderer.getTotalPaints();
            ui.executeJs(
                    "var tab=document.querySelector('.nav-tab[data-route=\"settings\"]');if(tab)tab.click();"
                    + "setTimeout(function(){"
                    + "  var dd=document.querySelector('.cinema-dropdown[data-dropdown-setting=\"browserLanguage\"] .cinema-dropdown-trigger');"
                    + "  if(dd){dd.scrollIntoView({block:'center',behavior:'instant'});setTimeout(function(){dd.click();},120);}"
                    + "},260);"
            );
            sleep(800L);
            waitForNewPaint(ui, pBefore2, 5_000L);
            sleep(250L);

            Path png2 = outDir.resolve("ui_02_settings_dropdown_1080p.png");
            PngStats s2 = captureAndSavePng(ui, png2, 1920, 1080, 50_000, 32);

            // Shot 3: Theme Studio tab + 2D HSV color picker + #studio-hex-input focus -> preset card click
            long pBefore3 = ui.renderer.getTotalPaints();
            ui.executeJs("var tab=document.querySelector('.nav-tab[data-route=\"theme\"]');if(tab)tab.click();");
            sleep(350L);
            // Focus #studio-hex-input
            ui.executeJs("var h=document.getElementById('studio-hex-input');if(h){h.focus();}");
            boolean focusEntered = waitUntil(() -> inputFocusTrueCount.get() > 0, 3_000L, 40);
            sleep(120L);
            // Click preset card while input is focused -> app.js renderThemeStudio(true) must clear activeInputFocused
            ui.executeJs("var pc=document.querySelector('.preset-card[data-preset=\"neo\"]');if(pc){pc.click();}");
            boolean focusCleared = waitUntil(() -> Boolean.FALSE.equals(lastInputFocused.get()), 3_000L, 40);
            boolean presetApplied = waitUntil(() -> applyPresetCount.get() > 0, 3_000L, 40);
            waitForNewPaint(ui, pBefore3, 5_000L);
            sleep(300L);

            Path png3 = outDir.resolve("ui_03_theme_colorpicker_1080p.png");
            PngStats s3 = captureAndSavePng(ui, png3, 1920, 1080, 50_000, 32);

            // Shot 4: 4K scaled Queue (3840x2160, dpiScale=2.0, RECOVERING badge)
            String mockStateJson4k = buildMockUiStateJson(2.0, "RECOVERING", 2, 0.62, "DOWNLOADING", "teto");
            ui.resize(3840, 2160);
            long pBefore4 = ui.renderer.getTotalPaints();
            ui.executeJs("window.__cinemaOpen('queue', " + mockStateJson4k + ");"
                    + "if(typeof window.__cinemaPush==='function'){window.__cinemaPush(" + mockStateJson4k + ");}");
            boolean got4kFrame = waitUntil(() -> {
                int[] sz = new int[2];
                ui.renderer.copyLastFrameArgb(sz);
                return sz[0] == 3840 && sz[1] == 2160 && ui.renderer.getTotalPaints() > pBefore4;
            }, 10_000L, 80);
            sleep(400L);

            Path png4 = outDir.resolve("ui_04_queue_4k_scaled.png");
            PngStats s4 = captureAndSavePng(ui, png4, 3840, 2160, 150_000, 32);

            boolean passed = routerAttached
                    && s1.valid && s2.valid && s3.valid && s4.valid && got4kFrame
                    && focusEntered && focusCleared && presetApplied;

            String metrics = String.format(Locale.ROOT,
                    "url=%s router=%s focusTrue=%d focusCleared=%s preset=%s(n=%d) "
                            + "p1=%s p2=%s p3=%s p4=%s(4k=%s) rpcs=%d",
                    uiUrl, routerAttached, inputFocusTrueCount.get(), focusCleared,
                    lastPreset.get(), applyPresetCount.get(),
                    s1.summary(), s2.summary(), s3.summary(), s4.summary(), got4kFrame, rpcLog.size());
            return new ScenarioOutcome(passed, metrics);
        } finally {
            CefUtil.setUiLoadEndListener(null);
            CefUtil.setUiLoadErrorListener(null);
            CefUtil.detachUiMessageRouter();
            ui.shutdown();
            sleep(200L);
        }
    }

    // =========================================================================
    // Scenario 8: ui_scroll_and_scrollbar_drag (empirical wheel + thumb + track + click)
    // =========================================================================
    private ScenarioOutcome scenarioUiScrollAndScrollbarDrag() throws Exception {
        CountDownLatch uiLoadLatch = new CountDownLatch(1);
        AtomicReference<String> probeReply = new AtomicReference<>("");
        AtomicReference<CountDownLatch> probeLatch = new AtomicReference<>(new CountDownLatch(1));

        CefUtil.setUiLoadEndListener(uiLoadLatch::countDown);
        CefUtil.attachUiMessageRouter(new CefMessageRouterHandlerAdapter() {
            @Override
            public boolean onQuery(
                    CefBrowser browser,
                    CefFrame frame,
                    long queryId,
                    String request,
                    boolean persistent,
                    CefQueryCallback callback
            ) {
                if (request != null && request.startsWith("PROBE:")) {
                    probeReply.set(request.substring("PROBE:".length()));
                    probeLatch.get().countDown();
                }
                if (callback != null) {
                    callback.success("{\"ok\":true}");
                }
                return true;
            }
        });

        String uiUrl = CefUtil.getUiBaseUrl();
        CefBrowserUi ui = CefUtil.createUiBrowser(uiUrl, 1920, 1080, 60);
        if (ui == null) {
            return ScenarioOutcome.fail("CefUtil.createUiBrowser() returned null");
        }
        try {
            ui.setVisibleAndRate(true, 60);
            boolean loaded = uiLoadLatch.await(8, TimeUnit.SECONDS);
            if (!loaded) {
                String fallbackUrl = CinemaUiSchemeHandlerFactory.ensureLoopbackServer();
                uiLoadLatch = new CountDownLatch(1);
                CefUtil.setUiLoadEndListener(uiLoadLatch::countDown);
                ui.loadURL(fallbackUrl);
                loaded = uiLoadLatch.await(8, TimeUnit.SECONDS);
            }
            if (!loaded) {
                return ScenarioOutcome.fail("UI failed to load for scroll/drag test");
            }
            sleep(350L);

            String mockState = buildMockUiStateJson(1.0, "PLAYING", 0, 0.5, "IDLE", "teto");
            ui.executeJs("window.__cinemaOpen('settings', " + mockState + ");"
                    + "var c=document.getElementById('settings-container');"
                    + "if(c){var spacer=document.createElement('div');spacer.style.height='1800px';spacer.style.gridColumn='1 / -1';c.appendChild(spacer);}"
                    + "var v=document.getElementById('view-settings');if(v){v.scrollTop=0;}");
            sleep(400L);

            // Helper to query scroll metrics and rect via window.cinemaQuery
            java.util.function.Function<String, String> evalProbe = (jsExpr) -> {
                probeReply.set("");
                CountDownLatch l = new CountDownLatch(1);
                probeLatch.set(l);
                ui.executeJs("try{var res=(" + jsExpr + ");window.cinemaQuery({request:'PROBE:'+res,onSuccess:function(){},onFailure:function(){}});}catch(e){window.cinemaQuery({request:'PROBE:ERR:'+e,onSuccess:function(){},onFailure:function(){}});}");
                try {
                    l.await(3, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                }
                return probeReply.get();
            };

            String rectRaw = evalProbe.apply(
                    "(function(){var el=document.getElementById('view-settings');var r=el.getBoundingClientRect();"
                            + "var sb=Math.max(0,el.offsetWidth-el.clientWidth);"
                            + "return [Math.round(r.left),Math.round(r.top),Math.round(r.right),Math.round(r.bottom),Math.round(el.scrollHeight),Math.round(el.clientHeight),Math.round(sb)].join(',');})()"
            );
            System.out.println("SCROLL_RECT (l,t,r,b,sh,ch,sb)=" + rectRaw);
            String[] rp = rectRaw.split(",");
            if (rp.length < 7) {
                return ScenarioOutcome.fail("Failed to read #view-settings rect: " + rectRaw);
            }
            int left = Integer.parseInt(rp[0]);
            int top = Integer.parseInt(rp[1]);
            int right = Integer.parseInt(rp[2]);
            int bottom = Integer.parseInt(rp[3]);
            int scrollH = Integer.parseInt(rp[4]);
            int clientH = Integer.parseInt(rp[5]);
            int sbW = Integer.parseInt(rp[6]);
            int midX = (left + right) / 2;
            int midY = (top + bottom) / 2;

            // Test calibrated WheelAccumulator (1 notch vs rapid spin vs up-scroll)
            com.cinemamod.fabric.gui.CinemaHtmlScreen.WheelAccumulator wheel =
                    new com.cinemamod.fabric.gui.CinemaHtmlScreen.WheelAccumulator();
            ui.executeJs("document.getElementById('view-settings').scrollTop=0;");
            sleep(80L);
            ui.sendMouseMove(midX, midY);
            long t0 = System.currentTimeMillis();
            int singleUnits = wheel.computeUnits(-1.0, t0);
            ui.sendMouseWheel(midX, midY, 0, Math.abs(singleUnits), singleUnits > 0 ? 1 : -1);
            sleep(180L);
            int oneNotchPx = Integer.parseInt(evalProbe.apply("Math.round(document.getElementById('view-settings').scrollTop)"));

            // Scroll back UP 1 notch
            int upUnits = wheel.computeUnits(1.0, t0 + 250L);
            ui.sendMouseWheel(midX, midY, 0, Math.abs(upUnits), upUnits > 0 ? 1 : -1);
            sleep(180L);
            int afterUpPx = Integer.parseInt(evalProbe.apply("Math.round(document.getElementById('view-settings').scrollTop)"));

            // Fast multi-tick spin (proportional + momentum boost)
            wheel.reset();
            ui.executeJs("document.getElementById('view-settings').scrollTop=0;");
            sleep(80L);
            long tf = System.currentTimeMillis();
            int fastTotalUnits = 0;
            for (int i = 0; i < 3; i++) {
                int u = wheel.computeUnits(-2.0, tf + i * 25L);
                fastTotalUnits += u;
                ui.sendMouseWheel(midX, midY, 0, Math.abs(u), u > 0 ? 1 : -1);
                sleep(25L);
            }
            sleep(220L);
            int fastSpinPx = Integer.parseInt(evalProbe.apply("Math.round(document.getElementById('view-settings').scrollTop)"));
            System.out.println("CALIBRATED_WHEEL: 1notch=" + oneNotchPx + "px(u=" + singleUnits + ") afterUp=" + afterUpPx
                    + "px fastSpin=" + fastSpinPx + "px(totalU=" + fastTotalUnits + ")");

            // Check native scrollbar thumb drag (down then up) over full ~1800px range!
            ui.executeJs("document.getElementById('view-settings').scrollTop=0;");
            sleep(120L);
            int sbCenterX = right - Math.max(4, sbW / 2);
            int thumbH = Math.max(36, (int) Math.round((double) clientH * clientH / Math.max(1, scrollH)));
            int thumbStartY = top + Math.min(thumbH / 2, 24);
            int thumbDragDownY = Math.min(bottom - 15, thumbStartY + 260);
            int thumbDragUpY = Math.max(top + 8, thumbDragDownY - 150);

            ui.sendMouseMove(sbCenterX, thumbStartY);
            sleep(60L);
            ui.sendMousePress(sbCenterX, thumbStartY, 1, 0, false);
            sleep(60L);
            for (int step = 1; step <= 6; step++) {
                int y = thumbStartY + (thumbDragDownY - thumbStartY) * step / 6;
                ui.sendMouseDrag(sbCenterX, y, 1, 0);
                sleep(30L);
            }
            int dragDownTop = Integer.parseInt(evalProbe.apply("Math.round(document.getElementById('view-settings').scrollTop)"));
            for (int step = 1; step <= 5; step++) {
                int y = thumbDragDownY + (thumbDragUpY - thumbDragDownY) * step / 5;
                ui.sendMouseDrag(sbCenterX, y, 1, 0);
                sleep(30L);
            }
            int dragUpTop = Integer.parseInt(evalProbe.apply("Math.round(document.getElementById('view-settings').scrollTop)"));
            ui.sendMouseRelease(sbCenterX, thumbDragUpY, 1, 0);
            sleep(100L);
            System.out.println("SCROLLBAR_DRAG: sbW=" + sbW + " maxScroll=" + (scrollH - clientH)
                    + " sbX=" + sbCenterX + " startY=" + thumbStartY + " downY=" + thumbDragDownY
                    + " -> scrollTop=" + dragDownTop + " | upY=" + thumbDragUpY + " -> scrollTop=" + dragUpTop);

            // Check native scrollbar track click below thumb!
            ui.executeJs("document.getElementById('view-settings').scrollTop=0;");
            sleep(120L);
            int trackClickY = Math.min(bottom - 15, top + clientH - 40);
            ui.sendMouseMove(sbCenterX, trackClickY);
            sleep(50L);
            ui.sendMousePress(sbCenterX, trackClickY, 1, 0, false);
            sleep(60L);
            ui.sendMouseRelease(sbCenterX, trackClickY, 1, 0);
            sleep(180L);
            int trackClickTop = Integer.parseInt(evalProbe.apply("Math.round(document.getElementById('view-settings').scrollTop)"));
            System.out.println("SCROLLBAR_TRACK_CLICK: clickY=" + trackClickY + " -> scrollTop=" + trackClickTop);

            // Check regular tab button click WITHOUT synthetic MOUSE_CLICKED
            String tabRectRaw = evalProbe.apply(
                    "(function(){var el=document.querySelector('.nav-tab[data-route=\"queue\"]');var r=el.getBoundingClientRect();"
                            + "return [Math.round(r.left+r.width/2),Math.round(r.top+r.height/2)].join(',');})()"
            );
            String[] tp = tabRectRaw.split(",");
            int tx = Integer.parseInt(tp[0]);
            int ty = Integer.parseInt(tp[1]);
            ui.sendMouseMove(tx, ty);
            sleep(40L);
            ui.sendMousePress(tx, ty, 1, 0, false);
            sleep(40L);
            ui.sendMouseRelease(tx, ty, 1, 0);
            sleep(200L);
            String activeTab = evalProbe.apply("document.querySelector('.nav-tab.is-active')?.dataset?.route||''");
            System.out.println("BUTTON_CLICK_TEST: activeTab=" + activeTab);

            boolean passed = sbW >= 8
                    && oneNotchPx >= 80 && oneNotchPx <= 160
                    && afterUpPx < 10
                    && fastSpinPx > oneNotchPx * 4
                    && dragDownTop > 400
                    && dragUpTop < dragDownTop - 200
                    && trackClickTop > 300
                    && "queue".equals(activeTab);

            String metrics = String.format(Locale.ROOT,
                    "sbW=%d maxScroll=%d 1notch=%dpx up=%dpx fast=%dpx dragDown=%d dragUp=%d trackClick=%d tab=%s",
                    sbW, scrollH - clientH, oneNotchPx, afterUpPx, fastSpinPx, dragDownTop, dragUpTop, trackClickTop, activeTab);
            return new ScenarioOutcome(passed, metrics);
        } finally {
            CefUtil.setUiLoadEndListener(null);
            CefUtil.setUiLoadErrorListener(null);
            CefUtil.detachUiMessageRouter();
            ui.shutdown();
            sleep(200L);
        }
    }

    // =========================================================================
    // Scenario 9: lifecycle_zombie_check (10x create/close + dispose -> 0 zombies)
    // =========================================================================
    private ScenarioOutcome scenarioLifecycleZombieCheck() throws Exception {
        Runtime rt = Runtime.getRuntime();
        int threadsStart = Thread.activeCount();
        long memStartMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L);

        int cycles = 10;
        int paintedCycles = 0;
        for (int i = 1; i <= cycles; i++) {
            HarnessScreen s = new HarnessScreen();
            InspectableCinemaBrowser b = createInspectableBrowser(mockBaseUrl + "/mock/color", 640, 360, s);
            boolean painted = waitUntil(() -> b.renderer.getTotalPaints() > 0, 2_500L, 50);
            if (painted) {
                paintedCycles++;
            }
            safeClose(b);
            sleep(150L);
        }

        int threadsBeforeDispose = Thread.activeCount();
        long memBeforeDisposeMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L);

        CefUtil.dispose();
        sleep(2_000L);

        List<ProcessHandle> aliveHelpers = findAllHelperProcesses();
        List<Long> aliveHelperPids = aliveHelpers.stream().map(ProcessHandle::pid).toList();
        List<Long> aliveRenderers = findRendererHelperProcesses().stream().map(ProcessHandle::pid).toList();
        // Record descendant PIDs so the caller can confirm 0 orphan zombies remain after JVM exit.
        try {
            Files.writeString(
                    outDir.resolve("last_helper_pids.txt"),
                    aliveHelperPids.stream().map(String::valueOf).reduce((a, b) -> a + "\n" + b).orElse(""),
                    StandardCharsets.UTF_8
            );
        } catch (IOException ignored) {
        }
        int threadsAfterDispose = Thread.activeCount();
        // In JCEF 150 multi-threaded message loop mode, libcef's IO thread keeps GPU/network utility
        // helpers alive until JVM exit; renderer helpers MUST be 0 immediately after browser close & dispose.
        boolean passed = (paintedCycles == cycles) && aliveRenderers.isEmpty();

        String metrics = String.format(Locale.ROOT,
                "cycles=%d paintedCycles=%d threads=%d->%d->%d heapMB=%d->%d aliveRenderers=%d aliveUtilities=%d(pids=%s)",
                cycles, paintedCycles, threadsStart, threadsBeforeDispose, threadsAfterDispose,
                memStartMb, memBeforeDisposeMb, aliveRenderers.size(), aliveHelperPids.size(), aliveHelperPids);
        return new ScenarioOutcome(passed, metrics);
    }

    // =========================================================================
    // Helpers
    // =========================================================================
    private static InspectableCinemaBrowser createInspectableBrowser(
            String url, int width, int height, HarnessScreen ownerScreen
    ) {
        int w = Math.max(16, width);
        int h = Math.max(16, height);
        InspectableCinemaBrowser browser = new InspectableCinemaBrowser(url, w, h, ownerScreen);
        browser.renderer.setAmbientSupport(false);
        browser.setCloseAllowed();
        browser.createImmediately();
        browser.resize(w, h);
        browser.setWindowVisibility(true);
        browser.setFocus(true);
        return browser;
    }

    private static void safeClose(CefBrowserCinema browser) {
        if (browser != null && !browser.isClosed()) {
            try {
                browser.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private static boolean hasFailureCode(HarnessScreen screen, String expectedCode) {
        for (String f : screen.loadFailures) {
            if (f != null && f.startsWith(expectedCode)) {
                return true;
            }
        }
        return false;
    }

    private static void waitForNewPaint(CefBrowserUi ui, long prevPaints, long timeoutMs) throws InterruptedException {
        waitUntil(() -> ui.renderer.getTotalPaints() > prevPaints, timeoutMs, 40);
    }

    private static PngStats captureAndSavePng(
            CefBrowserUi ui,
            Path file,
            int expectedW,
            int expectedH,
            int minOpaquePixels,
            int minUniqueColors
    ) throws IOException {
        int[] sz = new int[2];
        int[] argb = ui.renderer.copyLastFrameArgb(sz);
        if (argb == null || sz[0] <= 0 || sz[1] <= 0) {
            return new PngStats(false, 0, 0, 0, 0, 0, file.getFileName().toString(), "no frame");
        }
        int w = sz[0];
        int h = sz[1];
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        img.setRGB(0, 0, w, h, argb, 0, w);
        ImageIO.write(img, "PNG", file.toFile());
        long fileBytes = Files.size(file);

        int opaqueCount = 0;
        Set<Integer> quantizedColors = new HashSet<>();
        int sampleStep = Math.max(1, (w * h) / 25_000);
        for (int i = 0; i < argb.length; i++) {
            int p = argb[i];
            int a = (p >>> 24) & 0xFF;
            if (a > 16) {
                opaqueCount++;
            }
            if (i % sampleStep == 0 && a > 16 && quantizedColors.size() < 4096) {
                int q = (p & 0x00F0F0F0); // 4-bit per channel quantization
                quantizedColors.add(q);
            }
        }

        boolean sizeMatch = (w == expectedW && h == expectedH);
        boolean valid = fileBytes > 0 && sizeMatch
                && opaqueCount >= minOpaquePixels
                && quantizedColors.size() >= minUniqueColors;
        String note = sizeMatch ? "" : ("sizeMismatch expected=" + expectedW + "x" + expectedH);
        return new PngStats(valid, w, h, fileBytes, opaqueCount, quantizedColors.size(),
                file.getFileName().toString(), note);
    }

    private static List<ProcessHandle> findAllHelperProcesses() {
        List<ProcessHandle> list = new ArrayList<>();
        ProcessHandle.current().descendants().forEach(h -> {
            try {
                if (!h.isAlive()) {
                    return;
                }
                String cmd = h.info().command().orElse("").toLowerCase(Locale.ROOT);
                String cmdLine = h.info().commandLine().orElse("").toLowerCase(Locale.ROOT);
                if (cmd.contains("jcef_helper") || cmd.contains("jcef helper")
                        || cmdLine.contains("jcef_helper") || cmdLine.contains("jcef helper")) {
                    list.add(h);
                }
            } catch (Throwable ignored) {
            }
        });
        return list;
    }

    private static List<ProcessHandle> findRendererHelperProcesses() {
        List<ProcessHandle> list = new ArrayList<>();
        List<ProcessHandle> helpers = findAllHelperProcesses();
        for (ProcessHandle h : helpers) {
            try {
                String cmdLine = h.info().commandLine().orElse("").toLowerCase(Locale.ROOT);
                if (cmdLine.contains("--type=renderer")
                        && !cmdLine.contains("--type=gpu-process")
                        && !cmdLine.contains("--type=utility")) {
                    list.add(h);
                }
            } catch (Throwable ignored) {
            }
        }
        if (!list.isEmpty()) {
            return list;
        }
        // Windows fallback: Java ProcessHandle.info().commandLine() is often empty for child CEF helpers
        Set<Long> helperPids = new HashSet<>();
        for (ProcessHandle h : helpers) {
            helperPids.add(h.pid());
        }
        try {
            long selfPid = ProcessHandle.current().pid();
            String psScript = "Get-CimInstance Win32_Process -Filter \"Name like '%jcef_helper%'\" | ForEach-Object { \"$($_.ProcessId)|$($_.ParentProcessId)|$($_.CommandLine)\" }";
            String encoded = java.util.Base64.getEncoder().encodeToString(psScript.getBytes(StandardCharsets.UTF_16LE));
            Process p = new ProcessBuilder(
                    "powershell.exe", "-NoProfile", "-EncodedCommand", encoded
            ).redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            p.waitFor(8, TimeUnit.SECONDS);
            System.out.println("CIM jcef_helper scan (self=" + selfPid + ", helpers=" + helpers.size() + "): found " + out.trim().split("\\R").length + " line(s)");
            for (String line : out.split("\\R")) {
                String[] parts = line.split("\\|", 3);
                if (parts.length < 3) continue;
                long pid;
                long ppid;
                try {
                    pid = Long.parseLong(parts[0].trim());
                    ppid = Long.parseLong(parts[1].trim());
                } catch (NumberFormatException ignored) {
                    continue;
                }
                String cl = parts[2].toLowerCase(Locale.ROOT);
                if ((helperPids.contains(pid) || ppid == selfPid)
                        && cl.contains("--type=renderer")
                        && !cl.contains("--type=gpu-process")
                        && !cl.contains("--type=utility")) {
                    ProcessHandle.of(pid).filter(ProcessHandle::isAlive).ifPresent(list::add);
                }
            }
        } catch (Throwable t) {
            System.out.println("CIM scan failed: " + t.getMessage());
        }
        return list;
    }

    private static boolean waitUntil(Check cond, long timeoutMs, long pollMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (cond.ok()) {
                return true;
            }
            Thread.sleep(pollMs);
        }
        return cond.ok();
    }

    private static void sleep(long ms) throws InterruptedException {
        Thread.sleep(ms);
    }

    private static String extractString(Pattern p, String text) {
        if (text == null) {
            return null;
        }
        Matcher m = p.matcher(text);
        return m.find() ? m.group(1) : null;
    }

    private static int extractInt(Pattern p, String text, int fallback) {
        String s = extractString(p, text);
        if (s == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static double extractDouble(Pattern p, String text, double fallback) {
        String s = extractString(p, text);
        if (s == null) {
            return fallback;
        }
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    // =========================================================================
    // Mock HTTP Server for Scenarios 1-6 & 8
    // =========================================================================
    private void startMockServer() throws IOException {
        mockExecutor = Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "stress-mock-http");
            t.setDaemon(true);
            return t;
        });
        mockServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        mockServer.setExecutor(mockExecutor);
        mockServer.createContext("/mock/player.html", ex -> sendHtml(ex, 200, null, MOCK_PLAYER_HTML));
        mockServer.createContext("/mock/http502", ex -> sendHtml(ex, 502, null, "<html><body><h1>502 Bad Gateway</h1></body></html>"));
        mockServer.createContext("/mock/http404", ex -> sendHtml(ex, 404, null, "<html><body><h1>404 Not Found</h1></body></html>"));
        mockServer.createContext("/mock/slow", ex -> {
            try {
                Thread.sleep(8_000L);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
            sendHtml(ex, 200, null, "<html><body><h1>Delayed 8s</h1></body></html>");
        });
        mockServer.createContext("/mock/premature_end", ex -> sendHtml(ex, 200, null, MOCK_PREMATURE_END_HTML));
        mockServer.createContext("/mock/black", ex -> sendHtml(ex, 200, null, MOCK_BLACK_HTML));
        mockServer.createContext("/mock/color", ex -> sendHtml(ex, 200, null, MOCK_COLOR_HTML));
        mockServer.createContext("/mock/timer", ex -> sendHtml(ex, 200, null, MOCK_TIMER_HTML));
        mockServer.createContext("/mock/csp_spam", ex ->
                sendHtml(ex, 200, "default-src 'self' 'unsafe-inline'", MOCK_CSP_SPAM_HTML));
        mockServer.start();
        mockBaseUrl = "http://127.0.0.1:" + mockServer.getAddress().getPort();
        System.out.println("Mock HTTP server started at " + mockBaseUrl);
    }

    private void stopMockServer() {
        if (mockServer != null) {
            try {
                mockServer.stop(0);
            } catch (Throwable ignored) {
            }
            mockServer = null;
        }
        if (mockExecutor != null) {
            mockExecutor.shutdownNow();
            mockExecutor = null;
        }
    }

    private static void sendHtml(HttpExchange ex, int status, String cspHeader, String body) throws IOException {
        try {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            ex.getResponseHeaders().add("Cache-Control", "no-store");
            if (cspHeader != null) {
                ex.getResponseHeaders().add("Content-Security-Policy", cspHeader);
            }
            ex.sendResponseHeaders(status, bytes.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(bytes);
            }
        } catch (IOException ignored) {
            // Client aborted (expected for /mock/slow)
        } finally {
            ex.close();
        }
    }

    // =========================================================================
    // Mock HTML payloads
    // =========================================================================
    private static final String MOCK_PLAYER_HTML = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>mock-player</title></head>
            <body style="margin:0;background:#101420;overflow:hidden;">
            <canvas id="c" width="800" height="450" style="width:100vw;height:100vh;display:block;"></canvas>
            <script>
            (function(){
              const canvas = document.getElementById('c');
              const ctx = canvas.getContext('2d');
              window.__gen = 0;
              window.__currentVideo = '';
              window.__volume = 1.0;
              window.__seekSec = 0;
              window.__activeTimer = null;
              window.__staleInterference = 0;
              let frame = 0;

              function emit(obj){
                console.log('[CINEMA_STATE]' + JSON.stringify(obj));
              }

              function draw(){
                frame++;
                const hue = (window.__gen * 37 + frame * 3) % 360;
                ctx.fillStyle = 'hsl(' + hue + ', 65%, 22%)';
                ctx.fillRect(0, 0, canvas.width, canvas.height);
                ctx.fillStyle = 'hsl(' + ((hue + 140) % 360) + ', 85%, 58%)';
                const x = (frame * 9) % (canvas.width - 120);
                ctx.fillRect(x, 60, 120, 120);
                ctx.fillStyle = '#ffffff';
                ctx.font = 'bold 42px sans-serif';
                ctx.fillText('VIDEO: ' + (window.__currentVideo || 'IDLE'), 48, 280);
                ctx.font = '28px monospace';
                ctx.fillText('GEN=' + window.__gen + ' SEEK=' + window.__seekSec + 's VOL=' + window.__volume.toFixed(2) + ' F=' + frame, 48, 340);
                requestAnimationFrame(draw);
              }
              draw();

              window.th_video = function(id, startSec){
                if (window.__activeTimer !== null) {
                  clearInterval(window.__activeTimer);
                  window.__activeTimer = null;
                }
                const myGen = ++window.__gen;
                const myId = String(id || 'unknown');
                window.__currentVideo = myId;
                window.__seekSec = Number(startSec || 0);
                document.title = myId;
                emit({ state: 'playing', videoId: myId, gen: myGen, t: window.__seekSec });
                const timerId = setInterval(function(){
                  if (myGen !== window.__gen) {
                    clearInterval(timerId);
                    window.__staleInterference++;
                    emit({ state: 'stale_interference', videoId: myId, gen: myGen, t: window.__seekSec });
                    return;
                  }
                  window.__seekSec += 0.25;
                  emit({ state: 'playing', videoId: myId, gen: myGen, t: window.__seekSec });
                }, 250);
                window.__activeTimer = timerId;
              };

              window.th_seek = function(sec){
                window.__seekSec = Number(sec || 0);
                emit({ state: 'seek', videoId: window.__currentVideo, gen: window.__gen, t: window.__seekSec });
              };

              window.th_volume = function(vol){
                window.__volume = Number(vol || 0);
              };

              const params = new URLSearchParams(window.location.search);
              const initialId = params.get('id');
              if (initialId) {
                window.th_video(initialId, 0);
              }
            })();
            </script>
            </body>
            </html>
            """;

    private static final String MOCK_PREMATURE_END_HTML = """
            <!DOCTYPE html>
            <html><head><meta charset="utf-8"><title>premature_end</title></head>
            <body style="margin:0;background:#220810;color:#fff;font-family:sans-serif;padding:40px;">
              <h2>Premature End Simulation</h2>
              <script>
                console.log('[CINEMA_STATE]{"state":"premature_ended","t":12}');
              </script>
            </body></html>
            """;

    private static final String MOCK_BLACK_HTML = """
            <!DOCTYPE html>
            <html><head><meta charset="utf-8"><title>black</title></head>
            <body style="margin:0;padding:0;width:100vw;height:100vh;background:#000000;overflow:hidden;"></body>
            </html>
            """;

    private static final String MOCK_COLOR_HTML = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>color</title></head>
            <body style="margin:0;overflow:hidden;background:#081828;">
            <canvas id="c" width="800" height="450" style="width:100vw;height:100vh;display:block;"></canvas>
            <script>
            (function(){
              const c = document.getElementById('c');
              const ctx = c.getContext('2d');
              let f = 0;
              function render(){
                f++;
                const grad = ctx.createLinearGradient(0, 0, c.width, c.height);
                grad.addColorStop(0, 'hsl(' + ((f * 4) % 360) + ', 90%, 50%)');
                grad.addColorStop(1, 'hsl(' + ((f * 4 + 160) % 360) + ', 90%, 40%)');
                ctx.fillStyle = grad;
                ctx.fillRect(0, 0, c.width, c.height);
                ctx.fillStyle = '#ffffff';
                ctx.fillRect((f * 11) % (c.width - 90), (f * 5) % (c.height - 90), 90, 90);
                ctx.fillStyle = '#111111';
                ctx.font = 'bold 40px sans-serif';
                ctx.fillText('COLOR FRAME ' + f, 36, 70);
                requestAnimationFrame(render);
              }
              render();
            })();
            </script>
            </body></html>
            """;

    private static final String MOCK_TIMER_HTML = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>timer</title></head>
            <body style="margin:0;overflow:hidden;background:#0f172a;">
            <canvas id="c" width="800" height="450" style="width:100vw;height:100vh;display:block;"></canvas>
            <script>
            (function(){
              const c = document.getElementById('c');
              const ctx = c.getContext('2d');
              window.__tickCount = 0;
              window.__rafCount = 0;
              const startWall = performance.now();

              setInterval(function(){
                window.__tickCount++;
                const elapsedMs = performance.now() - startWall;
                if (window.__tickCount % 5 === 0 || window.__tickCount <= 2) {
                  console.log('[CINEMA_STATE]' + JSON.stringify({
                    state: 'tick',
                    tick: window.__tickCount,
                    raf: window.__rafCount,
                    elapsedMs: Math.round(elapsedMs)
                  }));
                }
              }, 100);

              function draw(){
                window.__rafCount++;
                const elapsedMs = Math.round(performance.now() - startWall);
                ctx.fillStyle = 'hsl(' + ((window.__rafCount * 5) % 360) + ', 55%, 24%)';
                ctx.fillRect(0, 0, c.width, c.height);
                ctx.fillStyle = '#38bdf8';
                ctx.fillRect((window.__rafCount * 13) % (c.width - 80), 40, 80, 80);
                ctx.fillStyle = '#ffffff';
                ctx.font = 'bold 44px monospace';
                ctx.fillText('TICK: ' + window.__tickCount, 48, 220);
                ctx.fillText('RAF : ' + window.__rafCount, 48, 285);
                ctx.fillText('MS  : ' + elapsedMs, 48, 350);
                requestAnimationFrame(draw);
              }
              draw();
            })();
            </script>
            </body></html>
            """;

    private static final String MOCK_CSP_SPAM_HTML = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="utf-8"><title>csp_spam</title></head>
            <body style="margin:0;background:#1a1a2e;color:#eee;font-family:sans-serif;padding:24px;">
              <h3>CSP Spam Filter Test</h3>
              <script>
              (function(){
                for (let i = 0; i < 500; i++) {
                  if (i % 3 === 0) {
                    console.error("Refused to load script 'https://blocked.example/" + (i % 10) + ".js' because it violates the following Content Security Policy directive: \\"default-src 'self'\\".");
                  } else if (i % 3 === 1) {
                    console.error("No available adapters for WebGPU device request #" + i);
                  } else {
                    console.error("The powerPreference option is currently ignored when calling requestAdapter() #" + i);
                  }
                }
                console.log('[CINEMA_STATE]{"state":"csp_spam_done","count":500}');
              })();
              </script>
            </body></html>
            """;

    // =========================================================================
    // Mock HTML5 UI state JSON (matches app.js schema)
    // =========================================================================
    private static String svgThumbDataUri(String title, String c1, String c2) {
        String svg = "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 320 180'>"
                + "<defs><linearGradient id='g' x1='0' y1='0' x2='1' y2='1'>"
                + "<stop offset='0%' stop-color='" + c1 + "'/>"
                + "<stop offset='100%' stop-color='" + c2 + "'/>"
                + "</linearGradient></defs>"
                + "<rect width='320' height='180' fill='url(#g)'/>"
                + "<polygon points='0,180 120,0 210,0 90,180' fill='rgba(255,255,255,0.10)'/>"
                + "<circle cx='245' cy='88' r='48' fill='none' stroke='rgba(255,255,255,0.28)' stroke-width='3'/>"
                + "<text x='22' y='148' fill='#ffffff' font-family='sans-serif' font-size='18' font-weight='800'>"
                + title + "</text></svg>";
        String b64 = java.util.Base64.getEncoder().encodeToString(svg.getBytes(StandardCharsets.UTF_8));
        return "data:image/svg+xml;base64," + b64;
    }

    private static String buildMockUiStateJson(
            double dpiScale,
            String playbackState,
            int recoveryAttempts,
            double updateProgress,
            String updateStatus,
            String themeKey
    ) {
        String tNow = svgThumbDataUri("GLORY DAY // MV", "#E63956", "#10121C");
        String t1 = svgThumbDataUri("TETORIS // 01", "#C81E4C", "#181422");
        String t2 = svgThumbDataUri("NEON LIVE // 02", "#2563EB", "#0F172A");
        String t3 = svgThumbDataUri("CHILL RADIO", "#059669", "#0B1A16");

        return "{"
                + "\"route\":\"queue\","
                + "\"locale\":\"ko_kr\","
                + "\"dpiScale\":" + dpiScale + ","
                + "\"keybinds\":{\"queue\":\"R\",\"browser\":\"G\"},"
                + "\"update\":{"
                + "\"available\":true,"
                + "\"latest\":\"26.3.6\",\"latestVersion\":\"26.3.6\","
                + "\"current\":\"26.3.5\",\"currentVersion\":\"26.3.5\","
                + "\"releaseUrl\":\"https://github.com/tuptop16-ux/CinemaMod-Fabric-26.3/releases\","
                + "\"canAutoUpdate\":true,"
                + "\"status\":\"" + updateStatus + "\","
                + "\"progress\":" + updateProgress + ","
                + "\"downloadedBytes\":6200000,\"totalBytes\":10000000,"
                + "\"error\":\"\",\"assetName\":\"cinemamod-26.3.6-windows_amd64.jar\""
                + "},"
                + "\"sync\":{"
                + "\"connected\":true,\"screensReceived\":true,"
                + "\"screenCount\":2,\"activeScreenCount\":1,"
                + "\"cinemaServerActive\":true,\"screenSyncStatus\":\"\""
                + "},"
                + "\"nowPlaying\":{"
                + "\"service\":\"YOUTUBE\",\"id\":\"RW7sGVMXctc\","
                + "\"title\":\"DJMAX RESPECT V — GLORY DAY (Extended Festival Mix) [4K 60FPS]\","
                + "\"poster\":\"TetoDJ\","
                + "\"thumbnailUrl\":\"" + tNow + "\","
                + "\"durationSeconds\":268,\"elapsedSeconds\":94,"
                + "\"livestream\":false,\"paused\":false,\"owned\":true,"
                + "\"playbackState\":\"" + playbackState + "\","
                + "\"playbackError\":\"\",\"recoveryAttempts\":" + recoveryAttempts + ","
                + "\"softSuspended\":false"
                + "},"
                + "\"queue\":["
                + "{\"service\":\"YOUTUBE\",\"id\":\"q01\",\"title\":\"카사네 테토 — 테토리스 (Tetoris) Official MV\",\"poster\":\"SaruGuest\",\"thumbnailUrl\":\"" + t1 + "\",\"durationSeconds\":184,\"durationString\":\"3:04\",\"livestream\":false,\"score\":5,\"clientState\":1,\"owner\":true},"
                + "{\"service\":\"YOUTUBE\",\"id\":\"q02\",\"title\":\"NIGHT TRAVELER — Midnight Neon Live [TOKYO]\",\"poster\":\"NeoCube\",\"thumbnailUrl\":\"" + t2 + "\",\"durationSeconds\":242,\"durationString\":\"4:02\",\"livestream\":false,\"score\":3,\"clientState\":0,\"owner\":false},"
                + "{\"service\":\"YOUTUBE\",\"id\":\"q03\",\"title\":\"Lo-Fi Minecraft Cinema Radio — 24/7 Beats\",\"poster\":\"BuilderKim\",\"thumbnailUrl\":\"" + t3 + "\",\"durationSeconds\":0,\"durationString\":\"LIVE\",\"livestream\":true,\"score\":1,\"clientState\":0,\"owner\":false}"
                + "],"
                + "\"history\":["
                + "{\"service\":\"YOUTUBE\",\"id\":\"h01\",\"title\":\"DJMAX RESPECT V — 바람에게 부탁해 (Live Mix)\",\"poster\":\"TetoDJ\",\"thumbnailUrl\":\"" + tNow + "\",\"durationSeconds\":226,\"lastRequested\":" + (System.currentTimeMillis() - 180_000L) + ",\"timesRequested\":7}"
                + "],"
                + "\"settings\":{"
                + "\"volume\":0.62,\"muteWhenAltTabbed\":true,\"hideCrosshair\":true,"
                + "\"browserResolution\":1080,\"browserRefreshRate\":60,"
                + "\"ambientEnabled\":true,\"ambientIntensity\":0.72,\"ambientSpread\":0.45,\"ambientSidebars\":true,"
                + "\"hardwareAcceleration\":false,\"adguardDns\":true,\"subtitlesEnabled\":true,"
                + "\"browserLanguage\":\"ko-KR\",\"maxAudioDistance\":64,"
                + "\"backgroundPlayback\":true,\"unfocusedAudioMode\":\"attenuate\",\"unfocusedVolumeScale\":0.35,"
                + "\"outOfRangeMode\":\"mute_keep\",\"distanceAudioAttenuation\":true,"
                + "\"backgroundLowFpsMode\":true,\"maxBackgroundBrowsers\":2,"
                + "\"checkUpdates\":true,"
                + "\"uiTheme\":\"" + themeKey + "\",\"uiAccentColor\":\"#E63956\",\"uiPanelBgColor\":\"#15131B\",\"uiPanelAlpha\":0.90,"
                + "\"uiShowNowPlaying\":true,\"uiCompactMode\":false,\"uiFontStyle\":\"modern\",\"uiFontScale\":1.0,"
                + "\"uiCornerRadius\":0,\"uiTextMode\":\"auto\",\"uiTextColor\":\"#F5F6FA\","
                + "\"uiScaleWidth\":1.0,\"uiAccentBar\":true,\"uiOffsetX\":0,\"uiOffsetY\":0"
                + "},"
                + "\"settingsBounds\":{"
                + "\"ambientSpreadMin\":0.15,\"ambientSpreadMax\":1.0,"
                + "\"uiCornerRadiusMin\":0,\"uiCornerRadiusMax\":20,"
                + "\"uiScaleWidthMin\":0.75,\"uiScaleWidthMax\":1.35,"
                + "\"maxBackgroundBrowsersMin\":0,\"maxBackgroundBrowsersMax\":8"
                + "},"
                + "\"presets\":["
                + "{\"key\":\"teto\",\"bg\":\"#15131B\",\"accent\":\"#E63956\",\"alpha\":0.90},"
                + "{\"key\":\"obsidian\",\"bg\":\"#0C0E13\",\"accent\":\"#E2E8F0\",\"alpha\":0.92},"
                + "{\"key\":\"neo\",\"bg\":\"#0F172A\",\"accent\":\"#3B82F6\",\"alpha\":0.90},"
                + "{\"key\":\"peach\",\"bg\":\"#F5C68C\",\"accent\":\"#D95F28\",\"alpha\":0.86},"
                + "{\"key\":\"emerald\",\"bg\":\"#0E1A16\",\"accent\":\"#10B981\",\"alpha\":0.90},"
                + "{\"key\":\"violet\",\"bg\":\"#161124\",\"accent\":\"#9B5DE5\",\"alpha\":0.90},"
                + "{\"key\":\"sakura\",\"bg\":\"#FFF0F5\",\"accent\":\"#EC6B9E\",\"alpha\":0.88},"
                + "{\"key\":\"light\",\"bg\":\"#F1F5F9\",\"accent\":\"#2563EB\",\"alpha\":0.92}"
                + "],"
                + "\"choices\":{"
                + "\"resolutions\":[240,360,480,720,1080],"
                + "\"refreshRates\":[24,30,60,120,144],"
                + "\"audioDistances\":[0,32,48,64,96,128],"
                + "\"browserLanguages\":[\"ko-KR\",\"en-US\",\"ja-JP\",\"zh-CN\",\"zh-TW\",\"de-DE\",\"es-ES\",\"fr-FR\",\"pt-BR\",\"ru-RU\"],"
                + "\"fontStyles\":[\"modern\",\"bold\",\"large\",\"vanilla\"],"
                + "\"unfocusedAudioModes\":[\"keep\",\"attenuate\",\"mute\"],"
                + "\"outOfRangeModes\":[\"mute_keep\",\"keep\",\"stop\"]"
                + "}"
                + "}";
    }

    // =========================================================================
    // Helper classes (using real production CefBrowserCinema & Screen callbacks)
    // =========================================================================
    private static final class InspectableCinemaBrowser extends CefBrowserCinema {
        private final AtomicBoolean seenNonBlack = new AtomicBoolean(false);
        private final AtomicLong rawPaintCount = new AtomicLong(0L);

        InspectableCinemaBrowser(String url, int width, int height, Screen ownerScreen) {
            super(CefUtil.getCefClient(), url, false, null, width, height, ownerScreen);
        }

        boolean hasSeenNonBlackPaint() {
            return seenNonBlack.get();
        }

        void resetRawPaintObservation() {
            seenNonBlack.set(false);
            rawPaintCount.set(0L);
        }

        @Override
        public void onPaint(CefBrowser browser, boolean popup, Rectangle[] dirtyRects, ByteBuffer buffer, int width, int height) {
            if (!popup && buffer != null && width > 0 && height > 0) {
                int pixelCount = width * height;
                if (buffer.remaining() >= pixelCount * 4) {
                    rawPaintCount.incrementAndGet();
                    if (!seenNonBlack.get()) {
                        IntBuffer ints = buffer.slice().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
                        int step = Math.max(1, pixelCount / 1024);
                        for (int k = 0; k < pixelCount; k += step) {
                            int p = ints.get(k);
                            if ((p & 0xFF) > 8 || ((p >>> 8) & 0xFF) > 8 || ((p >>> 16) & 0xFF) > 8) {
                                seenNonBlack.set(true);
                                break;
                            }
                        }
                    }
                }
            }
            super.onPaint(browser, popup, dirtyRects, buffer, width, height);
        }
    }

    private static final class HarnessScreen extends Screen {
        final AtomicInteger loadStartCount = new AtomicInteger(0);
        final AtomicInteger loadEndCount = new AtomicInteger(0);
        final AtomicInteger rendererTerminatedCount = new AtomicInteger(0);
        final List<String> loadFailures = new CopyOnWriteArrayList<>();
        final List<TelemetryEvent> telemetryEvents = new CopyOnWriteArrayList<>();
        final AtomicReference<String> lastVideoId = new AtomicReference<>("");
        final AtomicInteger lastGen = new AtomicInteger(-1);
        final AtomicInteger lastTick = new AtomicInteger(0);
        final AtomicInteger lastRaf = new AtomicInteger(0);
        final AtomicReference<Double> lastPageElapsedMs = new AtomicReference<>(0.0);

        HarnessScreen() {
            super(0, 0, 0, "NORTH", 16, 9, true, true);
        }

        @Override
        public void onMainFrameLoadStart(String url) {
            loadStartCount.incrementAndGet();
        }

        @Override
        public void onLoadingStateChange(boolean isLoading) {
            // No-op for headless stress harness
        }

        @Override
        public void onMainFrameLoaded(String url) {
            loadEndCount.incrementAndGet();
        }

        @Override
        public void onLoadFailure(String errorCode, String errorText, String failedUrl) {
            loadFailures.add(errorCode + " (" + failedUrl + ")");
        }

        @Override
        public void onRendererTerminated(String status, int errorCode, String errorString) {
            rendererTerminatedCount.incrementAndGet();
        }

        @Override
        public void onJsPlaybackTelemetry(String jsonPayload) {
            if (jsonPayload == null || jsonPayload.isBlank()) {
                return;
            }
            String state = extractString(JSON_STR_STATE, jsonPayload);
            String videoId = extractString(JSON_STR_VIDEO_ID, jsonPayload);
            int gen = extractInt(JSON_NUM_GEN, jsonPayload, -1);
            int tick = extractInt(JSON_NUM_TICK, jsonPayload, -1);
            int raf = extractInt(JSON_NUM_RAF, jsonPayload, -1);
            double elapsedMs = extractDouble(JSON_NUM_ELAPSED, jsonPayload, -1.0);
            double t = extractDouble(JSON_NUM_T, jsonPayload, -1.0);
            int count = extractInt(JSON_NUM_COUNT, jsonPayload, -1);

            if (videoId != null && !videoId.isEmpty() && ("playing".equals(state) || "seek".equals(state))) {
                lastVideoId.set(videoId);
            }
            if (gen >= 0) {
                lastGen.set(gen);
            }
            if (tick >= 0) {
                lastTick.set(tick);
            }
            if (raf >= 0) {
                lastRaf.set(raf);
            }
            if (elapsedMs >= 0.0) {
                lastPageElapsedMs.set(elapsedMs);
            }

            telemetryEvents.add(new TelemetryEvent(System.currentTimeMillis(), state, videoId, gen, tick, t, count));
        }
    }

    private record TelemetryEvent(
            long timestampMs,
            String state,
            String videoId,
            int gen,
            int tick,
            double t,
            int count
    ) {}

    private record ScenarioOutcome(boolean passed, String metrics) {
        static ScenarioOutcome fail(String metrics) {
            return new ScenarioOutcome(false, metrics);
        }
    }

    private record ScenarioResult(String name, boolean passed, long durationMs, String metrics) {}

    private record PngStats(
            boolean valid,
            int width,
            int height,
            long fileBytes,
            int opaquePixels,
            int uniqueColors,
            String fileName,
            String note
    ) {
        String summary() {
            return String.format(Locale.ROOT, "%s[%dx%d,%dB,op=%d,col=%d,%s%s]",
                    fileName, width, height, fileBytes, opaquePixels, uniqueColors,
                    valid ? "OK" : "BAD", note.isEmpty() ? "" : ("," + note));
        }
    }

    @FunctionalInterface
    private interface ScenarioTask {
        ScenarioOutcome run() throws Exception;
    }

    @FunctionalInterface
    private interface Check {
        boolean ok();
    }

}
