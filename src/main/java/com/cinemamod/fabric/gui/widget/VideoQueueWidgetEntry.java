package com.cinemamod.fabric.gui.widget;

import com.cinemamod.fabric.CinemaMod;
import com.cinemamod.fabric.gui.VideoQueueScreen;
import com.cinemamod.fabric.util.NetworkUtil;
import com.cinemamod.fabric.video.queue.QueuedVideo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;

public class VideoQueueWidgetEntry extends ObjectSelectionList.Entry<VideoQueueWidgetEntry> implements Comparable<VideoQueueWidgetEntry> {

    private static final Identifier UPVOTE_TEXTURE = Identifier.fromNamespaceAndPath(CinemaMod.MODID, "textures/gui/upvote.png");
    private static final Identifier UPVOTE_SELECTED_TEXTURE = Identifier.fromNamespaceAndPath(CinemaMod.MODID, "textures/gui/upvote_selected.png");
    private static final Identifier UPVOTE_ACTIVE_TEXTURE = Identifier.fromNamespaceAndPath(CinemaMod.MODID, "textures/gui/upvote_active.png");
    private static final Identifier DOWNVOTE_TEXTURE = Identifier.fromNamespaceAndPath(CinemaMod.MODID, "textures/gui/downvote.png");
    private static final Identifier DOWNVOTE_SELECTED_TEXTURE = Identifier.fromNamespaceAndPath(CinemaMod.MODID, "textures/gui/downvote_selected.png");
    private static final Identifier DOWNVOTE_ACTIVE_TEXTURE = Identifier.fromNamespaceAndPath(CinemaMod.MODID, "textures/gui/downvote_active.png");
    private static final Identifier TRASH_TEXTURE = Identifier.fromNamespaceAndPath(CinemaMod.MODID, "textures/gui/trash.png");
    private static final Identifier TRASH_SELECTED_TEXTURE = Identifier.fromNamespaceAndPath(CinemaMod.MODID, "textures/gui/trash_selected.png");

    private static final int OWNER_BG = 0xAA141414;
    private static final int NORMAL_BG = 0x99262626;
    private static final int WHITE = 0xFFFFFFFF;

    private final VideoQueueScreen parent;
    private final QueuedVideo queuedVideo;
    protected final Minecraft client;
    private boolean downVoteButtonSelected;
    private boolean upVoteButtonSelected;
    private boolean trashButtonSelected;

    public VideoQueueWidgetEntry(VideoQueueScreen parent, QueuedVideo queuedVideo, Minecraft client) {
        this.parent = parent;
        this.queuedVideo = queuedVideo;
        this.client = client;
    }

    @Override
    public Component getNarration() {
        return Component.literal(queuedVideo.getVideoInfo().getTitle());
    }

    @Override
    public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float partialTick) {
        int x = getContentX();
        int y = getContentY();
        int entryWidth = getContentWidth();
        int entryHeight = getContentHeight();

        int i = x + 4;
        int textY = y + Math.max(0, (entryHeight - 8) / 2);
        int iconY = y + Math.max(0, (entryHeight - 12) / 2);
        int color = queuedVideo.isOwner() ? OWNER_BG : NORMAL_BG;

        graphics.fill(x, y, x + entryWidth, y + entryHeight, color);
        graphics.text(client.font, queuedVideo.getVideoInfo().getTitleShort(), i, textY, WHITE, false);
        graphics.text(client.font, queuedVideo.getVideoInfo().getDurationString(), x + entryWidth - 102, textY, WHITE, false);
        graphics.text(client.font, queuedVideo.getScoreString(), x + entryWidth - 68, textY, WHITE, false);

        renderDownVoteButton(graphics, mouseX, mouseY, x + entryWidth - 48, iconY + 1);
        renderUpVoteButton(graphics, mouseX, mouseY, x + entryWidth - 32, iconY - 1);
        renderTrashButton(graphics, mouseX, mouseY, x + entryWidth - 14, iconY);

        if (mouseX >= i && mouseX <= x + entryWidth - 52 && mouseY >= y && mouseY <= y + entryHeight) {
            graphics.setTooltipForNextFrame(client.font, Component.literal(queuedVideo.getVideoInfo().getTitle()), mouseX, mouseY);
        }
    }

    private void renderDownVoteButton(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int btnX, int btnY) {
        downVoteButtonSelected = mouseX >= btnX && mouseX <= btnX + 12 && mouseY >= btnY && mouseY <= btnY + 12;
        Identifier tex;
        if (queuedVideo.getClientState() == -1) {
            tex = DOWNVOTE_ACTIVE_TEXTURE;
        } else if (downVoteButtonSelected) {
            tex = DOWNVOTE_SELECTED_TEXTURE;
        } else {
            tex = DOWNVOTE_TEXTURE;
        }
        graphics.blit(tex, btnX, btnY, btnX + 12, btnY + 12, 0.0f, 1.0f, 0.0f, 1.0f);
    }

    private void renderUpVoteButton(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int btnX, int btnY) {
        upVoteButtonSelected = mouseX >= btnX && mouseX <= btnX + 12 && mouseY >= btnY && mouseY <= btnY + 12;
        Identifier tex;
        if (queuedVideo.getClientState() == 1) {
            tex = UPVOTE_ACTIVE_TEXTURE;
        } else if (upVoteButtonSelected) {
            tex = UPVOTE_SELECTED_TEXTURE;
        } else {
            tex = UPVOTE_TEXTURE;
        }
        graphics.blit(tex, btnX, btnY, btnX + 12, btnY + 12, 0.0f, 1.0f, 0.0f, 1.0f);
    }

    private void renderTrashButton(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int btnX, int btnY) {
        trashButtonSelected = false;
        if (queuedVideo.isOwner()) {
            trashButtonSelected = mouseX >= btnX && mouseX <= btnX + 12 && mouseY >= btnY && mouseY <= btnY + 12;
            Identifier tex = trashButtonSelected ? TRASH_SELECTED_TEXTURE : TRASH_TEXTURE;
            graphics.blit(tex, btnX, btnY, btnX + 12, btnY + 12, 0.0f, 1.0f, 0.0f, 1.0f);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (downVoteButtonSelected) {
            NetworkUtil.sendVideoQueueVotePacket(queuedVideo.getVideoInfo(), -1);
            return true;
        }
        if (upVoteButtonSelected) {
            NetworkUtil.sendVideoQueueVotePacket(queuedVideo.getVideoInfo(), 1);
            return true;
        }
        if (trashButtonSelected) {
            NetworkUtil.sendVideoQueueRemovePacket(queuedVideo.getVideoInfo());
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public int compareTo(@NotNull VideoQueueWidgetEntry other) {
        return queuedVideo.compareTo(other.queuedVideo);
    }

}
