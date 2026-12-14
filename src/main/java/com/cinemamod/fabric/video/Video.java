package com.cinemamod.fabric.video;

import com.cinemamod.fabric.buffer.FriendlyByteBufSerializable;
import net.minecraft.network.FriendlyByteBuf;

public class Video implements FriendlyByteBufSerializable<Video> {

    private VideoInfo videoInfo;
    private long startedAt;

    public Video(VideoInfo videoInfo, long startedAt) {
        this.videoInfo = videoInfo;
        this.startedAt = startedAt;
    }

    public Video() {
    }

    public VideoInfo getVideoInfo() {
        return videoInfo;
    }

    public long getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(long startedAt) {
        this.startedAt = startedAt;
    }

    @Override
    public Video fromBytes(FriendlyByteBuf buf) {
        videoInfo = new VideoInfo().fromBytes(buf);
        if (videoInfo == null) {
            return null;
        }
        startedAt = buf.readLong();
        return this;
    }

    @Override
    public void toBytes(FriendlyByteBuf buf) {
        throw new UnsupportedOperationException("Not implemented on client");
    }

}
