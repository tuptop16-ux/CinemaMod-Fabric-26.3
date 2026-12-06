package com.cinemamod.fabric.cef;

import com.cinemamod.fabric.CinemaMod;
import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.screen.Screen;
import org.cef.CefApp;
import org.cef.CefClient;
import org.cef.CefSettings;
import org.cef.browser.CefBrowser;
import org.cef.handler.CefDisplayHandlerAdapter;

import java.io.File;
import java.util.concurrent.atomic.AtomicBoolean;

public final class CefUtil {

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

            String[] cefSwitches = new String[]{
                    "--disable-gpu",
                    "--disable-gpu-compositing",
                    "--autoplay-policy=no-user-gesture-required",
                    "--disable-web-security",
                    "--disable-features=MediaSessionService",
                    "--user-data-dir=" + instanceDir.getAbsolutePath()
            };

            if (!CefApp.startup(cefSwitches)) {
                CinemaMod.LOGGER.warning("CefApp.startup returned false.");
                return false;
            }

            CefSettings cefSettings = new CefSettings();
            cefSettings.windowless_rendering_enabled = true;
            cefSettings.no_sandbox = true;
            cefSettings.cache_path = instanceDir.getAbsolutePath();
            cefSettings.resources_dir_path = jcefDir.getAbsolutePath();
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
