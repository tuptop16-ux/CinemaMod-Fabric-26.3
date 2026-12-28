package com.cinemamod.fabric.gui;

import com.cinemamod.fabric.CinemaMod;
import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.VideoSettings;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

/**
 * Modern glassmorphism UI theme engine with:
 * - Bundled Pretendard TrueType font support (medium / semibold / large / vanilla fallback)
 * - Automatic perceptual luminance contrast (works cleanly on both dark and light themes)
 * - True rounded rectangle / border / pill / glass panel geometry
 */
public final class UiTheme {

    public static final FontDescription.Resource FONT_MODERN =
            new FontDescription.Resource(Identifier.fromNamespaceAndPath(CinemaMod.MODID, "modern"));
    public static final FontDescription.Resource FONT_BOLD =
            new FontDescription.Resource(Identifier.fromNamespaceAndPath(CinemaMod.MODID, "modern_bold"));
    public static final FontDescription.Resource FONT_LARGE =
            new FontDescription.Resource(Identifier.fromNamespaceAndPath(CinemaMod.MODID, "modern_large"));

    private UiTheme() {}

    public static VideoSettings settings() {
        CinemaModClient client = CinemaModClient.getInstance();
        return client != null && client.getVideoSettings() != null
                ? client.getVideoSettings()
                : new VideoSettings();
    }

    // -------------------------------------------------------------------------
    // Color & luminance helpers
    // -------------------------------------------------------------------------

    public static int accentRgb() {
        return settings().getUiAccentColor();
    }

    public static int panelBgRgb() {
        return settings().getUiPanelBgColor();
    }

    public static float panelAlpha() {
        return settings().getUiPanelAlpha();
    }

    public static int cornerRadius() {
        return settings().getUiCornerRadius();
    }

    public static boolean showAccentBar() {
        return settings().isUiAccentBar();
    }

    public static double luminance(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        return 0.299 * r + 0.587 * g + 0.114 * b;
    }

    public static boolean isLightBackground() {
        return luminance(panelBgRgb()) >= 150.0;
    }

    public static boolean isLightColor(int rgb) {
        return luminance(rgb) >= 155.0;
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
        float clamped = Math.max(0f, Math.min(1f, t));
        float inv = 1f - clamped;
        int r = Math.max(0, Math.min(255, Math.round(((rgbA >> 16) & 0xFF) * inv + ((rgbB >> 16) & 0xFF) * clamped)));
        int g = Math.max(0, Math.min(255, Math.round(((rgbA >> 8) & 0xFF) * inv + ((rgbB >> 8) & 0xFF) * clamped)));
        int b = Math.max(0, Math.min(255, Math.round((rgbA & 0xFF) * inv + (rgbB & 0xFF) * clamped)));
        return (r << 16) | (g << 8) | b;
    }

    // -------------------------------------------------------------------------
    // Adaptive surface & text palette (dark glass + light frosted glass)
    // -------------------------------------------------------------------------

    public static int panelBg() {
        return withAlpha(panelBgRgb(), panelAlpha());
    }

    public static int headerBg() {
        int base = isLightBackground()
                ? mixRgb(panelBgRgb(), 0xFFFFFF, 0.24f)
                : mixRgb(panelBgRgb(), 0x000000, 0.25f);
        return withAlpha(base, Math.min(1.0f, panelAlpha() + 0.06f));
    }

    public static int cardBg() {
        int base = isLightBackground()
                ? mixRgb(panelBgRgb(), 0xFFFFFF, 0.34f)
                : mixRgb(panelBgRgb(), 0xFFFFFF, 0.06f);
        return withAlpha(base, Math.min(1.0f, Math.max(0.55f, panelAlpha() + 0.04f)));
    }

    public static int surfaceBg() {
        int base = isLightBackground()
                ? mixRgb(panelBgRgb(), 0xFFFFFF, 0.44f)
                : mixRgb(panelBgRgb(), 0xFFFFFF, 0.08f);
        return withAlpha(base, isLightBackground() ? 0.72f : 0.78f);
    }

    public static int surfaceHoverBg() {
        int base = isLightBackground()
                ? mixRgb(panelBgRgb(), 0xFFFFFF, 0.65f)
                : mixRgb(panelBgRgb(), 0xFFFFFF, 0.16f);
        return withAlpha(base, isLightBackground() ? 0.88f : 0.88f);
    }

    public static int inputBg() {
        int base = isLightBackground()
                ? mixRgb(panelBgRgb(), 0xFFFFFF, 0.60f)
                : mixRgb(panelBgRgb(), 0x000000, 0.30f);
        return withAlpha(base, isLightBackground() ? 0.82f : 0.80f);
    }

    public static int rowBg() {
        int base = isLightBackground()
                ? mixRgb(panelBgRgb(), 0xFFFFFF, 0.32f)
                : mixRgb(panelBgRgb(), 0xFFFFFF, 0.04f);
        return withAlpha(base, Math.max(0.45f, panelAlpha() - 0.08f));
    }

    public static int rowHoverBg() {
        return withAlpha(mixRgb(panelBgRgb(), accentRgb(), isLightBackground() ? 0.18f : 0.22f),
                Math.min(1.0f, Math.max(0.65f, panelAlpha())));
    }

    public static int rowOwnerBg() {
        return withAlpha(mixRgb(panelBgRgb(), accentRgb(), isLightBackground() ? 0.14f : 0.16f),
                Math.min(1.0f, Math.max(0.62f, panelAlpha() - 0.02f)));
    }

    public static int border() {
        int tint = isLightBackground()
                ? mixRgb(panelBgRgb(), 0x1A1B24, 0.26f)
                : mixRgb(panelBgRgb(), accentRgb(), 0.38f);
        return withAlpha(tint, isLightBackground() ? 0.45f : 0.62f);
    }

    public static int subtleBorder() {
        return isLightBackground()
                ? withAlpha(0x1A1B24, 0.16f)
                : withAlpha(0xFFFFFF, 0.12f);
    }

    public static int highlightEdge() {
        return isLightBackground()
                ? withAlpha(0xFFFFFF, 0.60f)
                : withAlpha(0xFFFFFF, 0.14f);
    }

    public static int accent() {
        return 0xFF000000 | accentRgb();
    }

    public static int accentHover() {
        int target = isLightColor(accentRgb()) ? 0x000000 : 0xFFFFFF;
        return 0xFF000000 | mixRgb(accentRgb(), target, 0.15f);
    }

    public static int accentStrong() {
        // Ensures accents remain clearly visible as text/indicator on light backgrounds
        if (isLightBackground() && luminance(accentRgb()) > 155.0) {
            return 0xFF000000 | scaleRgb(accentRgb(), 0.46f);
        }
        return accent();
    }

    public static int accentSoft() {
        return withAlpha(accentRgb(), isLightBackground() ? 0.28f : 0.24f);
    }

    public static int progressTrack() {
        return isLightBackground()
                ? withAlpha(0x1A1B24, 0.18f)
                : withAlpha(0xFFFFFF, 0.16f);
    }

    public static int textPrimary() {
        VideoSettings s = settings();
        if ("custom".equals(s.getUiTextMode())) {
            return 0xFF000000 | s.getUiTextColor();
        }
        return isLightBackground() ? 0xFF1A1B24 : 0xFFF5F6FA;
    }

    public static int textMuted() {
        VideoSettings s = settings();
        if ("custom".equals(s.getUiTextMode())) {
            int custom = s.getUiTextColor();
            return 0xFF000000 | mixRgb(custom, panelBgRgb(), 0.35f);
        }
        return isLightBackground() ? 0xFF4B4F5E : 0xFFA4ABBC;
    }

    public static int textOnAccent() {
        return isLightColor(accentRgb()) ? 0xFF14151D : 0xFFFFFFFF;
    }

    public static int dangerColor() {
        return isLightBackground() ? 0xFFDC2626 : 0xFFF87171;
    }

    public static int positiveColor() {
        return isLightBackground() ? 0xFF059669 : 0xFF6EE7B7;
    }

    public static int warningColor() {
        return isLightBackground() ? 0xFFD97706 : 0xFFFBBF24;
    }

    // -------------------------------------------------------------------------
    // Custom Pretendard Font helpers (ALWAYS measure styled Components!)
    // -------------------------------------------------------------------------

    public static FontDescription.Resource activeFontResource() {
        return switch (settings().getUiFontStyle()) {
            case "bold" -> FONT_BOLD;
            case "large" -> FONT_LARGE;
            case "vanilla" -> FontDescription.DEFAULT;
            default -> FONT_MODERN;
        };
    }

    public static FontDescription.Resource activeBoldFontResource() {
        return "vanilla".equals(settings().getUiFontStyle()) ? FontDescription.DEFAULT : FONT_BOLD;
    }

    public static boolean isModernFont() {
        return !"vanilla".equals(settings().getUiFontStyle());
    }

    public static boolean useTextShadow() {
        return !isLightBackground() && !isModernFont();
    }

    public static MutableComponent styled(String text) {
        if (text == null) text = "";
        FontDescription.Resource res = activeFontResource();
        if (res.equals(FontDescription.DEFAULT)) {
            return Component.literal(text);
        }
        return Component.literal(text).withStyle(Style.EMPTY.withFont(res));
    }

    public static MutableComponent styled(Component component) {
        if (component == null) return Component.empty();
        return styled(component.getString());
    }

    public static MutableComponent styledBold(String text) {
        if (text == null) text = "";
        FontDescription.Resource res = activeBoldFontResource();
        if (res.equals(FontDescription.DEFAULT)) {
            return Component.literal(text);
        }
        return Component.literal(text).withStyle(Style.EMPTY.withFont(res));
    }

    public static MutableComponent styledBold(Component component) {
        if (component == null) return Component.empty();
        return styledBold(component.getString());
    }

    public static int width(Font font, String text) {
        if (text == null || text.isEmpty()) return 0;
        return font.width(styled(text));
    }

    public static int width(Font font, Component component) {
        if (component == null) return 0;
        return font.width(styled(component));
    }

    public static int widthBold(Font font, String text) {
        if (text == null || text.isEmpty()) return 0;
        return font.width(styledBold(text));
    }

    public static String trim(Font font, String text, int maxWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 0) return "";
        if (width(font, text) <= maxWidth) return text;
        String ellipsis = "...";
        int ellW = width(font, ellipsis);
        int avail = Math.max(4, maxWidth - ellW);
        FormattedText clipped = font.substrByWidth(styled(text), avail);
        return clipped.getString() + ellipsis;
    }

    public static int textOffsetY(int boxHeight) {
        // Pretendard font sits cleanly centered with ~9px visual height inside box
        return (boxHeight - 9) / 2;
    }

    public static void drawText(GuiGraphicsExtractor g, Font font, String text, int x, int y, int color) {
        g.text(font, styled(text), x, y, color, useTextShadow());
    }

    public static void drawText(GuiGraphicsExtractor g, Font font, Component comp, int x, int y, int color) {
        g.text(font, styled(comp), x, y, color, useTextShadow());
    }

    public static void drawBoldText(GuiGraphicsExtractor g, Font font, String text, int x, int y, int color) {
        g.text(font, styledBold(text), x, y, color, useTextShadow());
    }

    public static void drawBoldText(GuiGraphicsExtractor g, Font font, Component comp, int x, int y, int color) {
        g.text(font, styledBold(comp), x, y, color, useTextShadow());
    }

    public static void drawCenteredText(GuiGraphicsExtractor g, Font font, String text, int centerX, int y, int color) {
        MutableComponent c = styled(text);
        int w = font.width(c);
        g.text(font, c, centerX - w / 2, y, color, useTextShadow());
    }

    public static void drawCenteredText(GuiGraphicsExtractor g, Font font, Component comp, int centerX, int y, int color) {
        drawCenteredText(g, font, comp.getString(), centerX, y, color);
    }

    public static void drawCenteredBoldText(GuiGraphicsExtractor g, Font font, String text, int centerX, int y, int color) {
        MutableComponent c = styledBold(text);
        int w = font.width(c);
        g.text(font, c, centerX - w / 2, y, color, useTextShadow());
    }

    // -------------------------------------------------------------------------
    // Rounded geometry & glassmorphism drawing helpers
    // -------------------------------------------------------------------------

    private static int cornerInset(int dy, int r) {
        if (r <= 0 || dy >= r) return 0;
        double d = (r - 0.5) - dy;
        double inside = Math.max(0.0, r * r - d * d);
        return Math.max(0, r - (int) Math.round(Math.sqrt(inside)));
    }

    public static void drawRoundedRect(GuiGraphicsExtractor g, int x, int y, int w, int h, int radius, int color) {
        if (w <= 0 || h <= 0 || ((color >>> 24) & 0xFF) == 0) return;
        int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        if (r == 0) {
            g.fill(x, y, x + w, y + h, color);
            return;
        }
        // Top & bottom rounded corner scanlines
        for (int i = 0; i < r; i++) {
            int inset = cornerInset(i, r);
            if (x + inset < x + w - inset) {
                g.fill(x + inset, y + i, x + w - inset, y + i + 1, color);
                g.fill(x + inset, y + h - 1 - i, x + w - inset, y + h - i, color);
            }
        }
        // Middle solid rectangle
        if (y + r < y + h - r) {
            g.fill(x, y + r, x + w, y + h - r, color);
        }
    }

    public static void drawRoundedBorder(GuiGraphicsExtractor g, int x, int y, int w, int h, int radius, int color) {
        if (w <= 1 || h <= 1 || ((color >>> 24) & 0xFF) == 0) return;
        int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
        if (r == 0) {
            g.fill(x, y, x + w, y + 1, color);
            g.fill(x, y + h - 1, x + w, y + h, color);
            g.fill(x, y + 1, x + 1, y + h - 1, color);
            g.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
            return;
        }
        int prevInset = r;
        for (int i = 0; i < r; i++) {
            int inset = cornerInset(i, r);
            int topY = y + i;
            int botY = y + h - 1 - i;
            if (i == 0) {
                // Full top & bottom straight spans
                g.fill(x + inset, topY, x + w - inset, topY + 1, color);
                g.fill(x + inset, botY, x + w - inset, botY + 1, color);
            } else {
                int spanEnd = Math.max(inset + 1, prevInset);
                // Top-left & top-right arc segments
                g.fill(x + inset, topY, x + spanEnd, topY + 1, color);
                g.fill(x + w - spanEnd, topY, x + w - inset, topY + 1, color);
                // Bottom-left & bottom-right arc segments
                g.fill(x + inset, botY, x + spanEnd, botY + 1, color);
                g.fill(x + w - spanEnd, botY, x + w - inset, botY + 1, color);
            }
            prevInset = inset;
        }
        if (y + r < y + h - r) {
            g.fill(x, y + r, x + 1, y + h - r, color);
            g.fill(x + w - 1, y + r, x + w, y + h - r, color);
        }
    }

    public static void drawRoundedBox(GuiGraphicsExtractor g, int x, int y, int w, int h, int radius, int fillColor, int borderColor) {
        drawRoundedRect(g, x, y, w, h, radius, fillColor);
        drawRoundedBorder(g, x, y, w, h, radius, borderColor);
    }

    public static void drawBorderedBox(GuiGraphicsExtractor g, int x, int y, int w, int h, int fillColor, int borderColor) {
        drawRoundedBox(g, x, y, w, h, Math.min(cornerRadius(), 6), fillColor, borderColor);
    }

    public static void drawPill(GuiGraphicsExtractor g, int x, int y, int w, int h, int fillColor, int borderColor) {
        int r = Math.min(w, h) / 2;
        drawRoundedBox(g, x, y, w, h, r, fillColor, borderColor);
    }

    public static void drawGlassPanel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        int r = cornerRadius();
        // Soft 3-layer drop shadow
        drawRoundedRect(g, x - 4, y - 1, w + 8, h + 7, r + 4, 0x16000000);
        drawRoundedRect(g, x - 2, y, w + 4, h + 4, r + 2, 0x24000000);
        drawRoundedRect(g, x - 1, y + 1, w + 2, h + 2, r + 1, 0x28000000);

        // Main translucent glass body
        drawRoundedRect(g, x, y, w, h, r, panelBg());

        // Subtle inner top sheen
        int sheenInset = Math.max(2, r);
        if (w > sheenInset * 2) {
            g.fill(x + sheenInset, y + 1, x + w - sheenInset, y + 2, highlightEdge());
        }

        // Crisp rounded border
        drawRoundedBorder(g, x, y, w, h, r, border());

        // Optional accent bar inset cleanly inside the rounded top curve
        if (showAccentBar()) {
            int inset = Math.max(2, cornerInset(1, r) + 2);
            int barW = w - inset * 2;
            if (barW > 12) {
                g.fill(x + inset, y + 1, x + inset + barW, y + 3, accent());
            }
        }
    }

    public static void drawHeaderStrip(GuiGraphicsExtractor g, int x, int y, int w, int headerH) {
        int r = cornerRadius();
        if (r == 0) {
            g.fill(x, y, x + w, y + headerH, headerBg());
            g.fill(x, y + headerH - 1, x + w, y + headerH, subtleBorder());
            return;
        }
        int rr = Math.min(r, Math.min(w, headerH) / 2);
        int bg = headerBg();
        for (int i = 0; i < rr; i++) {
            int inset = cornerInset(i, rr);
            if (x + inset + 1 < x + w - inset - 1) {
                g.fill(x + inset + 1, y + i + 1, x + w - inset - 1, y + i + 2, bg);
            }
        }
        if (rr + 1 < headerH) {
            g.fill(x + 1, y + rr + 1, x + w - 1, y + headerH, bg);
        }
        g.fill(x + 1, y + headerH - 1, x + w - 1, y + headerH, subtleBorder());
        if (showAccentBar()) {
            int inset = Math.max(2, cornerInset(1, r) + 2);
            int barW = w - inset * 2;
            if (barW > 12) {
                g.fill(x + inset, y + 1, x + inset + barW, y + 3, accent());
            }
        }
    }

    public static void drawSleekScrollbar(GuiGraphicsExtractor g, int trackX, int topY, int trackH, double scrollAmount, double maxScroll) {
        if (maxScroll <= 0 || trackH <= 12) return;
        int trackW = 4;
        drawRoundedRect(g, trackX, topY, trackW, trackH, 2, withAlpha(isLightBackground() ? 0x000000 : 0xFFFFFF, 0.08f));
        double ratio = Math.max(0.15, Math.min(1.0, (double) trackH / (trackH + maxScroll)));
        int thumbH = Math.max(18, (int) Math.round(trackH * ratio));
        double pos = Math.max(0.0, Math.min(1.0, scrollAmount / maxScroll));
        int thumbY = topY + (int) Math.round((trackH - thumbH) * pos);
        drawRoundedRect(g, trackX, thumbY, trackW, thumbH, 2, withAlpha(accentRgb(), 0.78f));
    }

}
