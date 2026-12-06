package com.cinemamod.fabric.block.render;

import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

public class PreviewScreenBlockEntityRenderState extends BlockEntityRenderState {

    public boolean present;
    public String facing = "SOUTH";
    @Nullable
    public Identifier backgroundTexture;
    @Nullable
    public Identifier thumbnailTexture;
    public String topText = "NOTHING PLAYING";
    public String bottomText = "";

}
