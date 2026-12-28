package com.cinemamod.fabric.gui.modern;

import com.cinemamod.fabric.gui.UiTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/**
 * Borderless EditBox rendered inside a sleek UiTheme rounded glass container
 * with auto-contrast text, custom hint rendering (no ugly vanilla shadow on light themes),
 * focus accent border, and optional leading icon.
 */
public class ModernTextField extends EditBox {

    private ModernIcons.Icon icon = ModernIcons.Icon.NONE;
    private final int boxX;
    private final int boxY;
    private final int boxW;
    private final int boxH;
    private final int innerX;
    private final int innerY;
    private final String hintText;

    public ModernTextField(net.minecraft.client.gui.Font font, int x, int y, int width, int height, Component hint, ModernIcons.Icon icon) {
        super(font,
                x + (icon != null && icon != ModernIcons.Icon.NONE ? 20 : 8),
                y + Math.max(2, (height - 9) / 2),
                Math.max(20, width - (icon != null && icon != ModernIcons.Icon.NONE ? 26 : 14)),
                Math.max(10, height - 4),
                hint);
        this.boxX = x;
        this.boxY = y;
        this.boxW = width;
        this.boxH = height;
        this.innerX = x + (icon != null && icon != ModernIcons.Icon.NONE ? 20 : 8);
        this.innerY = y + UiTheme.textOffsetY(height);
        this.icon = icon != null ? icon : ModernIcons.Icon.NONE;
        this.hintText = hint != null ? hint.getString() : "";
        setBordered(false);
        setHint(Component.empty());
        syncColors();
    }

    public ModernTextField(net.minecraft.client.gui.Font font, int x, int y, int width, int height, Component hint) {
        this(font, x, y, width, height, hint, ModernIcons.Icon.NONE);
    }

    public void syncColors() {
        setTextColor(UiTheme.textPrimary());
        setTextColorUneditable(UiTheme.textMuted());
    }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return mouseX >= boxX && mouseX <= boxX + boxW && mouseY >= boxY && mouseY <= boxY + boxH;
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        syncColors();
        int r = Math.min(UiTheme.cornerRadius(), Math.max(3, boxH / 2 - 2));
        int border = isFocused() ? UiTheme.accent() : UiTheme.subtleBorder();
        UiTheme.drawRoundedBox(g, boxX, boxY, boxW, boxH, r, UiTheme.inputBg(), border);
        if (icon != ModernIcons.Icon.NONE) {
            int iconColor = isFocused() ? UiTheme.accentStrong() : UiTheme.textMuted();
            ModernIcons.draw(g, icon, boxX + 6, boxY + (boxH - 9) / 2, 9, iconColor);
        }
        // Only draw vanilla EditBox text when non-empty or focused; draw clean Pretendard hint otherwise
        if (!isFocused() && getValue().isEmpty() && !hintText.isEmpty()) {
            UiTheme.drawText(g, Minecraft.getInstance().font, hintText, innerX, innerY, UiTheme.textMuted());
        } else {
            super.extractWidgetRenderState(g, mouseX, mouseY, partialTick);
        }
    }

}
