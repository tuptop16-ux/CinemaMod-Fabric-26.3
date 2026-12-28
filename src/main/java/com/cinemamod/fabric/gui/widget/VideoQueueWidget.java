package com.cinemamod.fabric.gui.widget;

import com.cinemamod.fabric.CinemaModClient;
import com.cinemamod.fabric.gui.UiTheme;
import com.cinemamod.fabric.gui.VideoQueueScreen;
import com.cinemamod.fabric.video.queue.QueuedVideo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ObjectSelectionList;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class VideoQueueWidget extends ObjectSelectionList<VideoQueueWidgetEntry> {

    private final VideoQueueScreen parent;

    public VideoQueueWidget(VideoQueueScreen parent, Minecraft client, int x, int y, int width, int height, int itemHeight) {
        super(client, width, height, y, itemHeight);
        this.setX(x);
        this.parent = parent;
        update();
    }

    @Override
    protected void extractListBackground(GuiGraphicsExtractor graphics) {
    }

    @Override
    protected void extractListSeparators(GuiGraphicsExtractor graphics) {
    }

    @Override
    protected void extractScrollbar(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int maxScroll = this.maxScrollAmount();
        if (maxScroll <= 0) return;
        UiTheme.drawSleekScrollbar(graphics, this.scrollBarX(), this.getY() + 2, this.getHeight() - 4, this.scrollAmount(), maxScroll);
    }

    @Override
    public int getRowWidth() {
        return Math.max(100, this.getWidth() - 12);
    }

    @Override
    protected int scrollBarX() {
        return this.getX() + this.getWidth() - 5;
    }

    public void update() {
        List<VideoQueueWidgetEntry> entries = new ArrayList<>();
        List<QueuedVideo> queuedVideos = CinemaModClient.getInstance().getVideoQueue().getVideos();
        Collections.sort(queuedVideos);
        for (QueuedVideo qv : queuedVideos) {
            entries.add(new VideoQueueWidgetEntry(parent, qv, this.minecraft));
        }
        replaceEntries(entries);
    }

}
