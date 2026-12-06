package com.cinemamod.fabric.gui.widget;

import com.cinemamod.fabric.video.list.VideoList;
import com.cinemamod.fabric.video.list.VideoListEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ObjectSelectionList;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

public abstract class VideoListWidget extends ObjectSelectionList<VideoListWidgetEntry> {

    protected final VideoList videoList;
    @Nullable
    private String search;

    public VideoListWidget(VideoList videoList, Minecraft client, int x, int y, int width, int height, int itemHeight) {
        super(client, width, height, y, itemHeight);
        this.setX(x);
        this.videoList = videoList;
        update();
    }

    @Override
    protected void extractListBackground(GuiGraphicsExtractor graphics) {
    }

    @Override
    protected void extractListSeparators(GuiGraphicsExtractor graphics) {
    }

    @Override
    public int getRowWidth() {
        return Math.max(100, this.getWidth() - 12);
    }

    @Override
    protected int scrollBarX() {
        return this.getX() + this.getWidth() - 6;
    }

    public void update() {
        List<VideoListEntry> entries = videoList.getVideos();
        if (search != null && !search.isEmpty()) {
            entries.removeIf(entry -> !entry.getVideoInfo().getTitle().toLowerCase(Locale.ROOT).contains(search));
        }
        replaceEntries(getWidgetEntries(entries));
    }

    public void setSearch(@Nullable String search) {
        this.search = search;
        update();
    }

    protected abstract List<VideoListWidgetEntry> getWidgetEntries(List<VideoListEntry> entries);

}
