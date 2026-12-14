package com.cinemamod.fabric.gui;

import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.VideoSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Interactive UI Theme & Free Color Customizer with live preview card.
 * Allows switching presets or tuning Accent RGB, Panel Background RGB, Opacity, and Layout freely.
 */
public class UiThemeSettingsScreen extends Screen {

    private static final int ROW_STEP = 23;

    @Nullable
    private final Screen parent;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int previewY;

    public UiThemeSettingsScreen(@Nullable Screen parent) {
        super(Component.translatable("gui.cinemamod.ui.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        VideoSettings s = CinemaModClient.getInstance().getVideoSettings();

        panelW = Math.min(430, this.width - 20);
        panelH = Math.min(314, this.height - 16);
        panelX = (this.width - panelW) / 2;
        panelY = (this.height - panelH) / 2;

        int pad = 12;
        int fullW = panelW - pad * 2;
        int gap = 8;
        int halfW = (fullW - gap) / 2;
        int leftX = panelX + pad;
        int rightX = leftX + halfW + gap;

        previewY = panelY + 32;
        int y = previewY + 50;

        // Row 1: Theme Preset | Panel Opacity
        addRenderableWidget(Button.builder(
                presetLabel(s.getUiTheme()),
                btn -> {
                    s.setNextUiThemePreset();
                    s.saveAsync();
                    rebuildWidgets();
                }
        ).bounds(leftX, y, halfW, 20).build());

        double alphaNorm = (s.getUiPanelAlpha() - 0.40f) / 0.60f;
        addRenderableWidget(new AbstractSliderButton(
                rightX, y, halfW, 20,
                opacityLabel(s.getUiPanelAlpha()),
                Math.max(0.0, Math.min(1.0, alphaNorm))
        ) {
            @Override
            protected void updateMessage() {
                setMessage(opacityLabel(0.40f + (float) this.value * 0.60f));
            }

            @Override
            protected void applyValue() {
                s.setUiPanelAlpha(0.40f + (float) this.value * 0.60f);
            }
        });
        y += ROW_STEP;

        // Row 2..4: Left = Accent R/G/B | Right = Panel Background R/G/B
        int acc = s.getUiAccentColor();
        int bg = s.getUiPanelBgColor();

        addRenderableWidget(colorChannelSlider(leftX, y, halfW, "gui.cinemamod.ui.accent_r", (acc >> 16) & 0xFF, v -> {
            s.setUiTheme("custom");
            s.setUiAccentColor((v << 16) | (s.getUiAccentColor() & 0x00FFFF));
        }));
        addRenderableWidget(colorChannelSlider(rightX, y, halfW, "gui.cinemamod.ui.bg_r", (bg >> 16) & 0xFF, v -> {
            s.setUiTheme("custom");
            s.setUiPanelBgColor((v << 16) | (s.getUiPanelBgColor() & 0x00FFFF));
        }));
        y += ROW_STEP;

        addRenderableWidget(colorChannelSlider(leftX, y, halfW, "gui.cinemamod.ui.accent_g", (acc >> 8) & 0xFF, v -> {
            s.setUiTheme("custom");
            s.setUiAccentColor((s.getUiAccentColor() & 0xFF00FF) | (v << 8));
        }));
        addRenderableWidget(colorChannelSlider(rightX, y, halfW, "gui.cinemamod.ui.bg_g", (bg >> 8) & 0xFF, v -> {
            s.setUiTheme("custom");
            s.setUiPanelBgColor((s.getUiPanelBgColor() & 0xFF00FF) | (v << 8));
        }));
        y += ROW_STEP;

        addRenderableWidget(colorChannelSlider(leftX, y, halfW, "gui.cinemamod.ui.accent_b", acc & 0xFF, v -> {
            s.setUiTheme("custom");
            s.setUiAccentColor((s.getUiAccentColor() & 0xFFFF00) | v);
        }));
        addRenderableWidget(colorChannelSlider(rightX, y, halfW, "gui.cinemamod.ui.bg_b", bg & 0xFF, v -> {
            s.setUiTheme("custom");
            s.setUiPanelBgColor((s.getUiPanelBgColor() & 0xFFFF00) | v);
        }));
        y += ROW_STEP;

        // Row 5: Show Now Playing Card | Compact Mode
        addRenderableWidget(Button.builder(
                toggleLabel("gui.cinemamod.ui.show_now_playing", s.isUiShowNowPlaying()),
                btn -> {
                    s.setUiShowNowPlaying(!s.isUiShowNowPlaying());
                    btn.setMessage(toggleLabel("gui.cinemamod.ui.show_now_playing", s.isUiShowNowPlaying()));
                }
        ).bounds(leftX, y, halfW, 20).build());

        addRenderableWidget(Button.builder(
                toggleLabel("gui.cinemamod.ui.compact_mode", s.isUiCompactMode()),
                btn -> {
                    s.setUiCompactMode(!s.isUiCompactMode());
                    btn.setMessage(toggleLabel("gui.cinemamod.ui.compact_mode", s.isUiCompactMode()));
                }
        ).bounds(rightX, y, halfW, 20).build());
        y += ROW_STEP + 2;

        // Row 6: Reset to Teto Default | Done
        addRenderableWidget(Button.builder(
                Component.translatable("gui.cinemamod.ui.reset"),
                btn -> {
                    s.applyUiThemePreset("teto");
                    s.setUiShowNowPlaying(true);
                    s.setUiCompactMode(false);
                    s.saveAsync();
                    rebuildWidgets();
                }
        ).bounds(leftX, y, halfW, 20).build());

        addRenderableWidget(Button.builder(
                Component.translatable("gui.cinemamod.close"),
                btn -> onClose()
        ).bounds(rightX, y, halfW, 20).build());
    }

    private interface IntConsumer {
        void accept(int val);
    }

    private AbstractSliderButton colorChannelSlider(int x, int y, int w, String key, int initial, IntConsumer setter) {
        return new AbstractSliderButton(x, y, w, 20, Component.translatable(key, initial), initial / 255.0) {
            @Override
            protected void updateMessage() {
                int v = Math.round((float) this.value * 255f);
                setMessage(Component.translatable(key, v));
            }

            @Override
            protected void applyValue() {
                int v = Math.max(0, Math.min(255, Math.round((float) this.value * 255f)));
                setter.accept(v);
            }
        };
    }

    private static Component presetLabel(String theme) {
        String label = Component.translatable("gui.cinemamod.ui.preset." + theme).getString();
        return Component.translatable("gui.cinemamod.ui.preset", label);
    }

    private static Component opacityLabel(float alpha) {
        return Component.translatable("gui.cinemamod.ui.opacity", Math.round(alpha * 100f));
    }

    private static Component toggleLabel(String key, boolean enabled) {
        return Component.literal(Component.translatable(key).getString() + ": " + (enabled ? "ON" : "OFF"));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        UiTheme.drawBorderedBox(graphics, panelX, panelY, panelW, panelH, UiTheme.panelBg(), UiTheme.border());
        graphics.fill(panelX, panelY, panelX + panelW, panelY + 26, UiTheme.headerBg());
        graphics.fill(panelX, panelY, panelX + panelW, panelY + 2, UiTheme.accent());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        Minecraft mc = Minecraft.getInstance();
        VideoSettings s = CinemaModClient.getInstance().getVideoSettings();

        graphics.text(mc.font, this.title, panelX + 12, panelY + 9, UiTheme.textPrimary(), false);

        // Live preview card
        int px = panelX + 12;
        int pw = panelW - 24;
        int ph = 42;
        UiTheme.drawBorderedBox(graphics, px, previewY, pw, ph, UiTheme.cardBg(), UiTheme.border());
        graphics.fill(px, previewY, px + 3, previewY + ph, UiTheme.accent());

        // Color swatches on the right
        int swatchW = 46;
        int sx = px + pw - swatchW - 8;
        UiTheme.drawBorderedBox(graphics, sx, previewY + 6, swatchW, 14, UiTheme.accent(), 0xFFFFFFFF);
        graphics.text(mc.font, String.format("#%06X", s.getUiAccentColor()), sx - 48, previewY + 9, UiTheme.textMuted(), false);

        graphics.text(mc.font, Component.translatable("gui.cinemamod.ui.preview_title"), px + 10, previewY + 7, UiTheme.accent(), false);
        graphics.text(mc.font, Component.translatable("gui.cinemamod.ui.preview_sub"), px + 10, previewY + 19, UiTheme.textPrimary(), false);

        // Sample progress bar
        int barX = px + 10;
        int barY = previewY + 32;
        int barW = pw - 20;
        graphics.fill(barX, barY, barX + barW, barY + 4, UiTheme.progressTrack());
        graphics.fill(barX, barY, barX + (int) (barW * 0.65f), barY + 4, UiTheme.accent());
    }

    @Override
    public void onClose() {
        CinemaModClient.getInstance().getVideoSettings().saveAsync();
        Minecraft mc = Minecraft.getInstance();
        if (parent != null) {
            mc.gui.setScreen(parent);
        } else {
            super.onClose();
        }
    }

}
