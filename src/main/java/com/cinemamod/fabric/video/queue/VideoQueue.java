package com.cinemamod.fabric.video.queue;

import com.cinemamod.fabric.buffer.FriendlyByteBufSerializable;
import com.cinemamod.fabric.video.VideoInfo;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;

public class VideoQueue implements FriendlyByteBufSerializable<VideoQueue> {

    private List<QueuedVideo> videos;

    public VideoQueue() {
        videos = new ArrayList<>();
    }

    public List<QueuedVideo> getVideos() {
        return new ArrayList<>(videos);
    }

    public void clear() {
        videos.clear();
    }

    @Override
    public VideoQueue fromBytes(FriendlyByteBuf buf) {
        List<QueuedVideo> nextVideos = new ArrayList<>();
        int length = buf.readInt();
        for (int i = 0; i < length; i++) {
            VideoInfo videoInfo = new VideoInfo().fromBytes(buf);
            int score = buf.readInt();
            int clientState = buf.readInt();
            boolean owner = buf.readBoolean();
            if (videoInfo != null) {
                nextVideos.add(new QueuedVideo(videoInfo, score, clientState, owner));
            }
        }
        this.videos = nextVideos;
        return this;
    }

    @Override
    public void toBytes(FriendlyByteBuf buf) {
        throw new UnsupportedOperationException("Not implemented on client");
    }

}
