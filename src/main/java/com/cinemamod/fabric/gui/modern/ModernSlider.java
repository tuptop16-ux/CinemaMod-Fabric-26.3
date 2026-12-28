package com.cinemamod.fabric.gui.modern;

import com.cinemamod.fabric.gui.UiTheme;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

/**
 * Sleek rounded card slider with label on top-left, formatted value on top-right,
 * thin rounded track with accent (or custom RGB tint), and animated circular handle.
 */
public class ModernSlider extends AbstractWidget {

    private double value;
    private boolean dragging;
    private float hoverAnim;
    private final DoubleFunction<String> formatter;
    private final DoubleConsumer onChange;
    @Nullable
    private Runnable onReleaseCallback;
    @Nullable
    private Integer trackColorOverride;
    private ModernIcons.Icon icon = ModernIcons.Icon.NONE;
    private boolean compactInline;

    public ModernSlider(
            int x, int y, int width, int height,
            Component label,
            double initialNormalizedValue,
            DoubleFunction<String> formatter,
            DoubleConsumer onChange
    ) {
        super(x, y, width, height, label);
        this.value = clamp01(initialNormalizedValue);
        this.formatter = formatter;
        this.onChange = onChange;
    }

    public ModernSlider onRelease(Runnable cb) {
        this.onReleaseCallback = cb;
        return this;
    }

    public ModernSlider trackColor(int argb) {
        this.trackColorOverride = argb;
        return this;
    }

    public ModernSlider icon(ModernIcons.Icon icon) {
        this.icon = icon != null ? icon : ModernIcons.Icon.NONE;
        return this;
    }

    public ModernSlider inline() {
        this.compactInline = true;
        return this;
    }

    public double getNormalizedValue() {
        return value;
    }

    public void setNormalizedValue(double normalized) {
        this.value = clamp01(normalized);
    }

    private static double clamp01(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }

    private void updateFromMouseX(double mouseX) {
        int trackX = getTrackX();
        int trackW = getTrackW();
        if (trackW <= 0) return;
        double next = clamp01((mouseX - trackX) / (double) trackW);
        if (next != this.value) {
            this.value = next;
            if (onChange != null) {
                onChange.accept(this.value);
            }
        }
    }

    private int getTrackX() {
        if (compactInline) {
            return getX() + (icon != ModernIcons.Icon.NONE ? 20 : 8);
        }
        return getX() + 8;
    }

    private int getTrackW() {
        if (compactInline) {
            Font font = Minecraft.getInstance().font;
            String valStr = formatter != null ? formatter.apply(value) : Math.round(value * 100) + "%";
            int rightReserve = UiTheme.width(font, valStr) + 14;
            int leftOffset = (icon != ModernIcons.Icon.NONE ? 20 : 8);
            return Math.max(30, getWidth() - leftOffset - rightReserve);
        }
        return Math.max(20, getWidth() - 16);
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        float target = (this.active && (this.isHoveredOrFocused() || dragging)) ? 1f : 0f;
        hoverAnim += (target - hoverAnim) * 0.28f;

        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();
        int r = Math.min(UiTheme.cornerRadius(), Math.max(3, h / 2 - 2));

        int bg = mixArgb(UiTheme.surfaceBg(), UiTheme.surfaceHoverBg(), hoverAnim * 0.7f);
        int border = mixArgb(UiTheme.subtleBorder(),
                trackColorOverride != null ? trackColorOverride : UiTheme.accent(), hoverAnim * 0.6f);
        UiTheme.drawRoundedBox(g, x, y, w, h, r, bg, border);

        Font font = Minecraft.getInstance().font;
        String valStr = formatter != null ? formatter.apply(value) : Math.round(value * 100) + "%";
        int fillCol = trackColorOverride != null ? trackColorOverride : UiTheme.accent();

        int trackX = getTrackX();
        int trackW = getTrackW();
        int trackH = 4;
        int trackY;

        if (compactInline) {
            if (icon != ModernIcons.Icon.NONE) {
                ModernIcons.draw(g, icon, x + 7, y + (h - 9) / 2, 9, UiTheme.textPrimary());
            }
            trackY = y + (h - trackH) / 2;
            int valW = UiTheme.width(font, valStr);
            UiTheme.drawText(g, font, valStr, x + w - valW - 8, y + UiTheme.textOffsetY(h), UiTheme.textMuted());
        } else {
            int labelY = y + 3;
            int lx = x + 8;
            if (icon != ModernIcons.Icon.NONE) {
                ModernIcons.draw(g, icon, lx, labelY, 9, UiTheme.textMuted());
                lx += 13;
            }
            int valW = UiTheme.width(font, valStr);
            String clipped = UiTheme.trim(font, getMessage().getString(), Math.max(20, w - (lx - x) - valW - 14));
            UiTheme.drawText(g, font, clipped, lx, labelY, UiTheme.textPrimary());
            UiTheme.drawText(g, font, valStr, x + w - valW - 8, labelY,
                    trackColorOverride != null ? UiTheme.textPrimary() : UiTheme.accentStrong());
            trackY = y + h - 7;
        }

        // Track background & filled portion
        UiTheme.drawRoundedRect(g, trackX, trackY, trackW, trackH, 2, UiTheme.progressTrack());
        int filledW = (int) Math.round(trackW * value);
        if (filledW > 0) {
            UiTheme.drawRoundedRect(g, trackX, trackY, Math.max(4, filledW), trackH, 2, fillCol);
        }

        // Circular handle thumb
        int thumbSize = (dragging || hoverAnim > 0.35f) ? 10 : 8;
        int cx = trackX + filledW;
        int cy = trackY + trackH / 2;
        int tx = Math.max(trackX - 1, Math.min(trackX + trackW - thumbSize + 1, cx - thumbSize / 2));
        int ty = cy - thumbSize / 2;
        UiTheme.drawRoundedBox(g, tx, ty, thumbSize, thumbSize, thumbSize / 2, 0xFFFFFFFF,
                UiTheme.withAlpha(fillCol & 0xFFFFFF, 0.90f));

        handleCursor(g);
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        if (!this.active) return;
        dragging = true;
        updateFromMouseX(event.x());
    }

    @Override
    protected void onDrag(MouseButtonEvent event, double dragX, double dragY) {
        if (!this.active) return;
        dragging = true;
        updateFromMouseX(event.x());
    }

    @Override
    public void onRelease(MouseButtonEvent event) {
        dragging = false;
        if (onReleaseCallback != null) {
            onReleaseCallback.run();
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (!this.active) return false;
        if (event.key() == InputConstants.KEY_LEFT) {
            this.value = clamp01(this.value - 0.04);
            if (onChange != null) onChange.accept(this.value);
            if (onReleaseCallback != null) onReleaseCallback.run();
            return true;
        }
        if (event.key() == InputConstants.KEY_RIGHT) {
            this.value = clamp01(this.value + 0.04);
            if (onChange != null) onChange.accept(this.value);
            if (onReleaseCallback != null) onReleaseCallback.run();
            return true;
        }
        return false;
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
