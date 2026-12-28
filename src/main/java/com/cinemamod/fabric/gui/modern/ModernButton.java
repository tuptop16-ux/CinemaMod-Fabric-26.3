package com.cinemamod.fabric.gui.modern;

import com.cinemamod.fabric.gui.UiTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/**
 * Sleek rounded button widget with smooth hover transitions, vector icons,
 * adaptive dark/light contrast, optional right-aligned value badge, and Pretendard typography.
 */
public class ModernButton extends AbstractWidget {

    public enum Variant {
        SURFACE,
        GHOST,
        ACCENT,
        DANGER
    }

    private final Consumer<ModernButton> onPress;
    private Variant variant = Variant.SURFACE;
    private ModernIcons.Icon icon = ModernIcons.Icon.NONE;
    private int iconSize = 9;
    @Nullable
    private String badgeText;
    @Nullable
    private Integer swatchBg;
    @Nullable
    private Integer swatchAccent;
    private boolean selected;
    private boolean boldText;
    private float hoverAnim;
    private int customRadius = -1;

    public ModernButton(int x, int y, int width, int height, Component message, Consumer<ModernButton> onPress) {
        super(x, y, width, height, message);
        this.onPress = onPress;
    }

    public ModernButton variant(Variant variant) {
        this.variant = variant != null ? variant : Variant.SURFACE;
        return this;
    }

    public ModernButton icon(ModernIcons.Icon icon) {
        this.icon = icon != null ? icon : ModernIcons.Icon.NONE;
        return this;
    }

    public ModernButton icon(ModernIcons.Icon icon, int size) {
        this.icon = icon != null ? icon : ModernIcons.Icon.NONE;
        this.iconSize = size;
        return this;
    }

    public ModernButton badge(@Nullable String badgeText) {
        this.badgeText = badgeText;
        return this;
    }

    public ModernButton swatch(int bgRgb, int accentRgb) {
        this.swatchBg = bgRgb & 0xFFFFFF;
        this.swatchAccent = accentRgb & 0xFFFFFF;
        return this;
    }

    public ModernButton selected(boolean selected) {
        this.selected = selected;
        return this;
    }

    public ModernButton bold(boolean bold) {
        this.boldText = bold;
        return this;
    }

    public ModernButton radius(int radius) {
        this.customRadius = radius;
        return this;
    }

    public ModernButton tooltip(Component tooltip) {
        setTooltip(Tooltip.create(tooltip));
        return this;
    }

    public void setBadgeText(@Nullable String badgeText) {
        this.badgeText = badgeText;
    }

    public void setIcon(ModernIcons.Icon icon) {
        this.icon = icon != null ? icon : ModernIcons.Icon.NONE;
    }

    public void setSelected(boolean selected) {
        this.selected = selected;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        float target = (this.active && this.isHoveredOrFocused()) ? 1f : 0f;
        hoverAnim += (target - hoverAnim) * 0.28f;
        if (Math.abs(target - hoverAnim) < 0.01f) hoverAnim = target;

        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();
        int r = customRadius >= 0 ? customRadius : Math.min(UiTheme.cornerRadius(), Math.max(3, h / 2 - 2));

        int bg;
        int border;
        int fg;

        if (!this.active) {
            bg = UiTheme.withAlpha(UiTheme.isLightBackground() ? 0x000000 : 0xFFFFFF, 0.05f);
            border = UiTheme.withAlpha(UiTheme.isLightBackground() ? 0x1A1B24 : 0xFFFFFF, 0.08f);
            fg = UiTheme.withAlpha(UiTheme.textMuted(), 0.68f);
        } else {
            switch (variant) {
                case ACCENT -> {
                    bg = mixArgb(UiTheme.accent(), UiTheme.accentHover(), hoverAnim);
                    border = UiTheme.withAlpha(UiTheme.isLightColor(UiTheme.accentRgb()) ? 0x000000 : 0xFFFFFF,
                            0.18f + 0.14f * hoverAnim);
                    fg = UiTheme.textOnAccent();
                }
                case DANGER -> {
                    int base = UiTheme.withAlpha(0xEF4444, 0.10f);
                    int hov = UiTheme.withAlpha(0xEF4444, 0.24f);
                    bg = mixArgb(base, hov, hoverAnim);
                    border = UiTheme.withAlpha(0xEF4444, 0.35f + 0.35f * hoverAnim);
                    fg = UiTheme.dangerColor();
                }
                case GHOST -> {
                    int base = selected ? UiTheme.accentSoft() : 0x00000000;
                    int hov = selected ? UiTheme.withAlpha(UiTheme.accentRgb(), 0.34f)
                            : UiTheme.withAlpha(UiTheme.isLightBackground() ? 0x000000 : 0xFFFFFF, 0.09f);
                    bg = mixArgb(base, hov, hoverAnim);
                    border = selected ? UiTheme.withAlpha(UiTheme.accentRgb(), 0.72f)
                            : UiTheme.withAlpha(UiTheme.isLightBackground() ? 0x000000 : 0xFFFFFF, 0.18f * hoverAnim);
                    fg = selected ? UiTheme.accentStrong() : mixArgb(UiTheme.textMuted(), UiTheme.textPrimary(), hoverAnim);
                }
                default -> { // SURFACE
                    int base = selected ? UiTheme.withAlpha(UiTheme.accentRgb(), 0.22f) : UiTheme.surfaceBg();
                    int hov = selected ? UiTheme.withAlpha(UiTheme.accentRgb(), 0.32f) : UiTheme.surfaceHoverBg();
                    bg = mixArgb(base, hov, hoverAnim);
                    border = selected ? UiTheme.accent()
                            : mixArgb(UiTheme.subtleBorder(), UiTheme.withAlpha(UiTheme.accentRgb(), 0.65f), hoverAnim);
                    fg = UiTheme.textPrimary();
                }
            }
        }

        if (((bg >>> 24) & 0xFF) > 0) {
            UiTheme.drawRoundedRect(g, x, y, w, h, r, bg);
        }
        if (((border >>> 24) & 0xFF) > 0) {
            UiTheme.drawRoundedBorder(g, x, y, w, h, r, border);
        }

        Font font = Minecraft.getInstance().font;
        String label = getMessage().getString();
        boolean hasIcon = icon != ModernIcons.Icon.NONE;
        boolean hasLabel = !label.isEmpty();
        boolean hasBadge = badgeText != null && !badgeText.isEmpty();
        boolean hasSwatch = swatchBg != null && swatchAccent != null;
        int textY = y + UiTheme.textOffsetY(h);

        if (hasSwatch) {
            // Preset swatch pill: dual color circle on left + label
            int dotX = x + 7;
            int dotY = y + (h - 10) / 2;
            UiTheme.drawRoundedBox(g, dotX, dotY, 10, 10, 5, 0xFF000000 | swatchBg, UiTheme.subtleBorder());
            UiTheme.drawRoundedRect(g, dotX + 4, dotY + 2, 5, 6, 2, 0xFF000000 | swatchAccent);
            String clipped = UiTheme.trim(font, label, w - 24);
            UiTheme.drawText(g, font, clipped, dotX + 14, textY, fg);
        } else if (hasBadge) {
            // Left icon + left label + right-aligned muted/accent badge pill
            int lx = x + 8;
            if (hasIcon) {
                ModernIcons.draw(g, icon, lx, y + (h - iconSize) / 2, iconSize, fg);
                lx += iconSize + 5;
            }
            int badgeW = UiTheme.width(font, badgeText) + 10;
            int badgeH = Math.min(h - 6, 13);
            int bx = x + w - badgeW - 5;
            int by = y + (h - badgeH) / 2;
            UiTheme.drawPill(g, bx, by, badgeW, badgeH,
                    UiTheme.accentSoft(), UiTheme.withAlpha(UiTheme.accentRgb(), 0.45f));
            UiTheme.drawCenteredText(g, font, badgeText, bx + badgeW / 2, by + UiTheme.textOffsetY(badgeH),
                    UiTheme.accentStrong());
            int avail = Math.max(10, bx - lx - 4);
            String clipped = UiTheme.trim(font, label, avail);
            UiTheme.drawText(g, font, clipped, lx, textY, fg);
        } else if (hasIcon && hasLabel) {
            int labelW = boldText ? UiTheme.widthBold(font, label) : UiTheme.width(font, label);
            int totalW = iconSize + 4 + labelW;
            if (totalW > w - 8) {
                int lx = x + 5;
                ModernIcons.draw(g, icon, lx, y + (h - iconSize) / 2, iconSize, fg);
                String clipped = UiTheme.trim(font, label, Math.max(8, w - lx - iconSize - 8 + x));
                if (boldText) UiTheme.drawBoldText(g, font, clipped, lx + iconSize + 3, textY, fg);
                else UiTheme.drawText(g, font, clipped, lx + iconSize + 3, textY, fg);
            } else {
                int sx = x + (w - totalW) / 2;
                ModernIcons.draw(g, icon, sx, y + (h - iconSize) / 2, iconSize, fg);
                if (boldText) UiTheme.drawBoldText(g, font, label, sx + iconSize + 4, textY, fg);
                else UiTheme.drawText(g, font, label, sx + iconSize + 4, textY, fg);
            }
        } else if (hasIcon) {
            ModernIcons.draw(g, icon, x + (w - iconSize) / 2, y + (h - iconSize) / 2, iconSize, fg);
        } else if (hasLabel) {
            String clipped = UiTheme.trim(font, label, w - 8);
            if (boldText) UiTheme.drawCenteredBoldText(g, font, clipped, x + w / 2, textY, fg);
            else UiTheme.drawCenteredText(g, font, clipped, x + w / 2, textY, fg);
        }

        handleCursor(g);
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        if (this.active && onPress != null) {
            onPress.accept(this);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narrationElementOutput) {
        defaultButtonNarrationText(narrationElementOutput);
    }

    private static int mixArgb(int c1, int c2, float t) {
        float k = Math.max(0f, Math.min(1f, t));
        float inv = 1f - k;
        int a = Math.round(((c1 >>> 24) & 0xFF) * inv + ((c2 >>> 24) & 0xFF) * k);
        int r = Math.round(((c1 >> 16) & 0xFF) * inv + ((c2 >> 16) & 0xFF) * k);
        int g = Math.round(((c1 >> 8) & 0xFF) * inv + ((c2 >> 8) & 0xFF) * k);
        int b = Math.round((c1 & 0xFF) * inv + (c2 & 0xFF) * k);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

}
