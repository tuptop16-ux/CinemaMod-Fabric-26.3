package com.cinemamod.fabric.gui.widget;

import com.cinemamod.fabric.CinemaMod;
import com.cinemamod.fabric.util.NetworkUtil;
import com.cinemamod.fabric.video.list.VideoListEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;

public abstract class VideoListWidgetEntry extends ObjectSelectionList.Entry<VideoListWidgetEntry> implements Comparable<VideoListWidgetEntry> {

    private static final Identifier PLAY_TEXTURE = Identifier.fromNamespaceAndPath(CinemaMod.MODID, "textures/gui/play.png");
    private static final Identifier PLAY_SELECTED_TEXTURE = Identifier.fromNamespaceAndPath(CinemaMod.MODID, "textures/gui/play_selected.png");
    private static final Identifier TRASH_TEXTURE = Identifier.fromNamespaceAndPath(CinemaMod.MODID, "textures/gui/trash.png");
    private static final Identifier TRASH_SELECTED_TEXTURE = Identifier.fromNamespaceAndPath(CinemaMod.MODID, "textures/gui/trash_selected.png");

    private static final int ROW_BG = 0x99262626;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GRAY = 0xFFBBBBBB;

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
    public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float partialTick) {
        int x = getContentX();
        int y = getContentY();
        int entryWidth = getContentWidth();
        int entryHeight = getContentHeight();

        int i = x + 4;
        int iconY = y + Math.max(0, (entryHeight - 12) / 2);
        int textY = y + Math.max(0, (entryHeight - 8) / 2);

        graphics.fill(x, y, x + entryWidth, y + entryHeight, ROW_BG);
        graphics.text(client.font, video.getVideoInfo().getTitleShort(), i, textY, WHITE, false);
        graphics.text(client.font, String.valueOf(video.getTimesRequested()), x + entryWidth - 52, textY, GRAY, false);

        renderRequestButton(graphics, mouseX, mouseY, x + entryWidth - 32, iconY);
        renderTrashButton(graphics, mouseX, mouseY, x + entryWidth - 16, iconY);
    }

    private void renderRequestButton(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int btnX, int btnY) {
        requestButtonSelected = mouseX >= btnX && mouseX <= btnX + 12 && mouseY >= btnY && mouseY <= btnY + 12;
        Identifier tex = requestButtonSelected ? PLAY_SELECTED_TEXTURE : PLAY_TEXTURE;
        graphics.blit(tex, btnX, btnY, btnX + 12, btnY + 12, 0.0f, 1.0f, 0.0f, 1.0f);
    }

    private void renderTrashButton(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int btnX, int btnY) {
        trashButtonSelected = mouseX >= btnX && mouseX <= btnX + 12 && mouseY >= btnY && mouseY <= btnY + 12;
        Identifier tex = trashButtonSelected ? TRASH_SELECTED_TEXTURE : TRASH_TEXTURE;
        graphics.blit(tex, btnX, btnY, btnX + 12, btnY + 12, 0.0f, 1.0f, 0.0f, 1.0f);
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
