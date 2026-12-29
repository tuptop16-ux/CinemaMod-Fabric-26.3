package com.cinemamod.fabric.cef;

import com.cinemamod.fabric.CinemaMod;
import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.screen.Screen;
import net.minecraft.client.Minecraft;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.handler.CefLoadHandler;
import org.cef.network.CefRequest;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

public class CefBrowserCinemaLoadHandler implements CefLoadHandler {

    private static final int MAX_SCREEN_LOOKUP_RETRIES = 30;
    private static final long SCREEN_LOOKUP_RETRY_DELAY_MS = 100L;
    private static final Executor RETRY_EXECUTOR =
            CompletableFuture.delayedExecutor(SCREEN_LOOKUP_RETRY_DELAY_MS, TimeUnit.MILLISECONDS);

    @Override
    public void onLoadingStateChange(CefBrowser browser, boolean isLoading, boolean canGoBack, boolean canGoForward) {
        if (browser == null) {
            return;
        }
        runOnClientOrInline(() -> {
            Screen screen = resolveScreen(browser);
            if (screen != null) {
                screen.onLoadingStateChange(isLoading);
            }
        });
    }

    @Override
    public void onLoadStart(CefBrowser browser, CefFrame frame, CefRequest.TransitionType transitionType) {
        if (browser == null || frame == null || !frame.isMain()) {
            return;
        }
        String url = frame.getURL();
        if (url == null || url.isEmpty()) {
            url = browser.getURL();
        }
        if (url != null && url.equalsIgnoreCase("about:blank")) {
            return;
        }
        final String finalUrl = url != null ? url : "";
        runOnClientOrInline(() -> {
            Screen screen = resolveScreen(browser);
            if (screen != null) {
                screen.onMainFrameLoadStart(finalUrl);
            }
        });
    }

    @Override
    public void onLoadEnd(CefBrowser browser, CefFrame frame, int httpStatusCode) {
        if (browser == null || frame == null || !frame.isMain()) {
            return;
        }
        String url = browser.getURL();
        if (url != null && url.equalsIgnoreCase("about:blank")) {
            return;
        }
        final String finalUrl = url != null ? url : "";
        runOnClientOrInline(() -> deliverLoadEnd(browser, finalUrl, httpStatusCode, 0));
    }

    private static void deliverLoadEnd(CefBrowser browser, String url, int httpStatusCode, int attempt) {
        if (browser == null || browser.isClosed()) {
            return;
        }
        Screen screen = resolveScreen(browser);
        if (screen == null) {
            if (attempt < MAX_SCREEN_LOOKUP_RETRIES) {
                RETRY_EXECUTOR.execute(() ->
                        runOnClientOrInline(() -> deliverLoadEnd(browser, url, httpStatusCode, attempt + 1)));
            }
            return;
        }

        if (httpStatusCode >= 400 || httpStatusCode == 0) {
            String code = "HTTP_" + httpStatusCode;
            String text = "HTTP " + httpStatusCode;
            CinemaMod.LOGGER.warning("[CinemaMod] Main frame HTTP error (" + code + "): " + url);
            screen.onLoadFailure(code, text, url);
            return;
        }

        CinemaMod.LOGGER.info("[CinemaMod] Main frame loaded (" + httpStatusCode + "): " + url);
        screen.onMainFrameLoaded(url);
    }

    @Override
    public void onLoadError(CefBrowser browser, CefFrame frame, ErrorCode errorCode, String errorText, String failedUrl) {
        if (errorCode == ErrorCode.ERR_ABORTED) {
            return;
        }
        CinemaMod.LOGGER.warning("Load error (" + errorCode + "): " + errorText + " [" + failedUrl + "]");
        if (browser == null) {
            return;
        }
        boolean isMain = (frame == null || frame.isMain());
        if (!isMain && !isFatalEmbedSubframeError(frame, errorCode, failedUrl)) {
            return;
        }
        String codeStr = errorCode != null ? errorCode.name() : "ERR_UNKNOWN";
        String safeText = errorText != null ? errorText : "";
        String safeUrl = failedUrl != null ? failedUrl : "";
        runOnClientOrInline(() -> {
            Screen screen = resolveScreen(browser);
            if (screen != null) {
                screen.onLoadFailure(codeStr, safeText, safeUrl);
            }
        });
    }

    private static boolean isFatalEmbedSubframeError(CefFrame frame, ErrorCode errorCode, String failedUrl) {
        if (errorCode == null
                || errorCode == ErrorCode.ERR_ABORTED
                || errorCode == ErrorCode.ERR_CACHE_MISS
                || errorCode == ErrorCode.ERR_BLOCKED_BY_CLIENT) {
            return false;
        }
        if ((errorCode == ErrorCode.ERR_BLOCKED_BY_RESPONSE || errorCode == ErrorCode.ERR_BLOCKED_BY_ADMINISTRATOR)
                && frame.getParent() != null && frame.getParent().isMain()) {
            return true;
        }
        if (failedUrl == null || failedUrl.isEmpty()) {
            return false;
        }
        String lower = failedUrl.toLowerCase(Locale.ROOT);
        return lower.contains("youtube.com/embed")
                || lower.contains("youtube-nocookie.com/embed")
                || lower.contains("player.twitch.tv")
                || lower.contains("player.vimeo.com")
                || lower.contains("player.kick.com")
                || lower.contains("chzzk.naver.com")
                || lower.contains("play.sooplive")
                || lower.contains("/embed");
    }

    @Nullable
    static Screen resolveScreen(@Nullable CefBrowser browser) {
        if (browser == null) {
            return null;
        }
        Screen owner = CefBrowserCinema.getOwnerScreen(browser);
        if (owner != null) {
            return owner;
        }
        CinemaModClient modClient = CinemaModClient.getInstance();
        if (modClient != null && modClient.getScreenManager() != null) {
            return modClient.getScreenManager().getScreen(browser.getIdentifier());
        }
        return null;
    }

    static void runOnClientOrInline(Runnable task) {
        if (task == null) {
            return;
        }
        Minecraft mc = null;
        try {
            mc = Minecraft.getInstance();
        } catch (Throwable ignored) {
        }
        if (mc != null) {
            mc.execute(task);
        } else {
            task.run();
        }
    }

}
