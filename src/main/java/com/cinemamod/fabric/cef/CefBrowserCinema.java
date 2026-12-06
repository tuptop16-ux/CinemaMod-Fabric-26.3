package com.cinemamod.fabric.cef;

import com.cinemamod.fabric.CinemaModClient;
import org.cef.CefBrowserSettings;
import org.cef.CefClient;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.browser.CefRendering;
import org.cef.browser.CefRequestContext;
import org.cef.callback.CefDragData;
import org.cef.handler.CefRenderHandler;
import org.cef.handler.CefScreenInfo;

import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.nio.ByteBuffer;

public class CefBrowserCinema implements CefRenderHandler {

    private final CefBrowser browser;
    public final CefBrowserCinemaRenderer renderer;
    private final Component dummyComponent = new Component() {};
    private final Rectangle browserRect = new Rectangle(0, 0, 800, 600);

    public CefBrowserCinema(CefClient client, String url, boolean transparent, CefRequestContext context) {
        this(client, url, transparent, context, 800, 600);
    }

    public CefBrowserCinema(CefClient client, String url, boolean transparent, CefRequestContext context, int width, int height) {
        this.renderer = new CefBrowserCinemaRenderer(transparent);
        this.browserRect.setBounds(0, 0, Math.max(1, width), Math.max(1, height));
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
    }

    public void createImmediately() {
        browser.createImmediately();
    }

    public void setCloseAllowed() {
        browser.setCloseAllowed();
    }

    public int getIdentifier() {
        return browser.getIdentifier();
    }

    public CefFrame getMainFrame() {
        return browser.getMainFrame();
    }

    public String getURL() {
        String url = browser.getURL();
        return url != null ? url : "";
    }

    public void loadURL(String url) {
        browser.loadURL(url);
    }

    public void goBack() {
        if (browser.canGoBack()) {
            browser.goBack();
        }
    }

    public void goForward() {
        if (browser.canGoForward()) {
            browser.goForward();
        }
    }

    public void sendKeyPress(int keyCode, int modifiers, long scanCode) {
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

    public void sendMousePress(int mouseX, int mouseY, int button) {
        MouseEvent mouseEvent = new MouseEvent(
                dummyComponent,
                MouseEvent.MOUSE_PRESSED,
                System.currentTimeMillis(),
                0,
                mouseX,
                mouseY,
                1,
                false,
                button + 1
        );
        browser.sendMouseEvent(mouseEvent);
    }

    public void sendMouseRelease(int mouseX, int mouseY, int button) {
        MouseEvent releaseEvent = new MouseEvent(
                dummyComponent,
                MouseEvent.MOUSE_RELEASED,
                System.currentTimeMillis(),
                0,
                mouseX,
                mouseY,
                1,
                false,
                button + 1
        );
        browser.sendMouseEvent(releaseEvent);

        MouseEvent clickEvent = new MouseEvent(
                dummyComponent,
                MouseEvent.MOUSE_CLICKED,
                System.currentTimeMillis(),
                0,
                mouseX,
                mouseY,
                1,
                false,
                button + 1
        );
        browser.sendMouseEvent(clickEvent);
    }

    public void sendMouseWheel(int mouseX, int mouseY, int mods, int amount, int rotation) {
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
        int w = Math.max(1, width);
        int h = Math.max(1, height);
        browserRect.setBounds(0, 0, w, h);
        browser.wasResized(w, h);
    }

    public void close() {
        renderer.cleanup();
        browser.close(true);
    }

    @Override
    public Rectangle getViewRect(CefBrowser browser) {
        return browserRect;
    }

    @Override
    public boolean getScreenInfo(CefBrowser browser, CefScreenInfo screenInfo) {
        screenInfo.Set(1.0, 32, 8, false, browserRect, browserRect);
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
        renderer.onPaint(buffer, width, height);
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
