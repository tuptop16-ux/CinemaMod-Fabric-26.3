package com.cinemamod.fabric.gui;

import com.cinemamod.fabric.CinemaMod;
import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.cef.CefBrowserUi;
import com.cinemamod.fabric.cef.CefUtil;
import com.cinemamod.fabric.util.NetworkUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Manages a single warm persistent transparent {@link CefBrowserUi} instance shared by
 * CinemaMod's unified HTML5 SPA (`queue`, `settings`, `theme`, `history`).
 *
 * Automatically falls back to the native Java screens when JCEF is unavailable.
 */
public final class CinemaUiManager {

    public static final int ACTIVE_UI_FPS = 144;
    public static final int SW_UI_FPS = 60;
    private static final long RESIZE_DEBOUNCE_MS = 50L;
    private static final long HIDE_THROTTLE_DELAY_MS = 220L;
    private static final long UI_LOAD_TIMEOUT_MS = 4500L;
    private static final int MAX_UI_RETRIES = 1;
    private static final int SW_MAX_WIDTH = 1920;
    private static final int SW_MAX_HEIGHT = 1080;

    private static final AtomicBoolean TICK_REGISTERED = new AtomicBoolean(false);
    private static final CinemaUiBridge BRIDGE = new CinemaUiBridge();

    private static CefBrowserUi browser;
    private static boolean routerAttached;
    private static boolean pageReady;
    private static boolean screenOpen;
    private static boolean inputFocused;
    private static boolean reloadScreensPending;
    private static boolean fallbackForced;
    private static int uiRetryCount;
    private static long loadStartedAtMs;
    private static String currentRoute = "queue";
    private static String pendingOpenRoute;
    private static CinemaHtmlScreen activeScreen;

    private static int pendingResizeW;
    private static int pendingResizeH;
    private static long resizeDeadlineMs;
    private static long hideThrottleDeadlineMs;

    private CinemaUiManager() {}

    // -------------------------------------------------------------------------
    // Public cross-module API (#16, #17, #18)
    // -------------------------------------------------------------------------

    public static void openQueue(@Nullable Screen parent) {
        openRoute("queue", parent);
    }

    public static void openSettings(@Nullable Screen parent) {
        openRoute("settings", parent);
    }

    public static void openHistory(@Nullable Screen parent) {
        openRoute("history", parent);
    }

    public static void openTheme(@Nullable Screen parent) {
        openRoute("theme", parent);
    }

    public static void openRoute(String route, @Nullable Screen parent) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        String normalized = CinemaUiBridge.normalizeRoute(route);
        if (!mc.isSameThread()) {
            mc.execute(() -> openRoute(normalized, parent));
            return;
        }
        ensureTickRegistered();

        if (!CefUtil.isInit() || fallbackForced) {
            openNativeFallback(mc, normalized, parent);
            return;
        }

        if (mc.gui.screen() instanceof CinemaHtmlScreen existing) {
            currentRoute = normalized;
            showAndOpen(mc, normalized);
            existing.refreshInitialKeyGuard();
            return;
        }

        CefBrowserUi ui = ensureBrowser(mc);
        if (ui == null) {
            openNativeFallback(mc, normalized, parent);
            return;
        }

        currentRoute = normalized;
        mc.gui.setScreen(new CinemaHtmlScreen(parent, normalized));
    }

    /**
     * Returns a Screen instance suitable for ModMenu's ConfigScreenFactory without calling setScreen().
     */
    public static Screen createScreenForRoute(String route, @Nullable Screen parent) {
        String normalized = CinemaUiBridge.normalizeRoute(route);
        ensureTickRegistered();
        if (!CefUtil.isInit() || fallbackForced) {
            return createNativeFallback(normalized, parent);
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && ensureBrowser(mc) == null) {
            return createNativeFallback(normalized, parent);
        }
        currentRoute = normalized;
        return new CinemaHtmlScreen(parent, normalized);
    }

    public static void notifyStateChanged() {
        BRIDGE.requestImmediatePush();
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && screenOpen && pageReady && browser != null && !browser.isClosedSafe()) {
            if (mc.isSameThread()) {
                BRIDGE.tickPush(browser);
            } else {
                mc.execute(() -> {
                    if (screenOpen && pageReady && browser != null && !browser.isClosedSafe()) {
                        BRIDGE.tickPush(browser);
                    }
                });
            }
        }
    }

    public static void resetBridgeCache() {
        BRIDGE.resetPushCache();
        reloadScreensPending = false;
        fallbackForced = false;
        uiRetryCount = 0;
        loadStartedAtMs = 0L;
    }

    public static void dispose() {
        CefUtil.setUiLoadEndListener(null);
        CefUtil.setUiLoadErrorListener(null);
        CefUtil.setUiRendererTerminatedListener(null);
        if (routerAttached) {
            CefUtil.detachUiMessageRouter();
            routerAttached = false;
        }
        if (browser != null) {
            try {
                browser.shutdown();
            } catch (Throwable ignored) {
            }
            browser = null;
        }
        pageReady = false;
        screenOpen = false;
        inputFocused = false;
        reloadScreensPending = false;
        fallbackForced = false;
        uiRetryCount = 0;
        loadStartedAtMs = 0L;
        pendingOpenRoute = null;
        activeScreen = null;
        resizeDeadlineMs = 0L;
        hideThrottleDeadlineMs = 0L;
        BRIDGE.resetPushCache();
    }

    // -------------------------------------------------------------------------
    // Lifecycle hooks used by CinemaHtmlScreen & CinemaUiBridge
    // -------------------------------------------------------------------------

    public static CefBrowserUi getBrowser() {
        return browser;
    }

    public static boolean isPageReady() {
        return pageReady;
    }

    public static boolean isScreenOpen() {
        return screenOpen;
    }

    public static String getCurrentRoute() {
        return currentRoute;
    }

    public static boolean isInputFocused() {
        return inputFocused;
    }

    static void setInputFocused(boolean focused) {
        inputFocused = focused;
        if (activeScreen != null) {
            activeScreen.onInputFocusChanged(focused);
        }
    }

    static void markScreensDirty() {
        reloadScreensPending = true;
    }

    static boolean consumeReloadScreens() {
        boolean dirty = reloadScreensPending;
        reloadScreensPending = false;
        return dirty;
    }

    static void onScreenShown(CinemaHtmlScreen screen, String route) {
        Minecraft mc = Minecraft.getInstance();
        activeScreen = screen;
        screenOpen = true;
        inputFocused = false;
        hideThrottleDeadlineMs = 0L;
        currentRoute = CinemaUiBridge.normalizeRoute(route);
        if (mc != null) {
            showAndOpen(mc, currentRoute);
        }
    }

    static void onScreenHidden(CinemaHtmlScreen screen) {
        if (activeScreen != null && activeScreen != screen) {
            return;
        }
        activeScreen = null;
        screenOpen = false;
        inputFocused = false;
        if (browser != null && !browser.isClosedSafe()) {
            try {
                browser.imeCancelComposing();
                browser.setFocus(false);
                browser.executeJs("if(typeof window.__cinemaHide==='function'){window.__cinemaHide();}");
            } catch (Throwable ignored) {
            }
            hideThrottleDeadlineMs = System.currentTimeMillis() + HIDE_THROTTLE_DELAY_MS;
        }
    }

    static int computeTargetUiFps() {
        CinemaModClient modClient = CinemaModClient.getInstance();
        boolean hwAccel = modClient != null && modClient.getVideoSettings() != null
                && modClient.getVideoSettings().isHardwareAcceleration();
        return hwAccel ? ACTIVE_UI_FPS : SW_UI_FPS;
    }

    static int[] computeBrowserViewport(int physWidth, int physHeight) {
        int w = Math.max(16, physWidth);
        int h = Math.max(16, physHeight);
        CinemaModClient modClient = CinemaModClient.getInstance();
        boolean hwAccel = modClient != null && modClient.getVideoSettings() != null
                && modClient.getVideoSettings().isHardwareAcceleration();
        // Software Chromium (hwAccel=false) degrades sharply above 1080p; keep 1:1 up to 1920x1080
        // and preserve exact aspect ratio on 1440p/4K monitors for smooth 60fps rendering.
        if (!hwAccel && (w > SW_MAX_WIDTH || h > SW_MAX_HEIGHT)) {
            double scale = Math.min((double) SW_MAX_WIDTH / w, (double) SW_MAX_HEIGHT / h);
            w = Math.max(16, (int) Math.round(w * scale));
            h = Math.max(16, (int) Math.round(h * scale));
        }
        return new int[]{w, h};
    }

    static void requestResize(int physWidth, int physHeight) {
        int[] vp = computeBrowserViewport(physWidth, physHeight);
        pendingResizeW = vp[0];
        pendingResizeH = vp[1];
        resizeDeadlineMs = System.currentTimeMillis() + RESIZE_DEBOUNCE_MS;
    }

    static void tick() {
        long now = System.currentTimeMillis();

        if (resizeDeadlineMs > 0L && now >= resizeDeadlineMs) {
            resizeDeadlineMs = 0L;
            if (browser != null && !browser.isClosedSafe() && pendingResizeW > 0 && pendingResizeH > 0) {
                browser.resize(pendingResizeW, pendingResizeH);
            }
        }

        if (!screenOpen && hideThrottleDeadlineMs > 0L && now >= hideThrottleDeadlineMs) {
            hideThrottleDeadlineMs = 0L;
            if (browser != null && !browser.isClosedSafe()) {
                browser.setVisibleAndRate(false, 1);
            }
        }

        if (screenOpen && !pageReady && browser != null && !browser.isClosedSafe()
                && loadStartedAtMs > 0L && (now - loadStartedAtMs) >= UI_LOAD_TIMEOUT_MS) {
            handleUiLoadFailure("load timeout after " + UI_LOAD_TIMEOUT_MS + "ms");
            return;
        }

        if (screenOpen && pageReady && browser != null && !browser.isClosedSafe()) {
            BRIDGE.tickPush(browser);
        }
    }

    static void closeCurrentScreen() {
        if (activeScreen != null) {
            activeScreen.onClose();
        } else {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.gui.screen() instanceof CinemaHtmlScreen html) {
                html.onClose();
            }
        }
    }

    static void closeToGame() {
        Minecraft mc = Minecraft.getInstance();
        boolean dirty = consumeReloadScreens();
        if (mc != null) {
            mc.gui.setScreen(null);
        }
        if (dirty) {
            CinemaModClient modClient = CinemaModClient.getInstance();
            if (modClient != null && modClient.getScreenManager() != null) {
                modClient.getScreenManager().reloadAll();
            }
        }
        NetworkUtil.sendShowVideoTimelinePacket();
    }

    static void openVideoRequestBrowser() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        if (consumeReloadScreens()) {
            CinemaModClient modClient = CinemaModClient.getInstance();
            if (modClient != null && modClient.getScreenManager() != null) {
                modClient.getScreenManager().reloadAll();
            }
        }
        Screen returnTarget = activeScreen;
        if (returnTarget == null && mc.gui.screen() instanceof CinemaHtmlScreen html) {
            returnTarget = html;
        }
        mc.gui.setScreen(new VideoRequestBrowser(returnTarget));
    }

    // -------------------------------------------------------------------------
    // Internal browser lifecycle & fallback
    // -------------------------------------------------------------------------

    private static void ensureTickRegistered() {
        if (TICK_REGISTERED.compareAndSet(false, true)) {
            ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
        }
    }

    @Nullable
    private static CefBrowserUi ensureBrowser(Minecraft mc) {
        if (browser != null && !browser.isClosedSafe()) {
            return browser;
        }
        if (!CefUtil.isInit() || fallbackForced) {
            return null;
        }

        if (!routerAttached) {
            routerAttached = CefUtil.attachUiMessageRouter(BRIDGE);
            if (!routerAttached) {
                CinemaMod.LOGGER.warning("[CinemaMod-UI] Could not attach CefMessageRouter; falling back to native UI");
                return null;
            }
        }

        pageReady = false;
        loadStartedAtMs = System.currentTimeMillis();
        CefUtil.setUiLoadEndListener(() -> {
            Minecraft client = Minecraft.getInstance();
            if (client != null) {
                client.execute(() -> {
                    pageReady = true;
                    loadStartedAtMs = 0L;
                    uiRetryCount = 0;
                    int fps = computeTargetUiFps();
                    if (browser != null && !browser.isClosedSafe() && screenOpen) {
                        String routeToOpen = pendingOpenRoute != null ? pendingOpenRoute : currentRoute;
                        pendingOpenRoute = null;
                        browser.setVisibleAndRate(true, fps);
                        BRIDGE.sendOpen(browser, routeToOpen);
                    } else if (browser != null && !browser.isClosedSafe() && !screenOpen) {
                        browser.setVisibleAndRate(false, 1);
                    }
                });
            }
        });
        CefUtil.setUiLoadErrorListener((errorCode, errorText) -> {
            Minecraft client = Minecraft.getInstance();
            if (client != null) {
                client.execute(() -> handleUiLoadFailure("load error " + errorCode + ": " + errorText));
            }
        });
        CefUtil.setUiRendererTerminatedListener(() -> {
            Minecraft client = Minecraft.getInstance();
            if (client != null) {
                client.execute(() -> handleUiLoadFailure("renderer process terminated"));
            }
        });

        int[] vp = computeBrowserViewport(mc.getWindow().getWidth(), mc.getWindow().getHeight());
        int targetFps = computeTargetUiFps();
        String baseUrl = CefUtil.getUiBaseUrl();
        try {
            browser = CefUtil.createUiBrowser(baseUrl, vp[0], vp[1], targetFps);
            if (browser != null) {
                browser.setVisibleAndRate(true, targetFps);
                CinemaMod.LOGGER.info("[CinemaMod-UI] Warm HTML5 UI browser created (" + vp[0] + "x" + vp[1]
                        + ", target=" + targetFps + "fps, window=" + mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight() + ") -> " + baseUrl);
            } else {
                loadStartedAtMs = 0L;
            }
        } catch (Throwable t) {
            CinemaMod.LOGGER.warning("[CinemaMod-UI] Failed to create CefBrowserUi: " + t.getMessage());
            loadStartedAtMs = 0L;
            browser = null;
        }
        return browser;
    }

    private static void handleUiLoadFailure(String reason) {
        Minecraft mc = Minecraft.getInstance();
        CinemaMod.LOGGER.warning("[CinemaMod-UI] " + reason);
        pageReady = false;
        loadStartedAtMs = 0L;

        if (browser != null) {
            try {
                browser.shutdown();
            } catch (Throwable ignored) {
            }
            browser = null;
        }

        if (mc == null) {
            fallbackForced = true;
            return;
        }

        if (uiRetryCount < MAX_UI_RETRIES && CefUtil.isInit() && !fallbackForced) {
            uiRetryCount++;
            CinemaMod.LOGGER.info("[CinemaMod-UI] Retrying HTML5 UI browser creation (attempt " + uiRetryCount + "/" + MAX_UI_RETRIES + ")");
            CefBrowserUi retried = ensureBrowser(mc);
            if (retried != null) {
                if (screenOpen) {
                    int[] vp = computeBrowserViewport(mc.getWindow().getWidth(), mc.getWindow().getHeight());
                    requestResize(vp[0], vp[1]);
                    retried.setVisibleAndRate(true, computeTargetUiFps());
                    pendingOpenRoute = currentRoute;
                }
                return;
            }
        }

        fallbackForced = true;
        CefUtil.setUiLoadEndListener(null);
        CefUtil.setUiLoadErrorListener(null);
        CefUtil.setUiRendererTerminatedListener(null);
        CinemaMod.LOGGER.warning("[CinemaMod-UI] Switching to native fallback UI after failure: " + reason);
        if (mc.gui.screen() instanceof CinemaHtmlScreen html) {
            openNativeFallback(mc, currentRoute, html.getParent());
        }
    }

    private static void showAndOpen(Minecraft mc, String route) {
        CefBrowserUi ui = ensureBrowser(mc);
        if (ui == null) {
            openNativeFallback(mc, route, activeScreen != null ? activeScreen.getParent() : null);
            return;
        }
        int physW = Math.max(16, mc.getWindow().getWidth());
        int physH = Math.max(16, mc.getWindow().getHeight());
        requestResize(physW, physH);
        ui.setVisibleAndRate(true, computeTargetUiFps());

        if (pageReady) {
            pendingOpenRoute = null;
            BRIDGE.sendOpen(ui, route);
        } else {
            pendingOpenRoute = route;
        }
    }

    private static void openNativeFallback(Minecraft mc, String route, @Nullable Screen parent) {
        mc.gui.setScreen(createNativeFallback(route, parent));
    }

    private static Screen createNativeFallback(String route, @Nullable Screen parent) {
        return switch (route) {
            case "settings" -> new VideoSettingsScreen(parent);
            case "history" -> new VideoHistoryScreen(parent);
            case "theme" -> new UiThemeSettingsScreen(parent);
            default -> new VideoQueueScreen();
        };
    }

}
