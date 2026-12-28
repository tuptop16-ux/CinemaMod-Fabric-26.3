package com.cinemamod.fabric.gui.modern;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Crisp geometric vector-pixel icons rendered directly via GuiGraphicsExtractor.
 * Completely avoids broken Unicode emojis / tofu boxes in Minecraft fonts.
 */
public final class ModernIcons {

    public enum Icon {
        NONE,
        PLAY,
        PAUSE,
        SKIP,
        REPLAY,
        CLOSE,
        GEAR,
        PALETTE,
        BROWSER,
        HISTORY,
        VOLUME,
        MUTE,
        SEARCH,
        CHEVRON_LEFT,
        CHEVRON_RIGHT,
        CHECK,
        PLUS,
        TRASH,
        THUMB_UP,
        THUMB_DOWN
    }

    private ModernIcons() {}

    public static void draw(GuiGraphicsExtractor g, Icon icon, int x, int y, int size, int color) {
        if (icon == null || icon == Icon.NONE || size <= 0) return;
        switch (icon) {
            case PLAY -> drawPlay(g, x, y, size, color);
            case PAUSE -> drawPause(g, x, y, size, color);
            case SKIP -> drawSkip(g, x, y, size, color);
            case REPLAY -> drawReplay(g, x, y, size, color);
            case CLOSE -> drawClose(g, x, y, size, color);
            case GEAR -> drawGear(g, x, y, size, color);
            case PALETTE -> drawPalette(g, x, y, size, color);
            case BROWSER -> drawBrowser(g, x, y, size, color);
            case HISTORY -> drawHistory(g, x, y, size, color);
            case VOLUME -> drawVolume(g, x, y, size, color);
            case MUTE -> drawMute(g, x, y, size, color);
            case SEARCH -> drawSearch(g, x, y, size, color);
            case CHEVRON_LEFT -> drawChevronLeft(g, x, y, size, color);
            case CHEVRON_RIGHT -> drawChevronRight(g, x, y, size, color);
            case CHECK -> drawCheck(g, x, y, size, color);
            case PLUS -> drawPlus(g, x, y, size, color);
            case TRASH -> drawTrash(g, x, y, size, color);
            case THUMB_UP -> drawThumbUp(g, x, y, size, color);
            case THUMB_DOWN -> drawThumbDown(g, x, y, size, color);
            default -> {}
        }
    }

    public static void drawPlay(GuiGraphicsExtractor g, int x, int y, int s, int c) {
        int h = Math.max(5, s - 2);
        int cy = y + s / 2;
        int startX = x + Math.max(1, s / 4);
        int maxW = Math.max(4, h - 1);
        for (int i = 0; i <= h / 2; i++) {
            int barW = Math.max(1, Math.round((1f - (float) i / (h / 2f + 0.5f)) * maxW));
            g.fill(startX, cy - i, startX + barW, cy - i + 1, c);
            g.fill(startX, cy + i, startX + barW, cy + i + 1, c);
        }
    }

    public static void drawPause(GuiGraphicsExtractor g, int x, int y, int s, int c) {
        int barW = Math.max(2, s / 4);
        int gap = Math.max(2, s - barW * 2 - 4);
        int lx = x + (s - (barW * 2 + gap)) / 2;
        int top = y + 1;
        int bot = y + s - 1;
        g.fill(lx, top, lx + barW, bot, c);
        g.fill(lx + barW + gap, top, lx + barW * 2 + gap, bot, c);
    }

    public static void drawSkip(GuiGraphicsExtractor g, int x, int y, int s, int c) {
        int triW = Math.max(4, s - 4);
        int cy = y + s / 2;
        int startX = x + 1;
        for (int i = 0; i <= (s - 2) / 2; i++) {
            int barW = Math.max(1, Math.round((1f - (float) i / ((s - 2) / 2f + 0.5f)) * triW));
            g.fill(startX, cy - i, startX + barW, cy - i + 1, c);
            g.fill(startX, cy + i, startX + barW, cy + i + 1, c);
        }
        g.fill(x + s - 3, y + 1, x + s - 1, y + s - 1, c);
    }

    public static void drawReplay(GuiGraphicsExtractor g, int x, int y, int s, int c) {
        // Clean open ring with arrow head at top-left
        int r = Math.max(3, s / 2 - 1);
        int cx = x + s / 2;
        int cy = y + s / 2;
        // Top arc
        g.fill(cx - r + 2, cy - r, cx + r - 1, cy - r + 1, c);
        // Right side
        g.fill(cx + r - 1, cy - r + 1, cx + r, cy + r - 1, c);
        // Bottom arc
        g.fill(cx - r + 1, cy + r - 1, cx + r - 1, cy + r, c);
        // Left lower side
        g.fill(cx - r, cy + 1, cx - r + 1, cy + r - 1, c);
        // Arrow head pointing left-down at top-left
        g.fill(cx - r + 1, cy - r - 1, cx - r + 2, cy - r + 2, c);
        g.fill(cx - r, cy - r, cx - r + 1, cy - r + 1, c);
        g.fill(cx - r + 2, cy - r - 2, cx - r + 3, cy - r - 1, c);
        g.fill(cx - r + 2, cy - r + 1, cx - r + 3, cy - r + 2, c);
    }

    public static void drawClose(GuiGraphicsExtractor g, int x, int y, int s, int c) {
        int m = Math.max(1, s / 5);
        int len = Math.max(3, s - m * 2);
        for (int i = 0; i < len; i++) {
            g.fill(x + m + i, y + m + i, x + m + i + 1, y + m + i + 1, c);
            g.fill(x + m + len - 1 - i, y + m + i, x + m + len - i, y + m + i + 1, c);
            if (s >= 9 && i + 1 < len) {
                g.fill(x + m + i + 1, y + m + i, x + m + i + 2, y + m + i + 1, c);
                g.fill(x + m + len - 2 - i, y + m + i, x + m + len - 1 - i, y + m + i + 1, c);
            }
        }
    }

    public static void drawGear(GuiGraphicsExtractor g, int x, int y, int s, int c) {
        int cx = x + s / 2;
        int cy = y + s / 2;
        // 4 cardinal teeth
        g.fill(cx - 1, y, cx + 1, y + 2, c);
        g.fill(cx - 1, y + s - 2, cx + 1, y + s, c);
        g.fill(x, cy - 1, x + 2, cy + 1, c);
        g.fill(x + s - 2, cy - 1, x + s, cy + 1, c);
        // 4 diagonal corners
        g.fill(x + 1, y + 1, x + 3, y + 3, c);
        g.fill(x + s - 3, y + 1, x + s - 1, y + 3, c);
        g.fill(x + 1, y + s - 3, x + 3, y + s - 1, c);
        g.fill(x + s - 3, y + s - 3, x + s - 1, y + s - 1, c);
        // Ring body
        g.fill(cx - 2, cy - 3, cx + 2, cy - 2, c);
        g.fill(cx - 2, cy + 2, cx + 2, cy + 3, c);
        g.fill(cx - 3, cy - 2, cx - 2, cy + 2, c);
        g.fill(cx + 2, cy - 2, cx + 3, cy + 2, c);
    }

    public static void drawPalette(GuiGraphicsExtractor g, int x, int y, int s, int c) {
        int l = x + 1;
        int t = y + 1;
        int r = x + s - 1;
        int b = y + s - 1;
        // Outer rounded frame
        g.fill(l + 1, t, r - 1, t + 1, c);
        g.fill(l + 1, b - 1, r - 1, b, c);
        g.fill(l, t + 1, l + 1, b - 1, c);
        g.fill(r - 1, t + 1, r, b - 1, c);
        // 4 paint dots inside
        int cx = x + s / 2;
        int cy = y + s / 2;
        g.fill(cx - 2, cy - 2, cx - 1, cy - 1, c);
        g.fill(cx + 1, cy - 2, cx + 2, cy - 1, c);
        g.fill(cx - 2, cy + 1, cx - 1, cy + 2, c);
        g.fill(cx + 1, cy + 1, cx + 2, cy + 2, c);
    }

    public static void drawBrowser(GuiGraphicsExtractor g, int x, int y, int s, int c) {
        int l = x;
        int t = y + 1;
        int r = x + s;
        int b = y + s - 1;
        g.fill(l + 1, t, r - 1, t + 1, c);
        g.fill(l + 1, b - 1, r - 1, b, c);
        g.fill(l, t + 1, l + 1, b - 1, c);
        g.fill(r - 1, t + 1, r, b - 1, c);
        // Title bar divider
        g.fill(l + 1, t + 2, r - 1, t + 3, c);
        // Globe cross hints
        int cx = x + s / 2;
        g.fill(cx, t + 3, cx + 1, b - 1, c);
    }

    public static void drawHistory(GuiGraphicsExtractor g, int x, int y, int s, int c) {
        int cx = x + s / 2;
        int cy = y + s / 2;
        int r = Math.max(3, s / 2 - 1);
        g.fill(cx - r + 1, cy - r, cx + r - 1, cy - r + 1, c);
        g.fill(cx - r + 1, cy + r - 1, cx + r - 1, cy + r, c);
        g.fill(cx - r, cy - r + 1, cx - r + 1, cy + r - 1, c);
        g.fill(cx + r - 1, cy - r + 1, cx + r, cy + r - 1, c);
        // Clock hands
        g.fill(cx, cy - Math.max(2, r - 1), cx + 1, cy + 1, c);
        g.fill(cx, cy, cx + Math.max(2, r - 1), cy + 1, c);
    }

    public static void drawVolume(GuiGraphicsExtractor g, int x, int y, int s, int c) {
        int cy = y + s / 2;
        // Speaker body
        g.fill(x + 1, cy - 2, x + 3, cy + 2, c);
        g.fill(x + 3, cy - 3, x + 4, cy + 3, c);
        g.fill(x + 4, cy - 4, x + 5, cy + 4, c);
        // Sound waves
        g.fill(x + 6, cy - 2, x + 7, cy + 2, c);
        if (s >= 9) {
            g.fill(x + 8, cy - 3, x + 9, cy + 3, c);
        }
    }

    public static void drawMute(GuiGraphicsExtractor g, int x, int y, int s, int c) {
        int cy = y + s / 2;
        g.fill(x + 1, cy - 2, x + 3, cy + 2, c);
        g.fill(x + 3, cy - 3, x + 4, cy + 3, c);
        g.fill(x + 4, cy - 4, x + 5, cy + 4, c);
        // X mark
        g.fill(x + 6, cy - 2, x + 7, cy - 1, c);
        g.fill(x + 8, cy - 2, x + 9, cy - 1, c);
        g.fill(x + 7, cy - 1, x + 8, cy + 1, c);
        g.fill(x + 6, cy + 1, x + 7, cy + 2, c);
        g.fill(x + 8, cy + 1, x + 9, cy + 2, c);
    }

    public static void drawSearch(GuiGraphicsExtractor g, int x, int y, int s, int c) {
        int r = Math.max(2, s / 3);
        int cx = x + r + 1;
        int cy = y + r + 1;
        g.fill(cx - r + 1, cy - r, cx + r, cy - r + 1, c);
        g.fill(cx - r + 1, cy + r, cx + r, cy + r + 1, c);
        g.fill(cx - r, cy - r + 1, cx - r + 1, cy + r, c);
        g.fill(cx + r, cy - r + 1, cx + r + 1, cy + r, c);
        // Handle
        g.fill(cx + r, cy + r, cx + r + 1, cy + r + 1, c);
        g.fill(cx + r + 1, cy + r + 1, cx + r + 2, cy + r + 2, c);
        g.fill(cx + r + 2, cy + r + 2, cx + r + 3, cy + r + 3, c);
    }

    public static void drawChevronLeft(GuiGraphicsExtractor g, int x, int y, int s, int c) {
        int cy = y + s / 2;
        int cx = x + s / 2;
        int h = Math.max(3, s / 2 - 1);
        for (int i = 0; i <= h; i++) {
            g.fill(cx - h / 2 + i, cy - i, cx - h / 2 + i + 2, cy - i + 1, c);
            g.fill(cx - h / 2 + i, cy + i, cx - h / 2 + i + 2, cy + i + 1, c);
        }
    }

    public static void drawChevronRight(GuiGraphicsExtractor g, int x, int y, int s, int c) {
        int cy = y + s / 2;
        int cx = x + s / 2;
        int h = Math.max(3, s / 2 - 1);
        for (int i = 0; i <= h; i++) {
            g.fill(cx + h / 2 - i - 1, cy - i, cx + h / 2 - i + 1, cy - i + 1, c);
            g.fill(cx + h / 2 - i - 1, cy + i, cx + h / 2 - i + 1, cy + i + 1, c);
        }
    }

    public static void drawCheck(GuiGraphicsExtractor g, int x, int y, int s, int c) {
        int cy = y + s / 2;
        g.fill(x + 1, cy, x + 2, cy + 1, c);
        g.fill(x + 2, cy + 1, x + 3, cy + 2, c);
        g.fill(x + 3, cy + 2, x + 4, cy + 3, c);
        g.fill(x + 4, cy + 1, x + 5, cy + 2, c);
        g.fill(x + 5, cy, x + 6, cy + 1, c);
        g.fill(x + 6, cy - 1, x + 7, cy, c);
        g.fill(x + 7, cy - 2, x + 8, cy - 1, c);
    }

    public static void drawPlus(GuiGraphicsExtractor g, int x, int y, int s, int c) {
        int cx = x + s / 2;
        int cy = y + s / 2;
        g.fill(cx, y + 1, cx + 1, y + s - 1, c);
        g.fill(x + 1, cy, x + s - 1, cy + 1, c);
    }

    public static void drawTrash(GuiGraphicsExtractor g, int x, int y, int s, int c) {
        int l = x + 2;
        int r = x + s - 2;
        // Lid handle & lid
        g.fill(x + s / 2 - 1, y + 1, x + s / 2 + 1, y + 2, c);
        g.fill(l - 1, y + 2, r + 1, y + 3, c);
        // Body outline
        g.fill(l, y + 4, l + 1, y + s - 1, c);
        g.fill(r - 1, y + 4, r, y + s - 1, c);
        g.fill(l, y + s - 2, r, y + s - 1, c);
        // Center slat
        g.fill(x + s / 2, y + 4, x + s / 2 + 1, y + s - 3, c);
    }

    public static void drawThumbUp(GuiGraphicsExtractor g, int x, int y, int s, int c) {
        int cy = y + s / 2;
        int cx = x + s / 2;
        g.fill(cx, y + 1, cx + 1, y + 2, c);
        g.fill(cx - 1, y + 2, cx + 2, y + 3, c);
        g.fill(cx - 2, y + 3, cx + 3, y + 4, c);
        g.fill(cx - 3, y + 4, cx + 4, y + 5, c);
        g.fill(cx - 1, y + 5, cx + 2, y + s - 1, c);
        if (cy < y) g.fill(x, y, x, y, c);
    }

    public static void drawThumbDown(GuiGraphicsExtractor g, int x, int y, int s, int c) {
        int cx = x + s / 2;
        g.fill(cx - 1, y + 1, cx + 2, y + s - 5, c);
        g.fill(cx - 3, y + s - 5, cx + 4, y + s - 4, c);
        g.fill(cx - 2, y + s - 4, cx + 3, y + s - 3, c);
        g.fill(cx - 1, y + s - 3, cx + 2, y + s - 2, c);
        g.fill(cx, y + s - 2, cx + 1, y + s - 1, c);
    }

}
