package com.cinemamod.fabric.gui.widget;

import com.cinemamod.fabric.gui.UiTheme;
import com.cinemamod.fabric.gui.modern.ModernIcons;
import com.cinemamod.fabric.util.NetworkUtil;
import com.cinemamod.fabric.video.list.VideoListEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

public abstract class VideoListWidgetEntry extends ObjectSelectionList.Entry<VideoListWidgetEntry> implements Comparable<VideoListWidgetEntry> {

    private final VideoListWidget parent;
    private final VideoListEntry video;
    protected final Minecraft client;
    private boolean requestButtonSelected;
    private boolean trashButtonSelected;

    public VideoListWidgetEntry(VideoListWidget parent, VideoListEntry video, Minecraft client) {
        this.parent = parent;
        this.video = video;
        this.client = client;
    }

    public VideoListEntry getVideo() {
        return video;
    }

    @Override
    public Component getNarration() {
        return Component.literal(video.getVideoInfo().getTitle());
    }

    @Override
    public void extractContent(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean hovered, float partialTick) {
        Font font = client.font;
        int x = getContentX();
        int y = getContentY();
        int entryWidth = getContentWidth();
        int entryHeight = getContentHeight();
        int cardH = Math.max(18, entryHeight - 3);
        int r = Math.min(UiTheme.cornerRadius(), 6);

        int bg = hovered ? UiTheme.rowHoverBg() : UiTheme.rowBg();
        int border = hovered ? UiTheme.withAlpha(UiTheme.accentRgb(), 0.55f) : UiTheme.subtleBorder();
        UiTheme.drawRoundedBox(g, x, y, entryWidth, cardH, r, bg, border);

        int maxTitleW = Math.max(40, entryWidth - 92);
        String title = UiTheme.trim(font, video.getVideoInfo().getTitle(), maxTitleW);
        UiTheme.drawText(g, font, title, x + 8, y + UiTheme.textOffsetY(cardH), UiTheme.textPrimary());

        // Requested count pill
        String countStr = "x" + video.getTimesRequested();
        int pillW = Math.max(22, UiTheme.width(font, countStr) + 10);
        int pillX = x + entryWidth - 44 - pillW;
        int pillY = y + (cardH - 14) / 2;
        UiTheme.drawPill(g, pillX, pillY, pillW, 14, UiTheme.progressTrack(), 0x00000000);
        UiTheme.drawCenteredText(g, font, countStr, pillX + pillW / 2, pillY + UiTheme.textOffsetY(14), UiTheme.textMuted());

        // Vector Play & Trash action buttons
        int btnSize = 16;
        int by = y + (cardH - btnSize) / 2;
        renderRequestButton(g, mouseX, mouseY, x + entryWidth - 38, by, btnSize);
        renderTrashButton(g, mouseX, mouseY, x + entryWidth - 20, by, btnSize);

        if (mouseX >= x + 8 && mouseX <= pillX - 4 && mouseY >= y && mouseY <= y + cardH) {
            g.setTooltipForNextFrame(font, UiTheme.styled(video.getVideoInfo().getTitle()), mouseX, mouseY);
        }
    }

    private void renderRequestButton(GuiGraphicsExtractor g, int mouseX, int mouseY, int btnX, int btnY, int size) {
        requestButtonSelected = mouseX >= btnX && mouseX <= btnX + size && mouseY >= btnY && mouseY <= btnY + size;
        if (requestButtonSelected) {
            UiTheme.drawRoundedRect(g, btnX, btnY, size, size, 4, UiTheme.accentSoft());
        }
        ModernIcons.draw(g, ModernIcons.Icon.PLAY, btnX + 4, btnY + 4, 8,
                requestButtonSelected ? UiTheme.accentStrong() : UiTheme.textPrimary());
    }

    private void renderTrashButton(GuiGraphicsExtractor g, int mouseX, int mouseY, int btnX, int btnY, int size) {
        trashButtonSelected = mouseX >= btnX && mouseX <= btnX + size && mouseY >= btnY && mouseY <= btnY + size;
        if (trashButtonSelected) {
            UiTheme.drawRoundedRect(g, btnX, btnY, size, size, 4, UiTheme.withAlpha(0xEF4444, 0.22f));
        }
        ModernIcons.draw(g, ModernIcons.Icon.TRASH, btnX + 3, btnY + 3, 10,
                trashButtonSelected ? UiTheme.dangerColor() : UiTheme.textMuted());
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (requestButtonSelected) {
            NetworkUtil.sendVideoRequestPacket(video.getVideoInfo());
            client.gui.setScreen(null);
            return true;
        }
        if (trashButtonSelected) {
            trashButtonAction(video);
            parent.videoList.remove(video.getVideoInfo());
            parent.update();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public int compareTo(@NotNull VideoListWidgetEntry other) {
        return video.compareTo(other.video);
    }

    protected abstract void trashButtonAction(VideoListEntry video);

}
