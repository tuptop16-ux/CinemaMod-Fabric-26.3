package com.cinemamod.fabric.video.list;

import com.cinemamod.fabric.buffer.FriendlyByteBufSerializable;
import com.cinemamod.fabric.video.VideoInfo;
import net.minecraft.network.FriendlyByteBuf;
import org.jetbrains.annotations.NotNull;

public class VideoListEntry implements Comparable<VideoListEntry>, FriendlyByteBufSerializable<VideoListEntry> {

    private VideoInfo videoInfo;
    private long lastRequested;
    private int timesRequested;

    public VideoListEntry(VideoInfo videoInfo, long lastRequested, int timesRequested) {
        this.videoInfo = videoInfo;
        this.lastRequested = lastRequested;
        this.timesRequested = timesRequested;
    }

    public VideoListEntry() {
    }

    public VideoInfo getVideoInfo() {
        return videoInfo;
    }

    public long getLastRequested() {
        return lastRequested;
    }

    public int getTimesRequested() {
        return Math.min(timesRequested, 999);
    }

    @Override
    public int compareTo(@NotNull VideoListEntry entry) {
        return Long.compare(entry.lastRequested, lastRequested);
    }

    @Override
    public VideoListEntry fromBytes(FriendlyByteBuf buf) {
        videoInfo = new VideoInfo().fromBytes(buf);
        lastRequested = buf.readLong();
        timesRequested = buf.readInt();
        return this;
    }

    @Override
    public void toBytes(FriendlyByteBuf buf) {
        throw new UnsupportedOperationException("Not implemented on client");
    }

}
