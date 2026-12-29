package com.cinemamod.fabric.cef;

import org.cef.CefBrowserSettings;
import org.cef.CefClient;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefBrowserOsrWithHandler;
import org.cef.browser.CefFrame;
import org.cef.browser.CefRequestContext;
import org.cef.callback.CefDragData;
import org.cef.handler.CefRenderHandler;
import org.cef.handler.CefScreenInfo;
import org.cef.input.CefCompositionUnderline;
import org.cef.misc.CefRange;

import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Off-screen transparent Chromium browser dedicated to CinemaMod's HTML5 motion-graphics UI.
 *
 * Subclasses {@link CefBrowserOsrWithHandler} directly because JCEF 150's
 * CefBrowserFactory.create() drops isTransparent for CefRenderingWithHandler and
 * CefBrowserOsrWithHandler.createImmediately() hardcodes transparent=false.
 */
public class CefBrowserUi extends CefBrowserOsrWithHandler {

    public static final int DEFAULT_TARGET_FPS = 144;
    private static final CefRange INVALID_RANGE = new CefRange(-1, -1);
    private static final Color IME_UNDERLINE_COLOR = new Color(0x7F, 0x86, 0x94);
    private static final Color IME_UNDERLINE_BG = new Color(0, 0, 0, 0);

    public final CefUiRenderer renderer = new CefUiRenderer();
    private final Rectangle browserRect = new Rectangle(0, 0, 1280, 720);
    private final Component dummyComponent;
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private volatile int cursorType;

    private CefBrowserUi(
            CefClient client,
            String url,
            int width,
            int height,
            Component dummyComponent,
            CefBrowserSettings settings,
            CefRenderHandler renderHandler
    ) {
        super(client, url, null, renderHandler, dummyComponent, settings);
        this.dummyComponent = dummyComponent;
        this.browserRect.setBounds(0, 0, Math.max(16, width), Math.max(16, height));
    }

    public static CefBrowserUi create(CefClient client, String url, int width, int height) {
        return create(client, url, width, height, DEFAULT_TARGET_FPS);
    }

    public static CefBrowserUi create(CefClient client, String url, int width, int height, int targetFps) {
        int fps = Math.max(1, targetFps);
        Component dummy = new Component() {};
        CefBrowserSettings settings = createSettings(fps);
        RenderBridge bridge = new RenderBridge();
        CefBrowserUi browser = new CefBrowserUi(client, url, width, height, dummy, settings, bridge);
        bridge.owner = browser;
        browser.setCloseAllowed();
        browser.createImmediately();
        try {
            browser.setWindowlessFrameRate(fps);
        } catch (Throwable ignored) {
        }
        browser.resize(width, height);
        return browser;
    }

    private static CefBrowserSettings createSettings(int fps) {
        CefBrowserSettings settings = new CefBrowserSettings();
        settings.sharedTexturesEnabled = false;
        settings.windowless_frame_rate = Math.max(1, fps);
        return settings;
    }

    @Override
    public void createImmediately() {
        if (closed.get()) {
            return;
        }
        // Explicitly pass isOffscreenRendered=true AND isTransparent=true to native CEF!
        createBrowser(getClient(), 0L, getUrl(), true, true, null);
    }

    public boolean isClosedSafe() {
        return closed.get() || isClosed();
    }

    public int getCursorType() {
        return cursorType;
    }

    public int getViewportWidth() {
        return Math.max(16, browserRect.width);
    }

    public int getViewportHeight() {
        return Math.max(16, browserRect.height);
    }

    public void resize(int width, int height) {
        if (closed.get()) {
            return;
        }
        int w = Math.max(16, width);
        int h = Math.max(16, height);
        if (browserRect.width == w && browserRect.height == h) {
            return;
        }
        browserRect.setBounds(0, 0, w, h);
        wasResized(w, h);
    }

    public void setVisibleAndRate(boolean visible, int fps) {
        if (closed.get()) {
            return;
        }
        try {
            setWindowVisibility(visible);
        } catch (Throwable ignored) {
        }
        try {
            setWindowlessFrameRate(Math.max(1, fps));
        } catch (Throwable ignored) {
        }
        try {
            setFocus(visible);
        } catch (Throwable ignored) {
        }
    }

    public void executeJs(String script) {
        if (closed.get() || script == null || script.isEmpty()) {
            return;
        }
        try {
            CefFrame frame = getMainFrame();
            if (frame != null) {
                frame.executeJavaScript(script, "cinemamod://ui/bridge", 0);
            }
        } catch (Throwable ignored) {
        }
    }

    public void sendMouseMove(int x, int y) {
        if (closed.get()) {
            return;
        }
        sendMouseEvent(new MouseEvent(
                dummyComponent,
                MouseEvent.MOUSE_MOVED,
                System.currentTimeMillis(),
                0,
                x, y,
                0,
                false
        ));
    }

    public void sendMouseDrag(int x, int y, int sdlButton, int awtMods) {
        if (closed.get()) {
            return;
        }
        int awtBtn = toAwtButton(sdlButton);
        int dragMask = awtMods | MouseEvent.getMaskForButton(awtBtn);
        sendMouseEvent(new MouseEvent(
                dummyComponent,
                MouseEvent.MOUSE_DRAGGED,
                System.currentTimeMillis(),
                dragMask,
                x, y,
                1,
                false,
                awtBtn
        ));
    }

    public void sendMousePress(int x, int y, int sdlButton, int awtMods, boolean doubleClick) {
        if (closed.get()) {
            return;
        }
        int awtBtn = toAwtButton(sdlButton);
        int pressMask = awtMods | MouseEvent.getMaskForButton(awtBtn);
        sendMouseEvent(new MouseEvent(
                dummyComponent,
                MouseEvent.MOUSE_PRESSED,
                System.currentTimeMillis(),
                pressMask,
                x, y,
                doubleClick ? 2 : 1,
                false,
                awtBtn
        ));
    }

    public void sendMouseRelease(int x, int y, int sdlButton, int awtMods) {
        if (closed.get()) {
            return;
        }
        int awtBtn = toAwtButton(sdlButton);
        long now = System.currentTimeMillis();
        sendMouseEvent(new MouseEvent(
                dummyComponent,
                MouseEvent.MOUSE_RELEASED,
                now,
                awtMods,
                x, y,
                1,
                false,
                awtBtn
        ));
    }

    public void sendMouseWheel(int x, int y, int awtMods, int amount, int rotation) {
        if (closed.get()) {
            return;
        }
        sendMouseWheelEvent(new MouseWheelEvent(
                dummyComponent,
                MouseEvent.MOUSE_WHEEL,
                System.currentTimeMillis(),
                awtMods,
                x, y,
                0,
                false,
                MouseWheelEvent.WHEEL_UNIT_SCROLL,
                amount,
                rotation
        ));
    }

    public void sendKeyPress(int vkCode, int awtMods, long scanCode) {
        if (closed.get()) {
            return;
        }
        sendKeyEvent(new CefBrowserCinemaKeyEvent(
                dummyComponent,
                KeyEvent.KEY_PRESSED,
                System.currentTimeMillis(),
                awtMods,
                vkCode,
                KeyEvent.CHAR_UNDEFINED,
                scanCode
        ));
    }

    public void sendKeyRelease(int vkCode, int awtMods, long scanCode) {
        if (closed.get()) {
            return;
        }
        sendKeyEvent(new CefBrowserCinemaKeyEvent(
                dummyComponent,
                KeyEvent.KEY_RELEASED,
                System.currentTimeMillis(),
                awtMods,
                vkCode,
                KeyEvent.CHAR_UNDEFINED,
                scanCode
        ));
    }

    public void sendKeyTyped(char ch, int awtMods) {
        if (closed.get()) {
            return;
        }
        sendKeyEvent(new KeyEvent(
                dummyComponent,
                KeyEvent.KEY_TYPED,
                System.currentTimeMillis(),
                awtMods,
                KeyEvent.VK_UNDEFINED,
                ch
        ));
    }

    public void imeSetComposition(String text, int caretPos) {
        if (closed.get()) {
            return;
        }
        String safe = text != null ? text : "";
        if (safe.isEmpty()) {
            imeCancelComposing();
            return;
        }
        int clamped = Math.max(0, Math.min(safe.length(), caretPos));
        try {
            CefCompositionUnderline underline = new CefCompositionUnderline(
                    new CefRange(0, safe.length()),
                    IME_UNDERLINE_COLOR,
                    IME_UNDERLINE_BG,
                    0,
                    CefCompositionUnderline.Style.SOLID
            );
            ImeSetComposition(safe, Collections.singletonList(underline), INVALID_RANGE, new CefRange(clamped, clamped));
        } catch (Throwable ignored) {
        }
    }

    public void imeCommitText(String text) {
        if (closed.get() || text == null || text.isEmpty()) {
            return;
        }
        try {
            ImeCommitText(text, INVALID_RANGE, 0);
        } catch (Throwable ignored) {
        }
    }

    public void imeFinishComposingText(boolean keepSelection) {
        if (closed.get()) {
            return;
        }
        try {
            ImeFinishComposingText(keepSelection);
        } catch (Throwable ignored) {
        }
    }

    public void imeCancelComposing() {
        if (closed.get()) {
            return;
        }
        try {
            ImeCancelComposing();
        } catch (Throwable ignored) {
        }
    }

    public void shutdown() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        renderer.cleanup();
        try {
            stopLoad();
        } catch (Throwable ignored) {
        }
        try {
            setCloseAllowed();
            close(true);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Minecraft 26.3 (SDL3) sends 1=LEFT, 2=MIDDLE, 3=RIGHT — identical to AWT BUTTON1/2/3.
     */
    private static int toAwtButton(int sdlButton) {
        return switch (sdlButton) {
            case 2 -> MouseEvent.BUTTON2;
            case 3 -> MouseEvent.BUTTON3;
            default -> MouseEvent.BUTTON1;
        };
    }

    private static final class RenderBridge implements CefRenderHandler {
        private volatile CefBrowserUi owner;

        @Override
        public Rectangle getViewRect(CefBrowser browser) {
            CefBrowserUi o = owner;
            return o != null ? o.browserRect : new Rectangle(0, 0, 1280, 720);
        }

        @Override
        public boolean getScreenInfo(CefBrowser browser, CefScreenInfo screenInfo) {
            CefBrowserUi o = owner;
            Rectangle rect = o != null ? o.browserRect : new Rectangle(0, 0, 1280, 720);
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
            CefBrowserUi o = owner;
            if (o == null || o.closed.get() || popup) {
                return;
            }
            o.renderer.onPaint(dirtyRects, buffer, width, height);
        }

        @Override
        public boolean onCursorChange(CefBrowser browser, int cursorType) {
            CefBrowserUi o = owner;
            if (o != null) {
                o.cursorType = cursorType;
            }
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

}
