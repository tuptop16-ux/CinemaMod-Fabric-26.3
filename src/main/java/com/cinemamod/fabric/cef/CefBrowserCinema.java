package com.cinemamod.fabric.cef;

import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.screen.Screen;
import org.cef.CefBrowserSettings;
import org.cef.CefClient;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefBrowserOsrWithHandler;
import org.cef.browser.CefFrame;
import org.cef.browser.CefRendering;
import org.cef.browser.CefRequestContext;
import org.cef.callback.CefDragData;
import org.cef.handler.CefRenderHandler;
import org.cef.handler.CefScreenInfo;
import org.cef.misc.CefRange;
import org.jetbrains.annotations.Nullable;

import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.Vector;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

public class CefBrowserCinema implements CefRenderHandler {

    private static final ConcurrentHashMap<CefBrowser, Screen> OWNER_MAP = new ConcurrentHashMap<>();

    private static final String KILL_AUDIO_JS =
            "(function(){try{"
                    + "if(typeof th_volume==='function'){th_volume(0);}"
                    + "if(typeof player!=='undefined'&&player){"
                    + "if(typeof player.mute==='function')player.mute();"
                    + "if(typeof player.stopVideo==='function')player.stopVideo();"
                    + "if(typeof player.pauseVideo==='function')player.pauseVideo();"
                    + "}"
                    + "document.querySelectorAll('video,audio').forEach(function(m){"
                    + "try{m.muted=true;m.volume=0;m.pause();m.removeAttribute('src');m.load();}catch(e){}"
                    + "});"
                    + "var AC=window.AudioContext||window.webkitAudioContext;"
                    + "if(AC){try{var ks=Object.keys(window);for(var i=0;i<ks.length;i++){"
                    + "try{var v=window[ks[i]];if(v&&v instanceof AC&&typeof v.suspend==='function'){v.suspend();}}catch(e){}"
                    + "}}catch(e){}}"
                    + "}catch(e){}})();";

    private final CefBrowser browser;
    public final CefBrowserCinemaRenderer renderer;
    private final Component dummyComponent = new Component() {};
    private volatile Rectangle browserRect;
    private volatile String pendingUrl;
    private final AtomicBoolean closed = new AtomicBoolean(false);

    public CefBrowserCinema(CefClient client, String url, boolean transparent, CefRequestContext context) {
        this(client, url, transparent, context, 800, 600, null);
    }

    public CefBrowserCinema(CefClient client, String url, boolean transparent, CefRequestContext context, int width, int height) {
        this(client, url, transparent, context, width, height, null);
    }

    public CefBrowserCinema(
            CefClient client,
            String url,
            boolean transparent,
            CefRequestContext context,
            int width,
            int height,
            @Nullable Screen ownerScreen
    ) {
        this.renderer = new CefBrowserCinemaRenderer(transparent);
        this.browserRect = new Rectangle(0, 0, Math.max(1, width), Math.max(1, height));
        CefBrowserSettings settings = new CefBrowserSettings();
        settings.sharedTexturesEnabled = false;
        CinemaModClient modClient = CinemaModClient.getInstance();
        if (modClient != null && modClient.getVideoSettings() != null) {
            settings.windowless_frame_rate = modClient.getVideoSettings().getBrowserRefreshRate();
        }
        this.browser = client.createBrowser(
                url,
                new CefRendering.CefRenderingWithHandler(this, dummyComponent),
                transparent,
                context,
                settings
        );
        if (ownerScreen != null && this.browser != null) {
            OWNER_MAP.put(this.browser, ownerScreen);
        }
    }

    @Nullable
    public static Screen getOwnerScreen(@Nullable CefBrowser browser) {
        return browser != null ? OWNER_MAP.get(browser) : null;
    }

    public static void unregisterOwner(@Nullable CefBrowser browser) {
        if (browser != null) {
            OWNER_MAP.remove(browser);
        }
    }

    public void createImmediately() {
        browser.createImmediately();
    }

    public void setCloseAllowed() {
        browser.setCloseAllowed();
    }

    public void setWindowVisibility(boolean visible) {
        if (closed.get()) return;
        try {
            if (browser instanceof CefBrowserOsrWithHandler osr) {
                osr.setWindowVisibility(visible);
            } else {
                browser.setWindowVisibility(visible);
            }
        } catch (Throwable ignored) {
        }
    }

    public void setFocus(boolean focused) {
        if (closed.get()) return;
        try {
            browser.setFocus(focused);
        } catch (Throwable ignored) {
        }
    }

    public void setWindowlessFrameRate(int fps) {
        if (closed.get() || browser == null) return;
        int clamped = Math.max(1, fps);
        try {
            if (browser instanceof CefBrowserOsrWithHandler osr) {
                osr.setWindowlessFrameRate(clamped);
            } else {
                browser.setWindowlessFrameRate(clamped);
            }
        } catch (Throwable ignored) {
        }
    }

    public void imeSetComposition(String text, int caretPos) {
        if (closed.get()) return;
        String safe = text != null ? text : "";
        if (safe.isEmpty()) {
            imeCancelComposing();
            return;
        }
        int clamped = Math.max(0, Math.min(safe.length(), caretPos));
        try {
            CefRange invalid = new CefRange(-1, -1);
            browser.ImeSetComposition(safe, Collections.emptyList(), invalid, new CefRange(clamped, clamped));
        } catch (Throwable ignored) {
        }
    }

    public void imeCommitText(String text) {
        if (closed.get() || text == null || text.isEmpty()) return;
        try {
            browser.ImeCommitText(text, new CefRange(-1, -1), 0);
        } catch (Throwable ignored) {
        }
    }

    public void imeFinishComposingText(boolean keepSelection) {
        if (closed.get()) return;
        try {
            browser.ImeFinishComposingText(keepSelection);
        } catch (Throwable ignored) {
        }
    }

    public void imeCancelComposing() {
        if (closed.get()) return;
        try {
            browser.ImeCancelComposing();
        } catch (Throwable ignored) {
        }
    }

    public int getIdentifier() {
        return browser.getIdentifier();
    }

    public CefBrowser getCefBrowser() {
        return browser;
    }

    public boolean isClosed() {
        return closed.get() || (browser != null && browser.isClosed());
    }

    public int getWidth() {
        return browserRect.width;
    }

    public int getHeight() {
        return browserRect.height;
    }

    public CefFrame getMainFrame() {
        return closed.get() ? null : browser.getMainFrame();
    }

    public String getURL() {
        if (closed.get()) return "";
        String url = browser.getURL();
        return url != null ? url : "";
    }

    public void loadURL(String url) {
        if (closed.get() || url == null || url.isEmpty()) {
            return;
        }
        this.pendingUrl = url;
        flushPendingUrl(0);
    }

    private void flushPendingUrl(int attempt) {
        if (closed.get()) {
            return;
        }
        String target = this.pendingUrl;
        if (target == null || target.isEmpty()) {
            return;
        }
        int id = -1;
        try {
            id = browser.getIdentifier();
        } catch (Throwable ignored) {
        }
        if (CefUtil.isReady() && id > 0) {
            if (target.equals(this.pendingUrl)) {
                this.pendingUrl = null;
            }
            browser.loadURL(target);
            return;
        }
        if (attempt < 30) {
            java.util.concurrent.CompletableFuture.delayedExecutor(100L, java.util.concurrent.TimeUnit.MILLISECONDS)
                    .execute(() -> flushPendingUrl(attempt + 1));
        } else {
            if (target.equals(this.pendingUrl)) {
                this.pendingUrl = null;
            }
            browser.loadURL(target);
        }
    }

    public void executeJsAllFrames(String js) {
        if (closed.get()) return;
        executeJsAllFramesInternal(js);
    }

    private void executeJsAllFramesInternal(String js) {
        if (browser == null || js == null || js.isEmpty()) return;
        try {
            CefFrame mainFrame = browser.getMainFrame();
            String mainId = mainFrame != null ? mainFrame.getIdentifier() : null;
            boolean ranMain = false;
            Vector<String> frameIds = browser.getFrameIdentifiers();
            if (frameIds != null && !frameIds.isEmpty()) {
                for (String frameId : frameIds) {
                    if (frameId == null) continue;
                    try {
                        CefFrame frame = browser.getFrameByIdentifier(frameId);
                        if (frame != null && frame.isValid()) {
                            frame.executeJavaScript(js, "", 0);
                            if (frameId.equals(mainId)) {
                                ranMain = true;
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
            if (!ranMain && mainFrame != null) {
                mainFrame.executeJavaScript(js, "", 0);
            }
        } catch (Throwable ignored) {
        }
    }

    public void setAudioMuted(boolean muted) {
        if (closed.get()) return;
        String m = muted ? "true" : "false";
        String js = "(function(){try{"
                + "document.querySelectorAll('video,audio').forEach(function(el){"
                + "try{if(window.isDual&&el.id==='player'){el.muted=true;}else{el.muted=" + m + ";}}catch(e){}"
                + "});"
                + "}catch(e){}})();";
        executeJsAllFrames(js);
    }

    public void goBack() {
        if (!closed.get() && browser.canGoBack()) {
            browser.goBack();
        }
    }

    public void goForward() {
        if (!closed.get() && browser.canGoForward()) {
            browser.goForward();
        }
    }

    public void sendKeyPress(int keyCode, int modifiers, long scanCode) {
        if (closed.get()) return;
        CefBrowserCinemaKeyEvent keyEvent = new CefBrowserCinemaKeyEvent(
                dummyComponent,
                KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(),
                modifiers,
                keyCode,
                KeyEvent.CHAR_UNDEFINED,
                scanCode
        );
        browser.sendKeyEvent(keyEvent);
    }

    public void sendKeyRelease(int keyCode, int modifiers, long scanCode) {
        if (closed.get()) return;
        CefBrowserCinemaKeyEvent keyEvent = new CefBrowserCinemaKeyEvent(
                dummyComponent,
                KeyEvent.KEY_RELEASED,
                System.currentTimeMillis(),
                modifiers,
                keyCode,
                KeyEvent.CHAR_UNDEFINED,
                scanCode
        );
        browser.sendKeyEvent(keyEvent);
    }

    public void sendKeyTyped(char c, int modifiers) {
        if (closed.get()) return;
        KeyEvent keyEvent = new KeyEvent(
                dummyComponent,
                KeyEvent.KEY_TYPED,
                System.currentTimeMillis(),
                modifiers,
                KeyEvent.VK_UNDEFINED,
                c
        );
        browser.sendKeyEvent(keyEvent);
    }

    public void sendMouseMove(int mouseX, int mouseY) {
        if (closed.get()) return;
        MouseEvent mouseEvent = new MouseEvent(
                dummyComponent,
                MouseEvent.MOUSE_MOVED,
                System.currentTimeMillis(),
                0,
                mouseX,
                mouseY,
                0,
                false
        );
        browser.sendMouseEvent(mouseEvent);
    }

    public void sendMouseDrag(int mouseX, int mouseY, int button) {
        sendMouseDrag(mouseX, mouseY, button, 0);
    }

    public void sendMouseDrag(int mouseX, int mouseY, int button, int awtMods) {
        if (closed.get()) return;
        int awtBtn = toAwtButton(button);
        int mask = awtMods | MouseEvent.getMaskForButton(awtBtn);
        MouseEvent mouseEvent = new MouseEvent(
                dummyComponent,
                MouseEvent.MOUSE_DRAGGED,
                System.currentTimeMillis(),
                mask,
                mouseX,
                mouseY,
                1,
                false,
                awtBtn
        );
        browser.sendMouseEvent(mouseEvent);
    }

    public void sendMousePress(int mouseX, int mouseY, int button) {
        sendMousePress(mouseX, mouseY, button, 0, false);
    }

    public void sendMousePress(int mouseX, int mouseY, int button, int awtMods, boolean doubleClick) {
        if (closed.get()) return;
        // MC 26.3 SDL3 uses 1=LEFT, 2=MIDDLE, 3=RIGHT — directly matching AWT BUTTON1/2/3!
        int awtBtn = toAwtButton(button);
        int pressMask = awtMods | MouseEvent.getMaskForButton(awtBtn);
        MouseEvent mouseEvent = new MouseEvent(
                dummyComponent,
                MouseEvent.MOUSE_PRESSED,
                System.currentTimeMillis(),
                pressMask,
                mouseX,
                mouseY,
                doubleClick ? 2 : 1,
                false,
                awtBtn
        );
        browser.sendMouseEvent(mouseEvent);
    }

    public void sendMouseRelease(int mouseX, int mouseY, int button) {
        sendMouseRelease(mouseX, mouseY, button, 0);
    }

    public void sendMouseRelease(int mouseX, int mouseY, int button, int awtMods) {
        if (closed.get()) return;
        int awtBtn = toAwtButton(button);
        long now = System.currentTimeMillis();
        MouseEvent releaseEvent = new MouseEvent(
                dummyComponent,
                MouseEvent.MOUSE_RELEASED,
                now,
                awtMods,
                mouseX,
                mouseY,
                1,
                false,
                awtBtn
        );
        browser.sendMouseEvent(releaseEvent);
    }

    private static int toAwtButton(int sdlButton) {
        return switch (sdlButton) {
            case 2 -> MouseEvent.BUTTON2;
            case 3 -> MouseEvent.BUTTON3;
            default -> MouseEvent.BUTTON1;
        };
    }

    public void sendMouseWheel(int mouseX, int mouseY, int mods, int amount, int rotation) {
        if (closed.get()) return;
        MouseWheelEvent mouseWheelEvent = new MouseWheelEvent(
                dummyComponent,
                MouseEvent.MOUSE_WHEEL,
                System.currentTimeMillis(),
                mods,
                mouseX,
                mouseY,
                0,
                false,
                MouseWheelEvent.WHEEL_UNIT_SCROLL,
                amount,
                rotation
        );
        browser.sendMouseWheelEvent(mouseWheelEvent);
    }

    public void resize(int width, int height) {
        if (closed.get()) return;
        int w = Math.max(1, width);
        int h = Math.max(1, height);
        this.browserRect = new Rectangle(0, 0, w, h);
        browser.wasResized(w, h);
    }

    /**
     * Multi-stage guaranteed teardown: immediately mutes & pauses media across all frames
     * (including AudioContext suspend), stops loading, and force-closes native browser.
     */
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        unregisterOwner(this.browser);
        renderer.cleanup();
        try {
            executeJsAllFramesInternal(KILL_AUDIO_JS);
        } catch (Throwable ignored) {
        }
        try {
            browser.stopLoad();
        } catch (Throwable ignored) {
        }
        try {
            browser.setCloseAllowed();
            browser.close(true);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public Rectangle getViewRect(CefBrowser browser) {
        return browserRect;
    }

    @Override
    public boolean getScreenInfo(CefBrowser browser, CefScreenInfo screenInfo) {
        Rectangle rect = this.browserRect;
        screenInfo.Set(1.0, 32, 8, false, rect, rect);
        return true;
    }

    @Override
    public Point getScreenPoint(CefBrowser browser, Point viewPoint) {
        return new Point(viewPoint);
    }

    @Override
    public double getDeviceScaleFactor(CefBrowser browser) {
        return 1.0;
    }

    @Override
    public void onPopupShow(CefBrowser browser, boolean show) {
    }

    @Override
    public void onPopupSize(CefBrowser browser, Rectangle size) {
    }

    @Override
    public void onPaint(CefBrowser browser, boolean popup, Rectangle[] dirtyRects, ByteBuffer buffer, int width, int height) {
        if (closed.get() || popup) {
            return;
        }
        renderer.onPaint(dirtyRects, buffer, width, height);
    }

    @Override
    public boolean onCursorChange(CefBrowser browser, int cursorType) {
        return false;
    }

    @Override
    public boolean startDragging(CefBrowser browser, CefDragData dragData, int mask, int x, int y) {
        return false;
    }

    @Override
    public void updateDragCursor(CefBrowser browser, int operation) {
    }

}
