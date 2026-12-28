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
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public class VideoRequestBrowser extends Screen {

    protected static KeyMapping keyBinding;
    private static CefBrowserCinema browser;
    private static final int BROWSER_OFFSET = 44;

    private ModernTextField urlField;

    public VideoRequestBrowser() {
        super(Component.translatable("gui.cinemamod.browser.title"));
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

    @Override
    protected void init() {
        super.init();
        Minecraft mc = Minecraft.getInstance();

        if (CefUtil.isInit() && browser == null) {
            browser = CefUtil.createBrowser("https://www.youtube.com", vx(width), vy(height));
        }

        int barY = BROWSER_OFFSET - 28;
        int barH = 22;

        if (browser == null) {
            addRenderableWidget(new ModernButton(width - BROWSER_OFFSET - 22, barY, 22, barH, Component.empty(), b -> onClose())
                    .variant(ModernButton.Variant.GHOST)
                    .icon(ModernIcons.Icon.CLOSE, 8));
            return;
        }

        addRenderableWidget(new ModernButton(BROWSER_OFFSET, barY, 22, barH, Component.empty(), b -> browser.goBack())
                .variant(ModernButton.Variant.SURFACE)
                .icon(ModernIcons.Icon.CHEVRON_LEFT, 9));

        addRenderableWidget(new ModernButton(BROWSER_OFFSET + 26, barY, 22, barH, Component.empty(), b -> browser.goForward())
                .variant(ModernButton.Variant.SURFACE)
                .icon(ModernIcons.Icon.CHEVRON_RIGHT, 9));

        int reqW = Math.max(66, UiTheme.width(mc.font, Component.translatable("gui.cinemamod.browser.request")) + 24);
        addRenderableWidget(new ModernButton(width - BROWSER_OFFSET - 26 - reqW, barY, reqW, barH,
                Component.translatable("gui.cinemamod.browser.request"), b -> requestCurrentUrl(mc))
                .variant(ModernButton.Variant.ACCENT)
                .icon(ModernIcons.Icon.PLUS, 8)
                .bold(true));

        addRenderableWidget(new ModernButton(width - BROWSER_OFFSET - 22, barY, 22, barH, Component.empty(), b -> onClose())
                .variant(ModernButton.Variant.GHOST)
                .icon(ModernIcons.Icon.CLOSE, 8));

        int fieldX = BROWSER_OFFSET + 52;
        int fieldW = Math.max(80, width - BROWSER_OFFSET * 2 - 52 - reqW - 32);
        urlField = new ModernTextField(mc.font, fieldX, barY, fieldW, barH, Component.literal("URL"), ModernIcons.Icon.SEARCH);
        urlField.setMaxLength(65535);
        urlField.setValue(browser.getURL());
        addRenderableWidget(urlField);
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
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(g, mouseX, mouseY, partialTick);
        int topX = BROWSER_OFFSET - 6;
        int topY = BROWSER_OFFSET - 34;
        int topW = width - (BROWSER_OFFSET - 6) * 2;
        int topH = height - topY - (BROWSER_OFFSET - 8);
        UiTheme.drawGlassPanel(g, topX, topY, topW, topH);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (browser != null && urlField != null && !urlField.isFocused()) {
            String currentUrl = browser.getURL();
            if (!currentUrl.equals(urlField.getValue())) {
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
            graphics.blit(texId, BROWSER_OFFSET, BROWSER_OFFSET, width - BROWSER_OFFSET, height - BROWSER_OFFSET, 0.0f, 1.0f, 0.0f, 1.0f);
        } else {
            UiTheme.drawRoundedBox(graphics, BROWSER_OFFSET, BROWSER_OFFSET,
                    width - BROWSER_OFFSET * 2, height - BROWSER_OFFSET * 2, 4, 0xFF101014, UiTheme.subtleBorder());
        }
    }

    @Override
    public void onClose() {
        super.onClose();
        if (browser != null) {
            browser.close();
            browser = null;
        }
    }

    @Override
    public void resize(int width, int height) {
        super.resize(width, height);
        if (browser != null && width > 100 && height > 100) {
            browser.resize(vx(width), vy(height));
        }
    }

    private static int remapKeyCode(int keyCode) {
        return switch (keyCode) {
            case InputConstants.KEY_BACKSPACE -> java.awt.event.KeyEvent.VK_BACK_SPACE;
            case InputConstants.KEY_DELETE -> java.awt.event.KeyEvent.VK_DELETE;
            case InputConstants.KEY_DOWN -> java.awt.event.KeyEvent.VK_DOWN;
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> java.awt.event.KeyEvent.VK_ENTER;
            case InputConstants.KEY_ESCAPE -> java.awt.event.KeyEvent.VK_ESCAPE;
            case InputConstants.KEY_LEFT -> java.awt.event.KeyEvent.VK_LEFT;
            case InputConstants.KEY_RIGHT -> java.awt.event.KeyEvent.VK_RIGHT;
            case InputConstants.KEY_TAB -> java.awt.event.KeyEvent.VK_TAB;
            case InputConstants.KEY_UP -> java.awt.event.KeyEvent.VK_UP;
            case InputConstants.KEY_PAGEUP -> java.awt.event.KeyEvent.VK_PAGE_UP;
            case InputConstants.KEY_PAGEDOWN -> java.awt.event.KeyEvent.VK_PAGE_DOWN;
            case InputConstants.KEY_END -> java.awt.event.KeyEvent.VK_END;
            case InputConstants.KEY_HOME -> java.awt.event.KeyEvent.VK_HOME;
            default -> -1;
        };
    }

    private static int remapScanCode(int scanCode) {
        return switch (scanCode) {
            case 327 -> 0x47;
            case 328 -> 0x48;
            case 329 -> 0x49;
            case 331 -> 0x4B;
            case 333 -> 0x4D;
            case 335 -> 0x4F;
            case 336 -> 0x50;
            case 337, 338 -> 0x51;
            case 339 -> 0x53;
            default -> scanCode;
        };
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();
        if (keyCode == InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (urlField != null && urlField.isFocused()) {
            if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) {
                String newURL = urlField.getValue();
                urlField.setFocused(false);
                if (browser != null && newURL != null && !newURL.isBlank()) {
                    browser.loadURL(newURL.trim());
                }
                return true;
            }
            return urlField.keyPressed(event);
        }
        if (browser != null) {
            int remap = remapKeyCode(keyCode);
            if (remap != -1) {
                browser.sendKeyPress(remap, event.modifiers(), remapScanCode(event.key()));
            }
        }
        return true;
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        int keyCode = event.key();
        if (keyCode == InputConstants.KEY_ESCAPE) {
            return true;
        }
        if (urlField != null && urlField.isFocused()) {
            return urlField.keyReleased(event);
        }
        if (browser != null) {
            int remap = remapKeyCode(keyCode);
            if (remap != -1) {
                if (remap == java.awt.event.KeyEvent.VK_ENTER) {
                    browser.sendKeyTyped((char) 13, 0);
                }
                browser.sendKeyRelease(remap, event.modifiers(), remapScanCode(event.key()));
            }
        }
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (urlField != null && urlField.isFocused()) {
            return urlField.charTyped(event);
        }
        if (browser != null) {
            String s = event.codepointAsString();
            for (int i = 0; i < s.length(); i++) {
                browser.sendKeyTyped(s.charAt(i), 0);
            }
        }
        return true;
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        super.mouseMoved(mouseX, mouseY);
        if (browser != null && (urlField == null || !urlField.isFocused())) {
            browser.sendMouseMove(mx(mouseX), my(mouseY));
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        boolean widgetHandled = super.mouseClicked(event, doubleClick);
        if (urlField != null) {
            urlField.setFocused(urlField.isMouseOver(event.x(), event.y()));
        }
        if (widgetHandled || (urlField != null && urlField.isFocused())) {
            return true;
        }
        if (browser != null && event.button() == 0 && isInBrowserBounds(event.x(), event.y())) {
            browser.sendMousePress(mx(event.x()), my(event.y()), event.button());
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        boolean widgetHandled = super.mouseReleased(event);
        if (widgetHandled || (urlField != null && urlField.isFocused())) {
            return true;
        }
        if (browser != null && event.button() == 0 && isInBrowserBounds(event.x(), event.y())) {
            browser.sendMouseRelease(mx(event.x()), my(event.y()), event.button());
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (urlField != null && urlField.isFocused()) {
            return urlField.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }
        if (browser != null && isInBrowserBounds(mouseX, mouseY)) {
            browser.sendMouseWheel(mx(mouseX), my(mouseY), 0, (int) Math.signum(scrollY), 90);
        }
        return true;
    }

    private boolean isInBrowserBounds(double x, double y) {
        return x >= BROWSER_OFFSET && x <= width - BROWSER_OFFSET
                && y >= BROWSER_OFFSET && y <= height - BROWSER_OFFSET;
    }

    public int vx(double x) {
        return (int) ((x - BROWSER_OFFSET * 2) * Minecraft.getInstance().getWindow().getGuiScale());
    }

    public int vy(double y) {
        return (int) ((y - BROWSER_OFFSET * 2) * Minecraft.getInstance().getWindow().getGuiScale());
    }

    public int mx(double x) {
        return (int) ((x - BROWSER_OFFSET) * Minecraft.getInstance().getWindow().getGuiScale());
    }

    public int my(double y) {
        return (int) ((y - BROWSER_OFFSET) * Minecraft.getInstance().getWindow().getGuiScale());
    }

    public static void registerKeyInput() {
        keyBinding = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.cinemamod.openrequestbrowser",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_G,
                CinemaModClient.KEYBIND_CATEGORY
        ));

        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            if (keyBinding.consumeClick()) {
                client.gui.setScreen(new VideoRequestBrowser());
            }
        });
    }

}
