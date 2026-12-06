package com.cinemamod.fabric.gui.widget;

import com.cinemamod.fabric.video.list.VideoList;
import com.cinemamod.fabric.video.list.VideoListEntry;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.stream.Collectors;

public class VideoHistoryListWidget extends VideoListWidget {

    public VideoHistoryListWidget(VideoList videoList, Minecraft client, int x, int y, int width, int height, int itemHeight) {
        super(videoList, client, x, y, width, height, itemHeight);
    }

    @Override
    protected List<VideoListWidgetEntry> getWidgetEntries(List<VideoListEntry> entries) {
        return entries.stream()
                .map(entry -> new VideoHistoryListWidgetEntry(this, entry, this.minecraft))
                .sorted()
                .collect(Collectors.toList());
    }

}
