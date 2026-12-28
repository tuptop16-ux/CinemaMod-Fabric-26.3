package com.cinemamod.fabric.gui.widget;

import com.cinemamod.fabric.gui.UiTheme;
import com.cinemamod.fabric.gui.VideoQueueScreen;
import com.cinemamod.fabric.gui.modern.ModernIcons;
import com.cinemamod.fabric.util.ImageUtil;
import com.cinemamod.fabric.util.NetworkUtil;
import com.cinemamod.fabric.video.VideoInfo;
import com.cinemamod.fabric.video.queue.QueuedVideo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;

public class VideoQueueWidgetEntry extends ObjectSelectionList.Entry<VideoQueueWidgetEntry> implements Comparable<VideoQueueWidgetEntry> {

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
    public void extractContent(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean hovered, float partialTick) {
        Font font = client.font;
        int x = getContentX();
        int y = getContentY();
        int entryWidth = getContentWidth();
        int entryHeight = getContentHeight();
        int cardH = Math.max(16, entryHeight - 3);
        int r = Math.min(UiTheme.cornerRadius(), 6);

        int bgColor = hovered ? UiTheme.rowHoverBg()
                : (queuedVideo.isOwner() ? UiTheme.rowOwnerBg() : UiTheme.rowBg());
        int borderColor = hovered ? UiTheme.withAlpha(UiTheme.accentRgb(), 0.55f)
                : (queuedVideo.isOwner() ? UiTheme.border() : UiTheme.subtleBorder());

        UiTheme.drawRoundedBox(g, x, y, entryWidth, cardH, r, bgColor, borderColor);
        if (queuedVideo.isOwner()) {
            UiTheme.drawRoundedRect(g, x + 2, y + 4, 2, Math.max(6, cardH - 8), 1, UiTheme.accent());
        }

        VideoInfo info = queuedVideo.getVideoInfo();
        int textX = x + 8;

        // 16:9 thumbnail
        if (cardH >= 20) {
            int thumbH = cardH - 6;
            int thumbW = Math.round(thumbH * 16f / 9f);
            int thumbX = x + 7;
            int thumbY = y + 3;
            Identifier thumb = ImageUtil.getThumbnailForVideo(info);
            if (thumb != null) {
                g.blit(thumb, thumbX, thumbY, thumbX + thumbW, thumbY + thumbH, 0f, 1f, 0f, 1f);
            } else {
                UiTheme.drawRoundedRect(g, thumbX, thumbY, thumbW, thumbH, 3, UiTheme.progressTrack());
                ModernIcons.draw(g, ModernIcons.Icon.PLAY, thumbX + thumbW / 2 - 3, thumbY + thumbH / 2 - 3, 7, UiTheme.textMuted());
            }
            textX = thumbX + thumbW + 8;
        }

        int controlsAreaW = 132;
        int maxTitleW = Math.max(40, entryWidth - (textX - x) - controlsAreaW);
        String trimmedTitle = UiTheme.trim(font, info.getTitle(), maxTitleW);

        if (cardH >= 25) {
            UiTheme.drawBoldText(g, font, trimmedTitle, textX, y + 4, UiTheme.textPrimary());
            String sub = info.getPoster().isEmpty()
                    ? (queuedVideo.isOwner() ? Component.translatable("gui.cinemamod.v2.you").getString() : "")
                    : info.getPoster();
            if (!sub.isEmpty()) {
                UiTheme.drawText(g, font, UiTheme.trim(font, sub, maxTitleW), textX, y + 15, UiTheme.textMuted());
            }
        } else {
            UiTheme.drawText(g, font, trimmedTitle, textX, y + UiTheme.textOffsetY(cardH), UiTheme.textPrimary());
        }

        // Duration pill
        String duration = info.isLivestream()
                ? Component.translatable("gui.cinemamod.v2.live").getString()
                : info.getDurationString();
        int durW = Math.max(30, UiTheme.width(font, duration) + 10);
        int durX = x + entryWidth - 118;
        int durY = y + (cardH - 14) / 2;
        if (info.isLivestream()) {
            UiTheme.drawPill(g, durX, durY, durW, 14, UiTheme.accent(), UiTheme.accent());
            UiTheme.drawCenteredText(g, font, duration, durX + durW / 2, durY + UiTheme.textOffsetY(14), UiTheme.textOnAccent());
        } else {
            UiTheme.drawPill(g, durX, durY, durW, 14, UiTheme.progressTrack(), 0x00000000);
            UiTheme.drawCenteredText(g, font, duration, durX + durW / 2, durY + UiTheme.textOffsetY(14), UiTheme.textMuted());
        }

        // Score badge
        int scoreColor = queuedVideo.getScore() > 0 ? UiTheme.positiveColor()
                : (queuedVideo.getScore() < 0 ? UiTheme.dangerColor() : UiTheme.textMuted());
        UiTheme.drawCenteredText(g, font, queuedVideo.getScoreString(), x + entryWidth - 68, y + UiTheme.textOffsetY(cardH), scoreColor);

        // Vector action icons
        int iconBtnSize = 16;
        int iconY = y + (cardH - iconBtnSize) / 2;
        renderVoteBtn(g, mouseX, mouseY, x + entryWidth - 54, iconY, iconBtnSize, false);
        renderVoteBtn(g, mouseX, mouseY, x + entryWidth - 36, iconY, iconBtnSize, true);
        renderTrashButton(g, mouseX, mouseY, x + entryWidth - 18, iconY, iconBtnSize);

        if (mouseX >= textX && mouseX <= x + entryWidth - 56 && mouseY >= y && mouseY <= y + cardH) {
            g.setTooltipForNextFrame(font, UiTheme.styled(info.getTitle()), mouseX, mouseY);
        }
    }

    private void renderVoteBtn(GuiGraphicsExtractor g, int mouseX, int mouseY, int btnX, int btnY, int size, boolean upvote) {
        boolean over = mouseX >= btnX && mouseX <= btnX + size && mouseY >= btnY && mouseY <= btnY + size;
        if (upvote) upVoteButtonSelected = over;
        else downVoteButtonSelected = over;

        int state = queuedVideo.getClientState();
        boolean active = upvote ? (state == 1) : (state == -1);
        int activeColor = upvote ? UiTheme.positiveColor() : UiTheme.dangerColor();

        if (over || active) {
            int bg = active ? UiTheme.withAlpha(activeColor & 0xFFFFFF, 0.24f) : UiTheme.surfaceHoverBg();
            UiTheme.drawRoundedRect(g, btnX, btnY, size, size, 4, bg);
        }
        int iconColor = active ? activeColor : (over ? UiTheme.textPrimary() : UiTheme.textMuted());
        ModernIcons.draw(g, upvote ? ModernIcons.Icon.THUMB_UP : ModernIcons.Icon.THUMB_DOWN,
                btnX + 3, btnY + 3, 10, iconColor);
    }

    private void renderTrashButton(GuiGraphicsExtractor g, int mouseX, int mouseY, int btnX, int btnY, int size) {
        trashButtonSelected = false;
        if (queuedVideo.isOwner()) {
            trashButtonSelected = mouseX >= btnX && mouseX <= btnX + size && mouseY >= btnY && mouseY <= btnY + size;
            if (trashButtonSelected) {
                UiTheme.drawRoundedRect(g, btnX, btnY, size, size, 4, UiTheme.withAlpha(0xEF4444, 0.22f));
            }
            int iconColor = trashButtonSelected ? UiTheme.dangerColor() : UiTheme.textMuted();
            ModernIcons.draw(g, ModernIcons.Icon.TRASH, btnX + 3, btnY + 3, 10, iconColor);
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
