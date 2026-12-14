package com.cinemamod.fabric.cef;

import com.cinemamod.fabric.CinemaMod;
import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.VideoSettings;
import com.cinemamod.fabric.screen.Screen;
import org.cef.CefApp;
import org.cef.CefClient;
import org.cef.CefSettings;
import org.cef.browser.CefBrowser;
import org.cef.handler.CefDisplayHandlerAdapter;
import org.cef.handler.CefLifeSpanHandlerAdapter;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public final class CefUtil {

    private static final int MAX_STARTUP_ATTEMPTS = 3;
    private static final long RETRY_DELAY_MS = 2000L;

    private CefUtil() {}

    private static volatile boolean init;
    private static final AtomicBoolean DISPOSED = new AtomicBoolean(false);
    private static CefApp cefAppInstance;
    private static CefClient cefClientInstance;

    public static synchronized boolean init() {
        if (init) {
            return true;
        }
        try {
            File jcefDir = new File(System.getProperty("jcef.path", "mods/cinemamod-libraries")).getCanonicalFile();
            File instanceDir = new File(jcefDir, "instance-" + ProcessHandle.current().pid());
            if (!instanceDir.exists()) {
                instanceDir.mkdirs();
            }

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
            switchList.add("--disable-features=MediaSessionService");
            switchList.add("--lang=" + lang);
            switchList.add("--accept-lang=" + lang + ",en-US;q=0.9,en;q=0.8");
            switchList.add("--user-data-dir=" + instanceDir.getAbsolutePath());

            String[] cefSwitches = switchList.toArray(new String[0]);
            CinemaMod.LOGGER.info("[CinemaMod] CEF switches (hwAccel=" + hwAccel + ", adguardDns=" + adguardDns + ", lang=" + lang + ")");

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
            cefSettings.background_color = cefSettings.new ColorType(255, 0, 0, 0);

            cefAppInstance = CefApp.getInstance(cefSwitches, cefSettings, jcefDir);
            cefClientInstance = cefAppInstance.createClient();
            cefClientInstance.addLoadHandler(new CefBrowserCinemaLoadHandler());
            cefClientInstance.addLifeSpanHandler(new CefLifeSpanHandlerAdapter() {
                @Override
                public boolean doClose(CefBrowser browser) {
                    // Always allow immediate native destruction so audio never lingers
                    return false;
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
                    CinemaMod.LOGGER.info("[CinemaMod-JS][" + level + "] " + message + " (" + source + ":" + line + ")");
                    return false;
                }
            });

            Runtime.getRuntime().addShutdownHook(new Thread(CefUtil::dispose, "cinemamod-cef-shutdown"));
            init = true;
            return true;
        } catch (Throwable t) {
            CinemaMod.LOGGER.warning("JCEF initialization failed: " + t.getMessage());
            t.printStackTrace();
            return false;
        }
    }

    public static synchronized void dispose() {
        if (!init || !DISPOSED.compareAndSet(false, true)) {
            return;
        }
        try {
            if (cefClientInstance != null) {
                cefClientInstance.dispose();
            }
        } catch (Throwable ignored) {
        }
        try {
            if (cefAppInstance != null) {
                cefAppInstance.dispose();
            }
        } catch (Throwable ignored) {
        }
        // Guarantee no lingering jcef_helper child process keeps Minecraft/JAR locked after exit
        try {
            ProcessHandle.current().descendants().forEach(h -> {
                try {
                    String cmd = h.info().command().orElse("").toLowerCase();
                    if (cmd.contains("jcef_helper") || cmd.contains("jcef helper")) {
                        h.destroy();
                        if (h.isAlive()) {
                            h.destroyForcibly();
                        }
                    }
                } catch (Throwable ignored) {
                }
            });
        } catch (Throwable ignored) {
        }
    }

    public static boolean isInit() {
        return init;
    }

    public static CefApp getCefApp() {
        return cefAppInstance;
    }

    public static CefClient getCefClient() {
        return cefClientInstance;
    }

    public static CefBrowserCinema createBrowser(String startUrl, int widthPx, int heightPx) {
        if (!init || cefClientInstance == null) return null;
        int w = Math.max(16, widthPx);
        int h = Math.max(16, heightPx);
        CefBrowserCinema browser = new CefBrowserCinema(cefClientInstance, startUrl, false, null, w, h);
        browser.renderer.setAmbientSupport(false);
        browser.setCloseAllowed();
        browser.createImmediately();
        browser.resize(w, h);
        return browser;
    }

    public static CefBrowserCinema createBrowser(String startUrl, Screen screen) {
        if (!init || cefClientInstance == null) return null;
        float widthBlocks = Math.max(1f, screen.getWidth());
        float heightBlocks = Math.max(1f, screen.getHeight());
        float scale = widthBlocks / heightBlocks;
        int height = Math.max(16, CinemaModClient.getInstance().getVideoSettings().getBrowserResolution());
        int width = Math.max(16, (int) Math.floor(height * scale));
        CefBrowserCinema browser = new CefBrowserCinema(cefClientInstance, startUrl, false, null, width, height);
        browser.setCloseAllowed();
        browser.createImmediately();
        browser.resize(width, height);
        return browser;
    }

}
