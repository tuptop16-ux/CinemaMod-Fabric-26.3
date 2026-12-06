package com.cinemamod.fabric.screen;

import com.cinemamod.fabric.block.PreviewScreenBlock;
import com.cinemamod.fabric.buffer.FriendlyByteBufSerializable;
import com.cinemamod.fabric.util.ImageUtil;
import com.cinemamod.fabric.video.VideoInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.Nullable;

public class PreviewScreen implements FriendlyByteBufSerializable<PreviewScreen> {

    private int x;
    private int y;
    private int z;
    private String facing;
    private String staticTextureUrl;
    private String activeTextureUrl;

    @Nullable
    private VideoInfo videoInfo;

    private transient BlockPos blockPos;

    public PreviewScreen(int x, int y, int z, String facing, String staticTextureUrl, String activeTextureUrl) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.facing = facing;
        this.staticTextureUrl = staticTextureUrl;
        this.activeTextureUrl = activeTextureUrl;
    }

    public PreviewScreen() {
    }

    public int getX() {
        return x;
    }

    public int getY() {
        return y;
    }

    public int getZ() {
        return z;
    }

    public String getFacing() {
        return facing;
    }

    public String getStaticTextureUrl() {
        return staticTextureUrl;
    }

    public String getActiveTextureUrl() {
        return activeTextureUrl;
    }

    @Nullable
    public VideoInfo getVideoInfo() {
        return videoInfo;
    }

    public boolean hasVideoInfo() {
        return videoInfo != null;
    }

    public void setVideoInfo(@Nullable VideoInfo videoInfo) {
        this.videoInfo = videoInfo;
        if (videoInfo != null && videoInfo.getThumbnailUrl() != null) {
            ImageUtil.getCachedTextureIfReady(videoInfo.getThumbnailUrl());
        }
    }

    public BlockPos getBlockPos() {
        if (blockPos == null) {
            blockPos = new BlockPos(x, y, z);
        }
        return blockPos;
    }

    @Nullable
    public Identifier getStaticTexture() {
        return ImageUtil.getCachedTextureIfReady(staticTextureUrl);
    }

    @Nullable
    public Identifier getActiveTexture() {
        return ImageUtil.getCachedTextureIfReady(activeTextureUrl);
    }

    @Nullable
    public Identifier getThumbnailTexture() {
        return videoInfo != null ? ImageUtil.getCachedTextureIfReady(videoInfo.getThumbnailUrl()) : null;
    }

    public void placeBlockIfLoaded() {
        // Rendered directly via WorldScreenRenderer without overwriting world blocks
    }

    public void unregister() {
        // Rendered directly via WorldScreenRenderer without overwriting world blocks
    }

    @Override
    public PreviewScreen fromBytes(FriendlyByteBuf buf) {
        x = buf.readInt();
        y = buf.readInt();
        z = buf.readInt();
        facing = buf.readUtf(32767);
        staticTextureUrl = buf.readUtf(32767);
        activeTextureUrl = buf.readUtf(32767);
        blockPos = new BlockPos(x, y, z);
        return this;
    }

    @Override
    public void toBytes(FriendlyByteBuf buf) {
        throw new UnsupportedOperationException("Not implemented on client");
    }

}
