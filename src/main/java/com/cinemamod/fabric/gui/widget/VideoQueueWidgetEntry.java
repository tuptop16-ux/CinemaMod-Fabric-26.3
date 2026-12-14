package com.cinemamod.fabric.gui.widget;

import com.cinemamod.fabric.CinemaMod;
import com.cinemamod.fabric.gui.UiTheme;
import com.cinemamod.fabric.gui.VideoQueueScreen;
import com.cinemamod.fabric.util.ImageUtil;
import com.cinemamod.fabric.util.NetworkUtil;
import com.cinemamod.fabric.video.VideoInfo;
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

        int bgColor = hovered ? UiTheme.rowHoverBg()
                : (queuedVideo.isOwner() ? UiTheme.rowOwnerBg() : UiTheme.rowBg());
        int borderColor = queuedVideo.isOwner() ? UiTheme.border() : UiTheme.subtleBorder();

        UiTheme.drawBorderedBox(graphics, x, y, entryWidth, entryHeight - 1, bgColor, borderColor);
        if (queuedVideo.isOwner()) {
            graphics.fill(x, y, x + 2, y + entryHeight - 1, UiTheme.accent());
        }

        VideoInfo info = queuedVideo.getVideoInfo();
        int textX = x + 6;

        // Show miniature 16:9 thumbnail when row has enough height
        if (entryHeight >= 24) {
            int thumbH = entryHeight - 7;
            int thumbW = Math.round(thumbH * 16f / 9f);
            int thumbX = x + 5;
            int thumbY = y + 3;
            Identifier thumb = ImageUtil.getCachedTextureIfReady(info.getThumbnailUrl());
            if (thumb != null) {
                graphics.blit(thumb, thumbX, thumbY, thumbX + thumbW, thumbY + thumbH, 0f, 1f, 0f, 1f);
            } else {
                graphics.fill(thumbX, thumbY, thumbX + thumbW, thumbY + thumbH, UiTheme.progressTrack());
            }
            textX = thumbX + thumbW + 6;
        }

        int controlsAreaW = 122;
        int maxTitleW = Math.max(40, entryWidth - (textX - x) - controlsAreaW);
        String trimmedTitle = trimToWidth(info.getTitle(), maxTitleW);

        int iconY = y + Math.max(1, (entryHeight - 12) / 2);
        if (entryHeight >= 26) {
            graphics.text(client.font, trimmedTitle, textX, y + 4, UiTheme.textPrimary(), false);
            String sub = info.getPoster().isEmpty()
                    ? (queuedVideo.isOwner() ? Component.translatable("gui.cinemamod.v2.you").getString() : "")
                    : info.getPoster();
            if (!sub.isEmpty()) {
                graphics.text(client.font, trimToWidth(sub, maxTitleW), textX, y + 15, UiTheme.textMuted(), false);
            }
        } else {
            int textY = y + Math.max(0, (entryHeight - 8) / 2);
            graphics.text(client.font, trimmedTitle, textX, textY, UiTheme.textPrimary(), false);
        }

        int metaY = y + Math.max(0, (entryHeight - 8) / 2);
        String duration = info.isLivestream()
                ? Component.translatable("gui.cinemamod.v2.live").getString()
                : info.getDurationString();
        graphics.text(client.font, duration, x + entryWidth - 114, metaY,
                info.isLivestream() ? UiTheme.accent() : UiTheme.textMuted(), false);

        int scoreColor = queuedVideo.getScore() > 0 ? 0xFF6EE7B7
                : (queuedVideo.getScore() < 0 ? 0xFFFCA5A5 : UiTheme.textPrimary());
        graphics.text(client.font, queuedVideo.getScoreString(), x + entryWidth - 72, metaY, scoreColor, false);

        renderDownVoteButton(graphics, mouseX, mouseY, x + entryWidth - 48, iconY + 1);
        renderUpVoteButton(graphics, mouseX, mouseY, x + entryWidth - 32, iconY - 1);
        renderTrashButton(graphics, mouseX, mouseY, x + entryWidth - 16, iconY);

        if (mouseX >= textX && mouseX <= x + entryWidth - 52 && mouseY >= y && mouseY <= y + entryHeight) {
            graphics.setTooltipForNextFrame(client.font, Component.literal(info.getTitle()), mouseX, mouseY);
        }
    }

    private String trimToWidth(String text, int maxWidth) {
        if (text == null || text.isEmpty()) return "";
        if (client.font.width(text) <= maxWidth) return text;
        String ellipsis = "...";
        int limit = Math.max(10, maxWidth - client.font.width(ellipsis));
        return client.font.plainSubstrByWidth(text, limit) + ellipsis;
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
        return false;
    }

    @Override
    public int compareTo(@NotNull VideoQueueWidgetEntry other) {
        return queuedVideo.compareTo(other.queuedVideo);
    }

}
