package com.cinemamod.fabric.block.render;

import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

public class ScreenBlockEntityRenderState extends BlockEntityRenderState {

    public boolean visible;
    public String facing = "SOUTH";
    public float width = 1.0f;
    public float height = 1.0f;
    @Nullable
    public Identifier browserTexture;
    @Nullable
    public Identifier ambientTexture;
    public float ambientSpreadX;
    public float ambientSpreadY;

}
