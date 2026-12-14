package com.cinemamod.fabric.gui;

import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.VideoSettings;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Dynamic customizable UI palette driven by VideoSettings (preset or free RGB sliders + opacity).
 */
public final class UiTheme {

    private UiTheme() {}

    private static VideoSettings settings() {
        CinemaModClient client = CinemaModClient.getInstance();
        return client != null && client.getVideoSettings() != null
                ? client.getVideoSettings()
                : new VideoSettings();
    }

    public static int accentRgb() {
        return settings().getUiAccentColor();
    }

    public static int panelBgRgb() {
        return settings().getUiPanelBgColor();
    }

    public static float panelAlpha() {
        return settings().getUiPanelAlpha();
    }

    public static int withAlpha(int rgb, float alpha) {
        int a = Math.max(0, Math.min(255, Math.round(alpha * 255f)));
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    public static int scaleRgb(int rgb, float factor) {
        int r = Math.max(0, Math.min(255, Math.round(((rgb >> 16) & 0xFF) * factor)));
        int g = Math.max(0, Math.min(255, Math.round(((rgb >> 8) & 0xFF) * factor)));
        int b = Math.max(0, Math.min(255, Math.round((rgb & 0xFF) * factor)));
        return (r << 16) | (g << 8) | b;
    }

    public static int mixRgb(int rgbA, int rgbB, float t) {
        float inv = 1f - t;
        int r = Math.max(0, Math.min(255, Math.round(((rgbA >> 16) & 0xFF) * inv + ((rgbB >> 16) & 0xFF) * t)));
        int g = Math.max(0, Math.min(255, Math.round(((rgbA >> 8) & 0xFF) * inv + ((rgbB >> 8) & 0xFF) * t)));
        int b = Math.max(0, Math.min(255, Math.round((rgbA & 0xFF) * inv + (rgbB & 0xFF) * t)));
        return (r << 16) | (g << 8) | b;
    }

    public static int panelBg() {
        return withAlpha(panelBgRgb(), panelAlpha());
    }

    public static int headerBg() {
        return withAlpha(scaleRgb(panelBgRgb(), 0.78f), Math.min(1.0f, panelAlpha() + 0.05f));
    }

    public static int cardBg() {
        return withAlpha(mixRgb(panelBgRgb(), 0xFFFFFF, 0.06f), Math.min(1.0f, panelAlpha() + 0.02f));
    }

    public static int rowBg() {
        return withAlpha(mixRgb(panelBgRgb(), 0xFFFFFF, 0.05f), Math.max(0.55f, panelAlpha() - 0.06f));
    }

    public static int rowHoverBg() {
        return withAlpha(mixRgb(panelBgRgb(), accentRgb(), 0.20f), Math.min(1.0f, panelAlpha()));
    }

    public static int rowOwnerBg() {
        return withAlpha(mixRgb(panelBgRgb(), accentRgb(), 0.14f), Math.min(1.0f, panelAlpha()));
    }

    public static int border() {
        return withAlpha(mixRgb(panelBgRgb(), accentRgb(), 0.45f), 0.75f);
    }

    public static int subtleBorder() {
        return withAlpha(mixRgb(panelBgRgb(), 0xFFFFFF, 0.18f), 0.55f);
    }

    public static int accent() {
        return 0xFF000000 | accentRgb();
    }

    public static int accentSoft() {
        return withAlpha(accentRgb(), 0.25f);
    }

    public static int progressTrack() {
        return withAlpha(mixRgb(panelBgRgb(), 0xFFFFFF, 0.15f), 0.85f);
    }

    public static int textPrimary() {
        return 0xFFF4F4F6;
    }

    public static int textMuted() {
        return 0xFFAAB0BC;
    }

    public static void drawBorderedBox(GuiGraphicsExtractor g, int x, int y, int w, int h, int fillColor, int borderColor) {
        g.fill(x, y, x + w, y + h, fillColor);
        g.fill(x, y, x + w, y + 1, borderColor);
        g.fill(x, y + h - 1, x + w, y + h, borderColor);
        g.fill(x, y, x + 1, y + h, borderColor);
        g.fill(x + w - 1, y, x + w, y + h, borderColor);
    }

}
