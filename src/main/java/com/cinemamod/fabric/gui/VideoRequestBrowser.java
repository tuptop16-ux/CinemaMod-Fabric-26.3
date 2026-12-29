package com.cinemamod.fabric.gui;

import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.cef.CefBrowserCinema;
import com.cinemamod.fabric.cef.CefUtil;
import com.cinemamod.fabric.gui.modern.ModernButton;
import com.cinemamod.fabric.gui.modern.ModernIcons;
import com.cinemamod.fabric.gui.modern.ModernTextField;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.awt.event.InputEvent;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

public class VideoRequestBrowser extends Screen {

    private static final int TOOLBAR_HEIGHT = 32;
    private static final String HOME_URL = "https://www.youtube.com";
    private static final int SW_MAX_WIDTH = 1920;
    private static final int SW_MAX_HEIGHT = 1080;

    protected static KeyMapping keyBinding;
    private static CefBrowserCinema browser;

    @Nullable
    private final Screen parent;

    private ModernTextField urlField;
    private int margin = 24;
    private int browserLeft;
    private int browserTop;
    private int browserRight;
    private int browserBottom;
    private boolean browserTextInputActive;
    private boolean draggingInBrowser;
    private int draggingButton = -1;
    private final CinemaHtmlScreen.WheelAccumulator wheelY = new CinemaHtmlScreen.WheelAccumulator();
    private final CinemaHtmlScreen.WheelAccumulator wheelX = new CinemaHtmlScreen.WheelAccumulator();
    private String lastSeenUrl = "";
    private long loadingPulseUntilMs;

    public VideoRequestBrowser() {
        this(null);
    }

    public VideoRequestBrowser(@Nullable Screen parent) {
        super(Component.translatable("gui.cinemamod.browser.title"));
        this.parent = parent;
    }

    public static KeyMapping getKeyBinding() {
        return keyBinding;
    }

    public static boolean hasOpenBrowser() {
        return browser != null;
    }

    public static void forceCloseIfOpen() {
        if (browser != null) {
            browser.close();
            browser = null;
        }
    }

    private void computeLayout(int screenW, int screenH) {
        margin = Math.max(6, Math.min(36, Math.min(screenW, screenH) / 14));
        browserLeft = margin;
        browserRight = Math.max(browserLeft, screenW - margin);
        browserTop = margin + TOOLBAR_HEIGHT;
        browserBottom = Math.max(browserTop, screenH - margin);
    }

    @Override
    protected void init() {
        super.init();
        Minecraft mc = Minecraft.getInstance();
        computeLayout(this.width, this.height);

        int vw = vx(this.width);
        int vy = vy(this.height);
        if (CefUtil.isInit() && browser == null && vw > 0 && vy > 0) {
            browser = CefUtil.createBrowser(HOME_URL, vw, vy);
            loadingPulseUntilMs = System.currentTimeMillis() + 1800L;
        }

        int barY = margin + 5;
        int barH = 22;

        if (browser == null) {
            addRenderableWidget(new ModernButton(browserRight - 22, barY, 22, barH, Component.empty(), b -> onClose())
                    .variant(ModernButton.Variant.GHOST)
                    .icon(ModernIcons.Icon.CLOSE, 8));
            return;
        }

        addRenderableWidget(new ModernButton(browserLeft, barY, 22, barH, Component.empty(), b -> {
            browser.goBack();
            loadingPulseUntilMs = System.currentTimeMillis() + 1200L;
        })
                .variant(ModernButton.Variant.SURFACE)
                .icon(ModernIcons.Icon.CHEVRON_LEFT, 9)
                .tooltip(Component.translatable("gui.cinemamod.browser.back")));

        addRenderableWidget(new ModernButton(browserLeft + 26, barY, 22, barH, Component.empty(), b -> {
            browser.goForward();
            loadingPulseUntilMs = System.currentTimeMillis() + 1200L;
        })
                .variant(ModernButton.Variant.SURFACE)
                .icon(ModernIcons.Icon.CHEVRON_RIGHT, 9)
                .tooltip(Component.translatable("gui.cinemamod.browser.forward")));

        addRenderableWidget(new ModernButton(browserLeft + 52, barY, 22, barH, Component.empty(), b -> {
            String cur = browser.getURL();
            if (cur != null && !cur.isBlank()) {
                browser.loadURL(cur);
                loadingPulseUntilMs = System.currentTimeMillis() + 1500L;
            }
        })
                .variant(ModernButton.Variant.SURFACE)
                .icon(ModernIcons.Icon.REPLAY, 9)
                .tooltip(Component.translatable("gui.cinemamod.browser.reload")));

        addRenderableWidget(new ModernButton(browserLeft + 78, barY, 22, barH, Component.empty(), b -> {
            browser.loadURL(HOME_URL);
            loadingPulseUntilMs = System.currentTimeMillis() + 1500L;
        })
                .variant(ModernButton.Variant.SURFACE)
                .icon(ModernIcons.Icon.BROWSER, 9)
                .tooltip(Component.translatable("gui.cinemamod.browser.home")));

        int reqW = Math.max(60, Math.min(120, UiTheme.width(mc.font, Component.translatable("gui.cinemamod.browser.request")) + 24));
        addRenderableWidget(new ModernButton(browserRight - 26 - reqW, barY, reqW, barH,
                Component.translatable("gui.cinemamod.browser.request"), b -> requestCurrentUrl(mc))
                .variant(ModernButton.Variant.ACCENT)
                .icon(ModernIcons.Icon.PLUS, 8)
                .bold(true));

        addRenderableWidget(new ModernButton(browserRight - 22, barY, 22, barH, Component.empty(), b -> onClose())
                .variant(ModernButton.Variant.GHOST)
                .icon(ModernIcons.Icon.CLOSE, 8));

        int fieldX = browserLeft + 104;
        int fieldW = Math.max(40, (browserRight - 26 - reqW - 6) - fieldX);
        String existingUrl = urlField != null ? urlField.getValue() : browser.getURL();
        urlField = new ModernTextField(mc.font, fieldX, barY, fieldW, barH, Component.literal("URL / Search"), ModernIcons.Icon.SEARCH);
        urlField.setMaxLength(65535);
        urlField.setValue(existingUrl);
        addRenderableWidget(urlField);

        syncBrowserTextInputFocus(mc, true);
    }

    private void syncBrowserTextInputFocus(Minecraft mc, boolean active) {
        if (mc == null) {
            return;
        }
        if (browserTextInputActive != active) {
            browserTextInputActive = active;
            mc.onTextInputFocusChange(this, active);
        }
    }

    private void requestCurrentUrl(Minecraft mc) {
        if (browser == null) {
            return;
        }
        String url = urlField != null && urlField.isFocused() ? urlField.getValue() : browser.getURL();
        if (url != null && !url.isBlank() && mc.player != null && mc.player.connection != null) {
            com.cinemamod.fabric.util.OwnedVideoTracker.markFromUrlOrArg(url.trim());
            mc.player.connection.sendCommand("request " + url.trim());
            onClose();
        }
    }

    @Override
    public boolean capturesInput() {
        return browser != null && (urlField == null || !urlField.isFocused());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(g, mouseX, mouseY, partialTick);
        int pad = Math.min(6, Math.max(2, margin - 2));
        int topX = Math.max(0, browserLeft - pad);
        int topY = Math.max(0, margin - pad);
        int topW = Math.max(16, (browserRight + pad) - topX);
        int topH = Math.max(16, (browserBottom + pad) - topY);
        UiTheme.drawGlassPanel(g, topX, topY, topW, topH);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (browser != null) {
            String currentUrl = browser.getURL();
            if (!currentUrl.equals(lastSeenUrl)) {
                lastSeenUrl = currentUrl;
                loadingPulseUntilMs = Math.max(loadingPulseUntilMs, System.currentTimeMillis() + 900L);
            }
            if (urlField != null && !urlField.isFocused() && !currentUrl.equals(urlField.getValue())) {
                urlField.setValue(currentUrl);
                urlField.moveCursorToStart(false);
            }
        }

        super.extractRenderState(graphics, mouseX, mouseY, partialTick);

        if (browser == null) {
            UiTheme.drawCenteredBoldText(graphics, Minecraft.getInstance().font,
                    Component.translatable("gui.cinemamod.browser.unavailable").getString(),
                    this.width / 2, this.height / 2 - 4, UiTheme.dangerColor());
            return;
        }

        Identifier texId = browser.renderer.getTextureIdentifier();
        if (texId != null) {
            graphics.blit(texId, browserLeft, browserTop, browserRight, browserBottom, 0.0f, 1.0f, 0.0f, 1.0f);
        } else {
            UiTheme.drawRoundedBox(graphics, browserLeft, browserTop,
                    Math.max(1, browserRight - browserLeft), Math.max(1, browserBottom - browserTop),
                    4, 0xFF101014, UiTheme.subtleBorder());
            UiTheme.drawCenteredText(graphics, Minecraft.getInstance().font,
                    Component.translatable("gui.cinemamod.browser.loading").getString(),
                    (browserLeft + browserRight) / 2, (browserTop + browserBottom) / 2 - 4, UiTheme.textMuted());
        }

        long now = System.currentTimeMillis();
        if (texId == null || now < loadingPulseUntilMs) {
            int barW = Math.max(1, browserRight - browserLeft);
            float phase = (now % 900L) / 900.0f;
            int segW = Math.max(24, barW / 4);
            int sx = browserLeft + Math.round((barW - segW) * phase);
            graphics.fill(browserLeft, browserTop, browserRight, browserTop + 2, UiTheme.withAlpha(UiTheme.accentRgb(), 0.25f));
            graphics.fill(sx, browserTop, Math.min(browserRight, sx + segW), browserTop + 2, UiTheme.accent());
        }
    }

    @Override
    public void onClose() {
        cleanupBrowserHooks();
        forceCloseIfOpen();
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.gui.setScreen(parent);
        } else {
            super.onClose();
        }
    }

    @Override
    public void removed() {
        cleanupBrowserHooks();
        forceCloseIfOpen();
        super.removed();
    }

    private void cleanupBrowserHooks() {
        draggingInBrowser = false;
        draggingButton = -1;
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && browserTextInputActive) {
            browserTextInputActive = false;
            mc.onTextInputFocusChange(this, false);
        }
        if (browser != null) {
            browser.imeFinishComposingText(false);
        }
    }

    @Override
    public void resize(int width, int height) {
        computeLayout(width, height);
        super.resize(width, height);
        int vw = vx(width);
        int vy = vy(height);
        if (browser != null && vw > 0 && vy > 0) {
            browser.resize(vw, vy);
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int sdlKey = event.key();
        int sdlMods = event.modifiers();
        if (sdlKey == InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (urlField != null && urlField.isFocused()) {
            if (sdlKey == InputConstants.KEY_RETURN || sdlKey == InputConstants.KEY_NUMPADENTER) {
                String input = urlField.getValue();
                urlField.setFocused(false);
                syncBrowserTextInputFocus(Minecraft.getInstance(), true);
                if (browser != null && input != null && !input.isBlank()) {
                    browser.loadURL(normalizeOrSearchUrl(input));
                    loadingPulseUntilMs = System.currentTimeMillis() + 1800L;
                }
                return true;
            }
            return urlField.keyPressed(event);
        }
        if (browser != null) {
            if (CinemaHtmlScreen.handleEditShortcut(browser.getMainFrame(), sdlKey, sdlMods)) {
                return true;
            }
            int vk = CinemaHtmlScreen.sdlKeyToAwtVk(sdlKey);
            if (vk != -1) {
                browser.sendKeyPress(vk, CinemaHtmlScreen.sdlToAwtModifiers(sdlMods), 0L);
            }
        }
        return true;
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        int sdlKey = event.key();
        int sdlMods = event.modifiers();
        if (sdlKey == InputConstants.KEY_ESCAPE) {
            return true;
        }
        if (urlField != null && urlField.isFocused()) {
            return urlField.keyReleased(event);
        }
        if (browser != null) {
            int vk = CinemaHtmlScreen.sdlKeyToAwtVk(sdlKey);
            if (vk != -1) {
                browser.sendKeyRelease(vk, CinemaHtmlScreen.sdlToAwtModifiers(sdlMods), 0L);
            }
        }
        return true;
    }

    @Override
    public boolean preeditUpdated(PreeditEvent event) {
        if (urlField != null && urlField.isFocused()) {
            return urlField.preeditUpdated(event);
        }
        if (browser == null) {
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
        if (urlField != null && urlField.isFocused()) {
            return urlField.charTyped(event);
        }
        if (browser != null) {
            if (InputConstants.isKeyDown(InputConstants.KEY_LCONTROL)
                    || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL)
                    || InputConstants.isKeyDown(InputConstants.KEY_LALT)) {
                return true;
            }
            String s = event.codepointAsString();
            if (s != null && !s.isEmpty()) {
                browser.imeCommitText(s);
            }
        }
        return true;
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        super.mouseMoved(mouseX, mouseY);
        if (browser != null && isInBrowserBounds(mouseX, mouseY)) {
            browser.sendMouseMove(mx(mouseX), my(mouseY));
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        boolean widgetHandled = super.mouseClicked(event, doubleClick);
        boolean overUrl = urlField != null && urlField.isMouseOver(event.x(), event.y());
        if (urlField != null) {
            urlField.setFocused(overUrl);
        }
        syncBrowserTextInputFocus(Minecraft.getInstance(), !overUrl && browser != null);

        if (widgetHandled || overUrl) {
            return true;
        }
        if (browser != null && isInBrowserBounds(event.x(), event.y())) {
            int btn = event.button();
            if (btn == InputConstants.MOUSE_BUTTON_LEFT
                    || btn == InputConstants.MOUSE_BUTTON_MIDDLE
                    || btn == InputConstants.MOUSE_BUTTON_RIGHT) {
                draggingInBrowser = true;
                draggingButton = btn;
                browser.setFocus(true);
                browser.sendMousePress(
                        mx(event.x()),
                        my(event.y()),
                        btn,
                        CinemaHtmlScreen.sdlToAwtModifiers(event.modifiers()),
                        doubleClick
                );
            }
        }
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (draggingInBrowser && browser != null) {
            int btn = draggingButton >= 0 ? draggingButton : event.button();
            browser.sendMouseDrag(
                    mx(event.x()),
                    my(event.y()),
                    btn,
                    CinemaHtmlScreen.sdlToAwtModifiers(event.modifiers())
            );
            return true;
        }
        boolean widgetHandled = super.mouseDragged(event, dragX, dragY);
        if (widgetHandled || (urlField != null && urlField.isFocused())) {
            return true;
        }
        if (browser != null && isInBrowserBounds(event.x(), event.y())) {
            browser.sendMouseDrag(
                    mx(event.x()),
                    my(event.y()),
                    event.button(),
                    CinemaHtmlScreen.sdlToAwtModifiers(event.modifiers())
            );
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (draggingInBrowser && browser != null) {
            int btn = draggingButton >= 0 ? draggingButton : event.button();
            draggingInBrowser = false;
            draggingButton = -1;
            browser.sendMouseRelease(
                    mx(event.x()),
                    my(event.y()),
                    btn,
                    CinemaHtmlScreen.sdlToAwtModifiers(event.modifiers())
            );
            return true;
        }
        boolean widgetHandled = super.mouseReleased(event);
        if (widgetHandled || (urlField != null && urlField.isFocused())) {
            return true;
        }
        if (browser != null && isInBrowserBounds(event.x(), event.y())) {
            int btn = event.button();
            if (btn == InputConstants.MOUSE_BUTTON_LEFT
                    || btn == InputConstants.MOUSE_BUTTON_MIDDLE
                    || btn == InputConstants.MOUSE_BUTTON_RIGHT) {
                browser.sendMouseRelease(
                        mx(event.x()),
                        my(event.y()),
                        btn,
                        CinemaHtmlScreen.sdlToAwtModifiers(event.modifiers())
                );
            }
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (urlField != null && urlField.isFocused()) {
            return urlField.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }
        if (browser != null && isInBrowserBounds(mouseX, mouseY) && (scrollY != 0.0 || scrollX != 0.0)) {
            int mods = CinemaHtmlScreen.currentAwtModifiers();
            long now = System.currentTimeMillis();
            if (scrollY != 0.0) {
                int units = wheelY.computeUnits(scrollY, now);
                if (units != 0) {
                    browser.sendMouseWheel(mx(mouseX), my(mouseY), mods, Math.abs(units), units > 0 ? 1 : -1);
                }
            }
            if (scrollX != 0.0) {
                int units = wheelX.computeUnits(scrollX, now);
                if (units != 0) {
                    browser.sendMouseWheel(mx(mouseX), my(mouseY), mods | InputEvent.SHIFT_DOWN_MASK, Math.abs(units), units > 0 ? 1 : -1);
                }
            }
        }
        return true;
    }

    private static String normalizeOrSearchUrl(String raw) {
        String s = raw.trim();
        String lower = s.toLowerCase();
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            return s;
        }
        // Heuristic: no whitespace and contains a dot (or localhost / IP:port) -> treat as URL
        if (!s.contains(" ") && (s.contains(".") || lower.startsWith("localhost"))) {
            return "https://" + s;
        }
        return "https://www.youtube.com/results?search_query=" + URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private boolean isInBrowserBounds(double x, double y) {
        return x >= browserLeft && x <= browserRight
                && y >= browserTop && y <= browserBottom;
    }

    public int vx(double screenW) {
        return computeBrowserViewport(screenW, this.height)[0];
    }

    public int vy(double screenH) {
        return computeBrowserViewport(this.width, screenH)[1];
    }

    private int[] computeBrowserViewport(double screenW, double screenH) {
        double scale = Minecraft.getInstance().getWindow().getGuiScale();
        int w = Math.max(16, (int) Math.floor((screenW - margin * 2) * scale));
        int h = Math.max(16, (int) Math.floor((screenH - margin * 2 - TOOLBAR_HEIGHT) * scale));
        CinemaModClient modClient = CinemaModClient.getInstance();
        boolean hwAccel = modClient != null && modClient.getVideoSettings() != null
                && modClient.getVideoSettings().isHardwareAcceleration();
        if (!hwAccel && (w > SW_MAX_WIDTH || h > SW_MAX_HEIGHT)) {
            double ratio = Math.min((double) SW_MAX_WIDTH / w, (double) SW_MAX_HEIGHT / h);
            w = Math.max(16, (int) Math.round(w * ratio));
            h = Math.max(16, (int) Math.round(h * ratio));
        }
        return new int[]{w, h};
    }

    public int mx(double x) {
        int maxW = Math.max(1, vx(this.width));
        int boxW = Math.max(1, browserRight - browserLeft);
        return Math.max(0, Math.min(maxW, (int) Math.round((x - browserLeft) * maxW / (double) boxW)));
    }

    public int my(double y) {
        int maxH = Math.max(1, vy(this.height));
        int boxH = Math.max(1, browserBottom - browserTop);
        return Math.max(0, Math.min(maxH, (int) Math.round((y - browserTop) * maxH / (double) boxH)));
    }

    public static void registerKeyInput() {
        keyBinding = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.cinemamod.openrequestbrowser",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_G,
                CinemaModClient.KEYBIND_CATEGORY
        ));

        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            if (keyBinding == null) {
                return;
            }
            boolean clicked = false;
            while (keyBinding.consumeClick()) {
                clicked = true;
            }
            if (!clicked || client.gui.screen() != null) {
                return;
            }
            client.gui.setScreen(new VideoRequestBrowser());
        });
    }

}
