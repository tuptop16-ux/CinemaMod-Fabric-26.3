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

import java.util.function.Consumer;

/**
 * Sleek rounded row with Pretendard label and animated pill toggle switch.
 */
public class ModernToggle extends AbstractWidget {

    private boolean checked;
    private float toggleAnim;
    private float hoverAnim;
    private final Consumer<Boolean> onChange;

    public ModernToggle(int x, int y, int width, int height, Component label, boolean initialValue, Consumer<Boolean> onChange) {
        super(x, y, width, height, label);
        this.checked = initialValue;
        this.toggleAnim = initialValue ? 1f : 0f;
        this.onChange = onChange;
    }

    public ModernToggle tooltip(Component tooltip) {
        setTooltip(Tooltip.create(tooltip));
        return this;
    }

    public boolean isChecked() {
        return checked;
    }

    public void setChecked(boolean checked) {
        this.checked = checked;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        float hTarget = (this.active && this.isHoveredOrFocused()) ? 1f : 0f;
        hoverAnim += (hTarget - hoverAnim) * 0.28f;

        float tTarget = checked ? 1f : 0f;
        toggleAnim += (tTarget - toggleAnim) * 0.30f;
        if (Math.abs(tTarget - toggleAnim) < 0.01f) toggleAnim = tTarget;

        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();
        int r = Math.min(UiTheme.cornerRadius(), Math.max(3, h / 2 - 2));

        int bg = mixArgb(UiTheme.surfaceBg(), UiTheme.surfaceHoverBg(), hoverAnim);
        int border = mixArgb(UiTheme.subtleBorder(),
                UiTheme.withAlpha(UiTheme.accentRgb(), 0.55f), Math.max(hoverAnim * 0.8f, checked ? 0.35f : 0f));
        UiTheme.drawRoundedBox(g, x, y, w, h, r, bg, border);

        // Animated pill switch on right
        int swW = 24;
        int swH = 12;
        int swX = x + w - swW - 6;
        int swY = y + (h - swH) / 2;

        int trackOff = UiTheme.progressTrack();
        int trackOn = UiTheme.accent();
        int trackColor = mixArgb(trackOff, trackOn, toggleAnim);
        UiTheme.drawRoundedRect(g, swX, swY, swW, swH, swH / 2, trackColor);
        if (toggleAnim < 0.9f) {
            UiTheme.drawRoundedBorder(g, swX, swY, swW, swH, swH / 2, UiTheme.subtleBorder());
        }

        int thumbSize = 8;
        int thumbMinX = swX + 2;
        int thumbMaxX = swX + swW - thumbSize - 2;
        int thumbX = Math.round(thumbMinX + (thumbMaxX - thumbMinX) * toggleAnim);
        int thumbY = swY + (swH - thumbSize) / 2;
        int thumbColor = checked ? UiTheme.textOnAccent() : 0xFFFFFFFF;
        UiTheme.drawRoundedRect(g, thumbX, thumbY, thumbSize, thumbSize, thumbSize / 2, thumbColor);

        // Label on left
        Font font = Minecraft.getInstance().font;
        int maxLabelW = Math.max(20, swX - x - 12);
        String clipped = UiTheme.trim(font, getMessage().getString(), maxLabelW);
        int fg = this.active ? UiTheme.textPrimary() : UiTheme.textMuted();
        UiTheme.drawText(g, font, clipped, x + 8, y + UiTheme.textOffsetY(h), fg);

        handleCursor(g);
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        if (!this.active) return;
        this.checked = !this.checked;
        if (onChange != null) {
            onChange.accept(this.checked);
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
