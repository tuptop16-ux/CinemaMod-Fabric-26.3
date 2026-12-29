package com.cinemamod.fabric.gui;

import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.cef.CefBrowserUi;
import com.cinemamod.fabric.util.NetworkUtil;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.cef.browser.CefFrame;
import org.jetbrains.annotations.Nullable;

import java.awt.event.InputEvent;

/**
 * Host Minecraft Screen for CinemaMod's transparent HTML5 SPA overlay.
 *
 * - Renders Minecraft's native menu blur background behind Chromium's premultiplied-alpha output.
 * - Maps mouse coordinates to physical window pixels (independent of guiScale).
 * - Handles SDL3 mouse buttons (1/2/3), 한글 IME preedit/commit, Ctrl+A/C/V/X/Z, and safe R-key toggle.
 */
public class CinemaHtmlScreen extends Screen {

    @Nullable
    private final Screen parent;
    private final String initialRoute;

    private boolean awaitingInitialRelease;
    private boolean inputFocusRegistered;
    private boolean closedHandled;
    private int draggingButton = -1;
    private final WheelAccumulator wheelY = new WheelAccumulator();
    private final WheelAccumulator wheelX = new WheelAccumulator();

    public static final double WHEEL_BASE_DELTA = 120.0;
    private static final int WHEEL_MIN_UNITS = 12;
    private static final int WHEEL_MAX_UNITS = 1200;
    private static final long WHEEL_BOOST_IDLE_MS = 140L;
    private static final double WHEEL_MAX_BOOST = 2.5;

    /**
     * Converts Minecraft/SDL scroll deltas to calibrated JCEF 150 wheel units.
     * Empirically measured on Windows JCEF 150: amount=120, rotation=±1 scrolls ~100 CSS px
     * (matching desktop Chrome). Consecutive rapid ticks in the same direction build momentum.
     */
    public static final class WheelAccumulator {
        private long lastEventMs;
        private int lastSign;
        private double boost = 1.0;

        public int computeUnits(double scrollDelta, long nowMs) {
            if (scrollDelta == 0.0 || !Double.isFinite(scrollDelta)) {
                return 0;
            }
            // AWT MouseWheelEvent: positive rotation scrolls DOWN, negative scrolls UP.
            // Minecraft/SDL scrollY > 0 means scroll UP, scrollY < 0 means scroll DOWN.
            int sign = scrollDelta > 0.0 ? -1 : 1;
            long dt = nowMs - lastEventMs;
            if (lastSign != sign || dt > WHEEL_BOOST_IDLE_MS || dt < 0L) {
                boost = 1.0;
            } else {
                double step = dt < 40L ? 0.35 : (dt < 85L ? 0.20 : 0.10);
                boost = Math.min(WHEEL_MAX_BOOST, boost + step);
            }
            lastSign = sign;
            lastEventMs = nowMs;

            double rawUnits = Math.abs(scrollDelta) * WHEEL_BASE_DELTA * boost;
            int magnitude = (int) Math.max(WHEEL_MIN_UNITS, Math.min(WHEEL_MAX_UNITS, Math.round(rawUnits)));
            return sign * magnitude;
        }

        public void reset() {
            lastEventMs = 0L;
            lastSign = 0;
            boost = 1.0;
        }
    }

    public CinemaHtmlScreen(@Nullable Screen parent, String initialRoute) {
        super(Component.translatable("gui.cinemamod.queue.title"));
        this.parent = parent;
        this.initialRoute = CinemaUiBridge.normalizeRoute(initialRoute);
    }

    @Nullable
    Screen getParent() {
        return parent;
    }

    @Override
    protected void init() {
        super.init();
        closedHandled = false;
        refreshInitialKeyGuard();
        VideoQueueScreen.drainQueueKeyClicks();

        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            Window win = mc.getWindow();
            CinemaUiManager.requestResize(win.getWidth(), win.getHeight());
        }
        CinemaUiManager.onScreenShown(this, initialRoute);
    }

    void refreshInitialKeyGuard() {
        awaitingInitialRelease = VideoQueueScreen.isQueueKeyPhysicallyDown();
    }

    void onInputFocusChanged(boolean focused) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.gui.screen() == this) {
            inputFocusRegistered = focused;
            mc.onTextInputFocusChange(this, focused);
            if (!focused) {
                CefBrowserUi browser = CinemaUiManager.getBrowser();
                if (browser != null && !browser.isClosedSafe()) {
                    // Finish (commit) the active Korean syllable on focus loss instead of dropping it.
                    browser.imeFinishComposingText(false);
                }
            }
        }
    }

    @Override
    public boolean capturesInput() {
        return CinemaUiManager.isInputFocused();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        if (awaitingInitialRelease && !VideoQueueScreen.isQueueKeyPhysicallyDown()) {
            awaitingInitialRelease = false;
        }
        VideoQueueScreen.drainQueueKeyClicks();
        CinemaUiManager.tick();
    }

    @Override
    public void resize(int width, int height) {
        super.resize(width, height);
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            Window win = mc.getWindow();
            CinemaUiManager.requestResize(win.getWidth(), win.getHeight());
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        CefBrowserUi browser = CinemaUiManager.getBrowser();
        if (browser != null && !browser.isClosedSafe()) {
            Identifier texId = browser.renderer.getTextureIdentifier();
            if (texId != null) {
                int texW = Math.max(1, browser.renderer.getUploadedWidth());
                int texH = Math.max(1, browser.renderer.getUploadedHeight());
                graphics.blit(
                        RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA,
                        texId,
                        0, 0,
                        0.0f, 0.0f,
                        this.width, this.height,
                        texW, texH,
                        texW, texH
                );
                return;
            }
        }

        // Brief warm-up indicator before Chromium paints its very first frame
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            String loadingText = Component.translatable("gui.cinemamod.ui.loading").getString();
            int boxW = Math.max(148, UiTheme.width(mc.font, loadingText) + 28);
            int boxH = 30;
            int bx = (this.width - boxW) / 2;
            int by = (this.height - boxH) / 2;
            UiTheme.drawGlassPanel(graphics, bx, by, boxW, boxH);
            UiTheme.drawCenteredText(graphics, mc.font, loadingText, this.width / 2, by + UiTheme.textOffsetY(boxH), UiTheme.textPrimary());
        }
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        CefBrowserUi browser = CinemaUiManager.getBrowser();
        if (browser != null && !browser.isClosedSafe()) {
            browser.sendMouseMove(toPhysX(mouseX), toPhysY(mouseY));
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        CefBrowserUi browser = CinemaUiManager.getBrowser();
        if (browser != null && !browser.isClosedSafe()) {
            draggingButton = event.button();
            browser.sendMousePress(
                    toPhysX(event.x()),
                    toPhysY(event.y()),
                    event.button(),
                    sdlToAwtModifiers(event.modifiers()),
                    doubleClick
            );
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        int btn = draggingButton >= 0 ? draggingButton : event.button();
        draggingButton = -1;
        CefBrowserUi browser = CinemaUiManager.getBrowser();
        if (browser != null && !browser.isClosedSafe()) {
            browser.sendMouseRelease(
                    toPhysX(event.x()),
                    toPhysY(event.y()),
                    btn,
                    sdlToAwtModifiers(event.modifiers())
            );
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        int btn = draggingButton >= 0 ? draggingButton : event.button();
        CefBrowserUi browser = CinemaUiManager.getBrowser();
        if (browser != null && !browser.isClosedSafe()) {
            browser.sendMouseDrag(
                    toPhysX(event.x()),
                    toPhysY(event.y()),
                    btn,
                    sdlToAwtModifiers(event.modifiers())
            );
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        CefBrowserUi browser = CinemaUiManager.getBrowser();
        if (browser != null && !browser.isClosedSafe() && (scrollX != 0.0 || scrollY != 0.0)) {
            int px = toPhysX(mouseX);
            int py = toPhysY(mouseY);
            int mods = currentAwtModifiers();
            long now = System.currentTimeMillis();
            boolean handled = false;
            if (scrollY != 0.0) {
                int units = wheelY.computeUnits(scrollY, now);
                if (units != 0) {
                    browser.sendMouseWheel(px, py, mods, Math.abs(units), units > 0 ? 1 : -1);
                    handled = true;
                }
            }
            if (scrollX != 0.0) {
                int units = wheelX.computeUnits(scrollX, now);
                if (units != 0) {
                    browser.sendMouseWheel(px, py, mods | InputEvent.SHIFT_DOWN_MASK, Math.abs(units), units > 0 ? 1 : -1);
                    handled = true;
                }
            }
            if (handled) {
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int sdlKey = event.key();
        int sdlMods = event.modifiers();
        CefBrowserUi browser = CinemaUiManager.getBrowser();

        if (sdlKey == InputConstants.KEY_ESCAPE) {
            if (CinemaUiManager.isInputFocused() && browser != null && !browser.isClosedSafe()) {
                browser.imeCancelComposing();
                browser.sendKeyPress(java.awt.event.KeyEvent.VK_ESCAPE, sdlToAwtModifiers(sdlMods), 0L);
                return true;
            }
            onClose();
            return true;
        }

        if (!CinemaUiManager.isInputFocused() && VideoQueueScreen.matchesQueueKey(event)) {
            if (!awaitingInitialRelease) {
                VideoQueueScreen.drainQueueKeyClicks();
                onClose();
            }
            return true;
        }

        if (!CinemaUiManager.isInputFocused()
                && VideoRequestBrowser.getKeyBinding() != null
                && VideoRequestBrowser.getKeyBinding().matches(event)) {
            while (VideoRequestBrowser.getKeyBinding().consumeClick()) {
                // drain queued presses
            }
            CinemaUiManager.openVideoRequestBrowser();
            return true;
        }

        if (browser != null && !browser.isClosedSafe()) {
            if (handleEditShortcut(browser.getMainFrame(), sdlKey, sdlMods)) {
                return true;
            }
            int vk = sdlKeyToAwtVk(sdlKey);
            if (vk != -1) {
                browser.sendKeyPress(vk, sdlToAwtModifiers(sdlMods), 0L);
            }
        }
        return true;
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        int sdlKey = event.key();
        int sdlMods = event.modifiers();

        if (VideoQueueScreen.matchesQueueKey(event)) {
            awaitingInitialRelease = false;
            return true;
        }

        CefBrowserUi browser = CinemaUiManager.getBrowser();
        if (browser != null && !browser.isClosedSafe()) {
            int vk = sdlKeyToAwtVk(sdlKey);
            if (vk != -1) {
                browser.sendKeyRelease(vk, sdlToAwtModifiers(sdlMods), 0L);
            }
        }
        return true;
    }

    @Override
    public boolean preeditUpdated(PreeditEvent event) {
        CefBrowserUi browser = CinemaUiManager.getBrowser();
        if (browser == null || browser.isClosedSafe()) {
            return false;
        }
        if (event == null || event.fullText() == null || event.fullText().isEmpty()) {
            browser.imeCancelComposing();
        } else {
            browser.imeSetComposition(event.fullText(), event.caretPosition());
        }
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        CefBrowserUi browser = CinemaUiManager.getBrowser();
        if (browser == null || browser.isClosedSafe()) {
            return false;
        }
        // Prevent Ctrl shortcuts from emitting stray characters (do NOT block RALT / AltGr / 한영!)
        if (InputConstants.isKeyDown(InputConstants.KEY_LCONTROL)
                || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL)
                || InputConstants.isKeyDown(InputConstants.KEY_LALT)) {
            return true;
        }
        String text = event.codepointAsString();
        if (text != null && !text.isEmpty()) {
            browser.imeCommitText(text);
        }
        return true;
    }

    @Override
    public void onClose() {
        cleanupSessionHooks();
        boolean reloadScreens = CinemaUiManager.consumeReloadScreens();
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.gui.setScreen(parent);
        }
        if (reloadScreens) {
            CinemaModClient modClient = CinemaModClient.getInstance();
            if (modClient != null && modClient.getScreenManager() != null) {
                modClient.getScreenManager().reloadAll();
            }
        }
        if (parent == null) {
            NetworkUtil.sendShowVideoTimelinePacket();
        }
    }

    @Override
    public void removed() {
        cleanupSessionHooks();
        super.removed();
    }

    private void cleanupSessionHooks() {
        if (closedHandled) {
            return;
        }
        closedHandled = true;
        VideoQueueScreen.drainQueueKeyClicks();
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && inputFocusRegistered) {
            inputFocusRegistered = false;
            mc.onTextInputFocusChange(this, false);
        }
        CinemaUiManager.onScreenHidden(this);
    }

    private int toPhysX(double guiX) {
        CefBrowserUi browser = CinemaUiManager.getBrowser();
        int viewW;
        if (browser != null && !browser.isClosedSafe()) {
            viewW = browser.getViewportWidth();
        } else {
            Minecraft mc = Minecraft.getInstance();
            viewW = mc != null ? Math.max(16, mc.getWindow().getWidth()) : Math.max(16, this.width);
        }
        int scaled = (int) Math.round(guiX * viewW / (double) Math.max(1, this.width));
        return Math.max(0, Math.min(viewW, scaled));
    }

    private int toPhysY(double guiY) {
        CefBrowserUi browser = CinemaUiManager.getBrowser();
        int viewH;
        if (browser != null && !browser.isClosedSafe()) {
            viewH = browser.getViewportHeight();
        } else {
            Minecraft mc = Minecraft.getInstance();
            viewH = mc != null ? Math.max(16, mc.getWindow().getHeight()) : Math.max(16, this.height);
        }
        int scaled = (int) Math.round(guiY * viewH / (double) Math.max(1, this.height));
        return Math.max(0, Math.min(viewH, scaled));
    }

    // -------------------------------------------------------------------------
    // Shared SDL3 -> AWT conversion & Chromium edit shortcuts
    // -------------------------------------------------------------------------

    static int currentAwtModifiers() {
        int awt = 0;
        if (InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT)) {
            awt |= InputEvent.SHIFT_DOWN_MASK;
        }
        if (InputConstants.isKeyDown(InputConstants.KEY_LCONTROL) || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL)) {
            awt |= InputEvent.CTRL_DOWN_MASK;
        }
        if (InputConstants.isKeyDown(InputConstants.KEY_LALT) || InputConstants.isKeyDown(InputConstants.KEY_RALT)) {
            awt |= InputEvent.ALT_DOWN_MASK;
        }
        if (InputConstants.isKeyDown(InputConstants.KEY_LGUI) || InputConstants.isKeyDown(InputConstants.KEY_RGUI)) {
            awt |= InputEvent.META_DOWN_MASK;
        }
        return awt;
    }

    static int sdlToAwtModifiers(int sdlMods) {
        int awt = 0;
        if ((sdlMods & InputConstants.MOD_SHIFT) != 0) awt |= InputEvent.SHIFT_DOWN_MASK;
        if ((sdlMods & InputConstants.MOD_CONTROL) != 0) awt |= InputEvent.CTRL_DOWN_MASK;
        if ((sdlMods & InputConstants.MOD_ALT) != 0) awt |= InputEvent.ALT_DOWN_MASK;
        if ((sdlMods & InputConstants.MOD_SUPER) != 0) awt |= InputEvent.META_DOWN_MASK;
        return awt;
    }

    static boolean handleEditShortcut(@Nullable CefFrame frame, int sdlKey, int sdlMods) {
        if (frame == null) {
            return false;
        }
        boolean ctrl = (sdlMods & InputConstants.MOD_CONTROL) != 0;
        boolean shift = (sdlMods & InputConstants.MOD_SHIFT) != 0;
        if (!ctrl) {
            return false;
        }
        return switch (sdlKey) {
            case InputConstants.KEY_A -> {
                frame.selectAll();
                yield true;
            }
            case InputConstants.KEY_C -> {
                frame.copy();
                yield true;
            }
            case InputConstants.KEY_V -> {
                frame.paste();
                yield true;
            }
            case InputConstants.KEY_X -> {
                frame.cut();
                yield true;
            }
            case InputConstants.KEY_Z -> {
                if (shift) {
                    frame.redo();
                } else {
                    frame.undo();
                }
                yield true;
            }
            case InputConstants.KEY_Y -> {
                frame.redo();
                yield true;
            }
            default -> false;
        };
    }

    static int sdlKeyToAwtVk(int sdlKey) {
        // SDL3 HID scancodes: A..Z = 4..29
        if (sdlKey >= InputConstants.KEY_A && sdlKey <= InputConstants.KEY_Z) {
            return java.awt.event.KeyEvent.VK_A + (sdlKey - InputConstants.KEY_A);
        }
        // SDL3 HID scancodes: 1..9 = 30..38, 0 = 39
        if (sdlKey >= InputConstants.KEY_1 && sdlKey <= InputConstants.KEY_9) {
            return java.awt.event.KeyEvent.VK_1 + (sdlKey - InputConstants.KEY_1);
        }
        if (sdlKey == InputConstants.KEY_0) {
            return java.awt.event.KeyEvent.VK_0;
        }
        // SDL3 HID scancodes: F1..F12 = 58..69
        if (sdlKey >= InputConstants.KEY_F1 && sdlKey <= InputConstants.KEY_F12) {
            return java.awt.event.KeyEvent.VK_F1 + (sdlKey - InputConstants.KEY_F1);
        }
        return switch (sdlKey) {
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> java.awt.event.KeyEvent.VK_ENTER;
            case InputConstants.KEY_NUMPAD0 -> java.awt.event.KeyEvent.VK_NUMPAD0;
            case InputConstants.KEY_NUMPAD1 -> java.awt.event.KeyEvent.VK_NUMPAD1;
            case InputConstants.KEY_NUMPAD2 -> java.awt.event.KeyEvent.VK_NUMPAD2;
            case InputConstants.KEY_NUMPAD3 -> java.awt.event.KeyEvent.VK_NUMPAD3;
            case InputConstants.KEY_NUMPAD4 -> java.awt.event.KeyEvent.VK_NUMPAD4;
            case InputConstants.KEY_NUMPAD5 -> java.awt.event.KeyEvent.VK_NUMPAD5;
            case InputConstants.KEY_NUMPAD6 -> java.awt.event.KeyEvent.VK_NUMPAD6;
            case InputConstants.KEY_NUMPAD7 -> java.awt.event.KeyEvent.VK_NUMPAD7;
            case InputConstants.KEY_NUMPAD8 -> java.awt.event.KeyEvent.VK_NUMPAD8;
            case InputConstants.KEY_NUMPAD9 -> java.awt.event.KeyEvent.VK_NUMPAD9;
            case InputConstants.KEY_ADD -> java.awt.event.KeyEvent.VK_ADD;
            case 86 -> java.awt.event.KeyEvent.VK_SUBTRACT; // SDL_SCANCODE_KP_MINUS
            case InputConstants.KEY_MULTIPLY -> java.awt.event.KeyEvent.VK_MULTIPLY;
            case 84 -> java.awt.event.KeyEvent.VK_DIVIDE;   // SDL_SCANCODE_KP_DIVIDE
            case 99 -> java.awt.event.KeyEvent.VK_DECIMAL;  // SDL_SCANCODE_KP_PERIOD
            case InputConstants.KEY_NUMPADCOMMA -> java.awt.event.KeyEvent.VK_SEPARATOR;
            case InputConstants.KEY_NUMPADEQUALS -> java.awt.event.KeyEvent.VK_EQUALS;
            case InputConstants.KEY_ESCAPE -> java.awt.event.KeyEvent.VK_ESCAPE;
            case InputConstants.KEY_BACKSPACE -> java.awt.event.KeyEvent.VK_BACK_SPACE;
            case InputConstants.KEY_TAB -> java.awt.event.KeyEvent.VK_TAB;
            case InputConstants.KEY_SPACE -> java.awt.event.KeyEvent.VK_SPACE;
            case InputConstants.KEY_DELETE -> java.awt.event.KeyEvent.VK_DELETE;
            case InputConstants.KEY_INSERT -> java.awt.event.KeyEvent.VK_INSERT;
            case InputConstants.KEY_HOME -> java.awt.event.KeyEvent.VK_HOME;
            case InputConstants.KEY_END -> java.awt.event.KeyEvent.VK_END;
            case InputConstants.KEY_PAGEUP -> java.awt.event.KeyEvent.VK_PAGE_UP;
            case InputConstants.KEY_PAGEDOWN -> java.awt.event.KeyEvent.VK_PAGE_DOWN;
            case InputConstants.KEY_LEFT -> java.awt.event.KeyEvent.VK_LEFT;
            case InputConstants.KEY_RIGHT -> java.awt.event.KeyEvent.VK_RIGHT;
            case InputConstants.KEY_UP -> java.awt.event.KeyEvent.VK_UP;
            case InputConstants.KEY_DOWN -> java.awt.event.KeyEvent.VK_DOWN;
            case InputConstants.KEY_MINUS -> java.awt.event.KeyEvent.VK_MINUS;
            case InputConstants.KEY_EQUALS -> java.awt.event.KeyEvent.VK_EQUALS;
            case InputConstants.KEY_LBRACKET -> java.awt.event.KeyEvent.VK_OPEN_BRACKET;
            case InputConstants.KEY_RBRACKET -> java.awt.event.KeyEvent.VK_CLOSE_BRACKET;
            case InputConstants.KEY_BACKSLASH -> java.awt.event.KeyEvent.VK_BACK_SLASH;
            case InputConstants.KEY_SEMICOLON -> java.awt.event.KeyEvent.VK_SEMICOLON;
            case InputConstants.KEY_APOSTROPHE -> java.awt.event.KeyEvent.VK_QUOTE;
            case InputConstants.KEY_GRAVE -> java.awt.event.KeyEvent.VK_BACK_QUOTE;
            case InputConstants.KEY_COMMA -> java.awt.event.KeyEvent.VK_COMMA;
            case InputConstants.KEY_PERIOD -> java.awt.event.KeyEvent.VK_PERIOD;
            case InputConstants.KEY_SLASH -> java.awt.event.KeyEvent.VK_SLASH;
            case InputConstants.KEY_LSHIFT, InputConstants.KEY_RSHIFT -> java.awt.event.KeyEvent.VK_SHIFT;
            case InputConstants.KEY_LCONTROL, InputConstants.KEY_RCONTROL -> java.awt.event.KeyEvent.VK_CONTROL;
            case InputConstants.KEY_LALT, InputConstants.KEY_RALT -> java.awt.event.KeyEvent.VK_ALT;
            case InputConstants.KEY_LGUI, InputConstants.KEY_RGUI -> java.awt.event.KeyEvent.VK_META;
            default -> -1;
        };
    }

}
