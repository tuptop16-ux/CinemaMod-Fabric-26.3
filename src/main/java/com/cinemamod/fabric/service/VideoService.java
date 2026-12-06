package com.cinemamod.fabric.service;

import com.cinemamod.fabric.buffer.FriendlyByteBufSerializable;
import net.minecraft.network.FriendlyByteBuf;

public class VideoService implements FriendlyByteBufSerializable<VideoService> {

    private String name;
    private String url;
    private String setVolumeJs;
    private String startJs;
    private String seekJs;

    public VideoService(String name, String url, String setVolumeJs, String startJs, String seekJs) {
        this.name = name;
        this.url = url;
        this.setVolumeJs = setVolumeJs;
        this.startJs = startJs;
        this.seekJs = seekJs;
    }

    public VideoService() {
    }

    public String getName() {
        return name;
    }

    public String getUrl() {
        return url;
    }

    public String getSetVolumeJs() {
        return setVolumeJs;
    }

    public String getStartJs() {
        return startJs;
    }

    public String getSeekJs() {
        return seekJs;
    }

    @Override
    public VideoService fromBytes(FriendlyByteBuf buf) {
        name = buf.readUtf(32767);
        url = buf.readUtf(32767);
        setVolumeJs = buf.readUtf(32767);
        startJs = buf.readUtf(32767);
        seekJs = buf.readUtf(32767);
        return this;
    }

    @Override
    public void toBytes(FriendlyByteBuf buf) {
        throw new UnsupportedOperationException("Not implemented on client");
    }

}
