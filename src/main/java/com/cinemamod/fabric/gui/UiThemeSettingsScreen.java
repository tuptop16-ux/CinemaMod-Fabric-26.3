package com.cinemamod.fabric.gui;

import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.VideoSettings;
import com.cinemamod.fabric.gui.modern.ModernButton;
import com.cinemamod.fabric.gui.modern.ModernIcons;
import com.cinemamod.fabric.gui.modern.ModernSlider;
import com.cinemamod.fabric.gui.modern.ModernTextField;
import com.cinemamod.fabric.gui.modern.ModernToggle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * Full-featured UI Customization Studio with:
 * - Live miniature dashboard preview card (updates instantaneously)
 * - Tab 1: 8 dual-swatch presets, Accent/Background/Text target selector, RGB sliders, HEX input, Opacity
 * - Tab 2: Font style switcher (Pretendard Medium/Bold/Large/Vanilla), Corner radius, Width scale, Toggles, Position reset
 */
public class UiThemeSettingsScreen extends Screen {

    private static final String[] PRESET_KEYS = {
            "teto", "obsidian", "neo", "peach", "emerald", "violet", "sakura", "light"
    };

    private static final int TAB_COLORS = 0;
    private static final int TAB_STYLE = 1;

    private static final int TARGET_ACCENT = 0;
    private static final int TARGET_BG = 1;
    private static final int TARGET_TEXT = 2;

    @Nullable
    private final Screen parent;

    private int activeTab = TAB_COLORS;
    private int colorTarget = TARGET_ACCENT;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int headerH = 30;
    private int previewY;

    private ModernSlider rSlider;
    private ModernSlider gSlider;
    private ModernSlider bSlider;
    private ModernTextField hexField;
    private boolean updatingHexInternally;

    public UiThemeSettingsScreen(@Nullable Screen parent) {
        super(Component.translatable("gui.cinemamod.ui.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        VideoSettings s = CinemaModClient.getInstance().getVideoSettings();

        panelW = Math.max(200, Math.min(480, this.width - 16));
        panelH = Math.max(200, Math.min(348, this.height - 14));
        panelX = (this.width - panelW) / 2;
        panelY = (this.height - panelH) / 2;

        int pad = 12;
        int fullW = panelW - pad * 2;
        int leftX = panelX + pad;
        int gap = 6;

        // Header close button
        addRenderableWidget(new ModernButton(panelX + panelW - pad - 22, panelY + 5, 22, 20, Component.empty(), b -> onClose())
                .variant(ModernButton.Variant.GHOST)
                .icon(ModernIcons.Icon.CLOSE, 8));

        // Live preview region
        previewY = panelY + headerH + 8;
        int previewH = 58;

        // Tab bar right below preview
        int tabY = previewY + previewH + 8;
        int tabW = (fullW - gap) / 2;
        addRenderableWidget(new ModernButton(leftX, tabY, tabW, 22,
                Component.translatable("gui.cinemamod.ui.tab.colors"),
                b -> {
                    activeTab = TAB_COLORS;
                    rebuildWidgets();
                })
                .variant(activeTab == TAB_COLORS ? ModernButton.Variant.SURFACE : ModernButton.Variant.GHOST)
                .selected(activeTab == TAB_COLORS)
                .icon(ModernIcons.Icon.PALETTE, 9));

        addRenderableWidget(new ModernButton(leftX + tabW + gap, tabY, tabW, 22,
                Component.translatable("gui.cinemamod.ui.tab.style"),
                b -> {
                    activeTab = TAB_STYLE;
                    rebuildWidgets();
                })
                .variant(activeTab == TAB_STYLE ? ModernButton.Variant.SURFACE : ModernButton.Variant.GHOST)
                .selected(activeTab == TAB_STYLE)
                .icon(ModernIcons.Icon.GEAR, 9));

        int bodyY = tabY + 30;
        if (activeTab == TAB_COLORS) {
            buildColorsTab(font, s, leftX, bodyY, fullW, gap);
        } else {
            buildStyleTab(font, s, leftX, bodyY, fullW, gap);
        }

        // Bottom footer bar
        int footY = panelY + panelH - 30;
        int resetW = 130;
        int doneW = 110;
        addRenderableWidget(new ModernButton(leftX, footY, resetW, 22,
                Component.translatable("gui.cinemamod.ui.reset"),
                b -> {
                    s.applyUiThemePreset("teto");
                    s.setUiFontStyle("modern");
                    s.setUiFontScale(1.0f);
                    s.setUiCornerRadius(8);
                    s.setUiTextMode("auto");
                    s.setUiScaleWidth(1.0f);
                    s.setUiAccentBar(true);
                    s.setUiShowNowPlaying(true);
                    s.setUiCompactMode(false);
                    s.setUiOffsetX(0);
                    s.setUiOffsetY(0);
                    s.saveAsync();
                    rebuildWidgets();
                })
                .variant(ModernButton.Variant.DANGER));

        addRenderableWidget(new ModernButton(panelX + panelW - pad - doneW, footY, doneW, 22,
                Component.translatable("gui.cinemamod.close"),
                b -> onClose())
                .variant(ModernButton.Variant.ACCENT)
                .bold(true));
    }

    private void buildColorsTab(Font font, VideoSettings s, int leftX, int y, int fullW, int gap) {
        // 8 Preset Swatch Pills (4 x 2 grid)
        int cols = 4;
        int cellW = (fullW - gap * (cols - 1)) / cols;
        int cellH = 20;
        for (int i = 0; i < PRESET_KEYS.length; i++) {
            String key = PRESET_KEYS[i];
            int col = i % cols;
            int row = i / cols;
            int bx = leftX + col * (cellW + gap);
            int by = y + row * (cellH + 4);
            boolean isActive = key.equalsIgnoreCase(s.getUiTheme());
            addRenderableWidget(new ModernButton(bx, by, cellW, cellH,
                    Component.translatable("gui.cinemamod.ui.preset." + key),
                    b -> {
                        s.applyUiThemePreset(key);
                        s.saveAsync();
                        rebuildWidgets();
                    })
                    .swatch(VideoSettings.presetBgColor(key), VideoSettings.presetAccentColor(key))
                    .selected(isActive));
        }
        y += (cellH + 4) * 2 + 6;

        // Target selector row: [강조색] [배경색] [글자색] + [글자: 자동/직접]
        int tBtnW = (fullW - gap * 3) / 4;
        addRenderableWidget(new ModernButton(leftX, y, tBtnW, 20,
                Component.translatable("gui.cinemamod.ui.target.accent"),
                b -> {
                    colorTarget = TARGET_ACCENT;
                    rebuildWidgets();
                }).selected(colorTarget == TARGET_ACCENT));
        addRenderableWidget(new ModernButton(leftX + (tBtnW + gap), y, tBtnW, 20,
                Component.translatable("gui.cinemamod.ui.target.bg"),
                b -> {
                    colorTarget = TARGET_BG;
                    rebuildWidgets();
                }).selected(colorTarget == TARGET_BG));
        addRenderableWidget(new ModernButton(leftX + (tBtnW + gap) * 2, y, tBtnW, 20,
                Component.translatable("gui.cinemamod.ui.target.text"),
                b -> {
                    colorTarget = TARGET_TEXT;
                    s.setUiTextMode("custom");
                    s.saveAsync();
                    rebuildWidgets();
                }).selected(colorTarget == TARGET_TEXT));
        boolean autoText = "auto".equals(s.getUiTextMode());
        addRenderableWidget(new ModernButton(leftX + (tBtnW + gap) * 3, y, tBtnW, 20,
                Component.translatable(autoText ? "gui.cinemamod.ui.textmode.auto" : "gui.cinemamod.ui.textmode.custom"),
                b -> {
                    s.setUiTextMode(autoText ? "custom" : "auto");
                    s.saveAsync();
                    rebuildWidgets();
                })
                .variant(ModernButton.Variant.SURFACE)
                .icon(autoText ? ModernIcons.Icon.CHECK : ModernIcons.Icon.PALETTE, 8)
                .selected(autoText));
        y += 26;

        // RGB Sliders for currently selected target
        int rgb = currentTargetRgb(s);
        int sliderH = 26;
        int sliderW = (fullW - gap * 2) / 3;

        rSlider = addRenderableWidget(new ModernSlider(
                leftX, y, sliderW, sliderH,
                Component.translatable("gui.cinemamod.ui.channel.r"),
                ((rgb >> 16) & 0xFF) / 255.0,
                v -> String.valueOf(Math.round(v * 255)),
                v -> updateTargetChannel(s, 16, (int) Math.round(v * 255))
        ).trackColor(0xFFEF4444).onRelease(s::saveAsync));

        gSlider = addRenderableWidget(new ModernSlider(
                leftX + sliderW + gap, y, sliderW, sliderH,
                Component.translatable("gui.cinemamod.ui.channel.g"),
                ((rgb >> 8) & 0xFF) / 255.0,
                v -> String.valueOf(Math.round(v * 255)),
                v -> updateTargetChannel(s, 8, (int) Math.round(v * 255))
        ).trackColor(0xFF10B981).onRelease(s::saveAsync));

        bSlider = addRenderableWidget(new ModernSlider(
                leftX + (sliderW + gap) * 2, y, sliderW, sliderH,
                Component.translatable("gui.cinemamod.ui.channel.b"),
                (rgb & 0xFF) / 255.0,
                v -> String.valueOf(Math.round(v * 255)),
                v -> updateTargetChannel(s, 0, (int) Math.round(v * 255))
        ).trackColor(0xFF3B82F6).onRelease(s::saveAsync));
        y += sliderH + 8;

        // Bottom color row: Opacity slider + HEX input box
        int hexW = 104;
        int opW = fullW - hexW - gap;
        double alphaNorm = (s.getUiPanelAlpha() - 0.25f) / 0.75f;
        addRenderableWidget(new ModernSlider(
                leftX, y, opW, 26,
                Component.translatable("gui.cinemamod.ui.opacity_label"),
                alphaNorm,
                v -> Math.round((0.25f + (float) v * 0.75f) * 100f) + "%",
                v -> s.setUiPanelAlpha(0.25f + (float) v * 0.75f)
        ).onRelease(s::saveAsync));

        hexField = new ModernTextField(font, leftX + opW + gap, y + 3, hexW, 20, Component.literal("#RRGGBB"));
        hexField.setMaxLength(7);
        updatingHexInternally = true;
        hexField.setValue(String.format("#%06X", rgb));
        updatingHexInternally = false;
        hexField.setResponder(raw -> {
            if (updatingHexInternally) return;
            String clean = raw.trim().replace("#", "");
            if (clean.length() == 6) {
                try {
                    int parsed = Integer.parseInt(clean, 16) & 0xFFFFFF;
                    applyTargetRgb(s, parsed);
                    if (rSlider != null) rSlider.setNormalizedValue(((parsed >> 16) & 0xFF) / 255.0);
                    if (gSlider != null) gSlider.setNormalizedValue(((parsed >> 8) & 0xFF) / 255.0);
                    if (bSlider != null) bSlider.setNormalizedValue((parsed & 0xFF) / 255.0);
                    s.saveAsync();
                } catch (NumberFormatException ignored) {
                }
            }
        });
        addRenderableWidget(hexField);
    }

    private void buildStyleTab(Font font, VideoSettings s, int leftX, int y, int fullW, int gap) {
        int halfW = (fullW - gap) / 2;

        // Font selector button (full width with badge)
        addRenderableWidget(new ModernButton(leftX, y, fullW, 24,
                Component.translatable("gui.cinemamod.ui.font_label"),
                b -> {
                    s.setNextUiFontStyle();
                    s.saveAsync();
                    rebuildWidgets();
                })
                .badge(fontStyleLabel(s.getUiFontStyle()))
                .bold(true));
        y += 30;

        // Font scale slider (75% ~ 200%, 5% step)
        double fontScaleNorm = (s.getUiFontScale() - 0.75f) / 1.25f;
        addRenderableWidget(new ModernSlider(
                leftX, y, fullW, 26,
                Component.translatable("gui.cinemamod.ui.font_scale_label"),
                fontScaleNorm,
                v -> Math.round((0.75f + (float) v * 1.25f) * 20f) * 5 + "%",
                v -> s.setUiFontScale(Math.round((0.75f + (float) v * 1.25f) * 20f) / 20f)
        ).onRelease(s::saveAsync));
        y += 32;

        // Corner radius & Width scale sliders (VideoSettings bounds)
        int minRadius = VideoSettings.MIN_CORNER_RADIUS;
        int maxRadius = VideoSettings.MAX_CORNER_RADIUS;
        double radiusSpan = Math.max(1.0, maxRadius - minRadius);
        addRenderableWidget(new ModernSlider(
                leftX, y, halfW, 26,
                Component.translatable("gui.cinemamod.ui.corner_radius"),
                (s.getUiCornerRadius() - minRadius) / radiusSpan,
                v -> Math.round(minRadius + v * radiusSpan) + "px",
                v -> s.setUiCornerRadius((int) Math.round(minRadius + v * radiusSpan))
        ).onRelease(s::saveAsync));

        float minScale = VideoSettings.MIN_SCALE_WIDTH;
        float maxScale = VideoSettings.MAX_SCALE_WIDTH;
        float scaleSpan = Math.max(0.01f, maxScale - minScale);
        double scaleNorm = (s.getUiScaleWidth() - minScale) / scaleSpan;
        addRenderableWidget(new ModernSlider(
                leftX + halfW + gap, y, halfW, 26,
                Component.translatable("gui.cinemamod.ui.scale_width"),
                scaleNorm,
                v -> Math.round((minScale + (float) v * scaleSpan) * 100f) + "%",
                v -> s.setUiScaleWidth(minScale + (float) v * scaleSpan)
        ).onRelease(s::saveAsync));
        y += 32;

        // Layout toggles
        addRenderableWidget(new ModernToggle(leftX, y, halfW, 20,
                Component.translatable("gui.cinemamod.ui.show_now_playing"),
                s.isUiShowNowPlaying(),
                val -> {
                    s.setUiShowNowPlaying(val);
                    s.saveAsync();
                }));

        addRenderableWidget(new ModernToggle(leftX + halfW + gap, y, halfW, 20,
                Component.translatable("gui.cinemamod.ui.compact_mode"),
                s.isUiCompactMode(),
                val -> {
                    s.setUiCompactMode(val);
                    s.saveAsync();
                }));
        y += 25;

        addRenderableWidget(new ModernToggle(leftX, y, halfW, 20,
                Component.translatable("gui.cinemamod.ui.accent_bar"),
                s.isUiAccentBar(),
                val -> {
                    s.setUiAccentBar(val);
                    s.saveAsync();
                }));

        addRenderableWidget(new ModernButton(leftX + halfW + gap, y, halfW, 20,
                Component.translatable("gui.cinemamod.ui.reset_position"),
                b -> {
                    s.setUiOffsetX(0);
                    s.setUiOffsetY(0);
                    s.saveAsync();
                }).variant(ModernButton.Variant.SURFACE));
    }

    private static String fontStyleLabel(String style) {
        return Component.translatable("gui.cinemamod.ui.font." + style).getString();
    }

    private int currentTargetRgb(VideoSettings s) {
        return switch (colorTarget) {
            case TARGET_BG -> s.getUiPanelBgColor();
            case TARGET_TEXT -> "custom".equals(s.getUiTextMode()) ? s.getUiTextColor() : (UiTheme.textPrimary() & 0xFFFFFF);
            default -> s.getUiAccentColor();
        };
    }

    private void applyTargetRgb(VideoSettings s, int rgb) {
        if (colorTarget == TARGET_BG) {
            s.setUiTheme("custom");
            s.setUiPanelBgColor(rgb);
        } else if (colorTarget == TARGET_TEXT) {
            s.setUiTextMode("custom");
            s.setUiTextColor(rgb);
        } else {
            s.setUiTheme("custom");
            s.setUiAccentColor(rgb);
        }
    }

    private void updateTargetChannel(VideoSettings s, int shift, int val) {
        int clamped = Math.max(0, Math.min(255, val));
        int mask = ~(0xFF << shift) & 0xFFFFFF;
        int next = (currentTargetRgb(s) & mask) | (clamped << shift);
        applyTargetRgb(s, next);
        if (hexField != null && !hexField.isFocused()) {
            updatingHexInternally = true;
            hexField.setValue(String.format("#%06X", next));
            updatingHexInternally = false;
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(g, mouseX, mouseY, partialTick);
        UiTheme.drawGlassPanel(g, panelX, panelY, panelW, panelH);
        UiTheme.drawHeaderStrip(g, panelX, panelY, panelW, headerH);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        Font font = Minecraft.getInstance().font;

        // Header title
        UiTheme.drawRoundedRect(g, panelX + 12, panelY + 11, 7, 7, 3, UiTheme.accent());
        UiTheme.drawBoldText(g, font, this.title, panelX + 24, panelY + UiTheme.textOffsetY(headerH), UiTheme.textPrimary());

        // Live preview card
        int px = panelX + 12;
        int pw = panelW - 24;
        int ph = 58;
        int r = UiTheme.cornerRadius();
        UiTheme.drawRoundedBox(g, px, previewY, pw, ph, r, UiTheme.cardBg(), UiTheme.subtleBorder());
        UiTheme.drawRoundedRect(g, px + 2, previewY + Math.max(4, r), 3, Math.max(10, ph - Math.max(8, r * 2)), 1, UiTheme.accent());

        // Fake thumbnail swatch inside preview
        int thumbW = 68;
        int thumbH = 38;
        int tx = px + 11;
        int ty = previewY + 10;
        UiTheme.drawRoundedBox(g, tx, ty, thumbW, thumbH, Math.min(r, 6),
                UiTheme.withAlpha(UiTheme.accentRgb(), 0.25f), UiTheme.withAlpha(UiTheme.accentRgb(), 0.45f));
        ModernIcons.draw(g, ModernIcons.Icon.PLAY, tx + thumbW / 2 - 5, ty + thumbH / 2 - 5, 11, UiTheme.accentStrong());

        int cx = tx + thumbW + 10;
        int cw = pw - (cx - px) - 12;
        String modeTag = UiTheme.isLightBackground()
                ? Component.translatable("gui.cinemamod.ui.preview_light").getString()
                : Component.translatable("gui.cinemamod.ui.preview_dark").getString();
        int tagW = UiTheme.width(font, modeTag) + 10;
        UiTheme.drawPill(g, cx, previewY + 9, tagW, 13, UiTheme.accentSoft(), UiTheme.withAlpha(UiTheme.accentRgb(), 0.4f));
        UiTheme.drawCenteredText(g, font, modeTag, cx + tagW / 2, previewY + 9 + UiTheme.textOffsetY(13), UiTheme.accentStrong());

        UiTheme.drawBoldText(g, font,
                UiTheme.trim(font, Component.translatable("gui.cinemamod.ui.preview_title").getString(), Math.max(40, cw - 72)),
                cx, previewY + 25, UiTheme.textPrimary());
        UiTheme.drawText(g, font,
                UiTheme.trim(font, Component.translatable("gui.cinemamod.ui.preview_sub").getString(), Math.max(40, cw - 72)),
                cx, previewY + 37, UiTheme.textMuted());

        // Fake seek bar
        int barW = Math.max(60, cw - 76);
        UiTheme.drawRoundedRect(g, cx, previewY + ph - 9, barW, 4, 2, UiTheme.progressTrack());
        UiTheme.drawRoundedRect(g, cx, previewY + ph - 9, Math.round(barW * 0.62f), 4, 2, UiTheme.accent());

        // Fake accent pill button on right of preview
        int demoBtnW = 58;
        int demoBtnH = 20;
        int dbx = px + pw - demoBtnW - 10;
        int dby = previewY + (ph - demoBtnH) / 2;
        UiTheme.drawRoundedBox(g, dbx, dby, demoBtnW, demoBtnH, Math.min(r, 7), UiTheme.accent(),
                UiTheme.withAlpha(UiTheme.isLightColor(UiTheme.accentRgb()) ? 0x000000 : 0xFFFFFF, 0.2f));
        UiTheme.drawCenteredBoldText(g, font,
                Component.translatable("gui.cinemamod.ui.preview_btn").getString(),
                dbx + demoBtnW / 2, dby + UiTheme.textOffsetY(demoBtnH), UiTheme.textOnAccent());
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
