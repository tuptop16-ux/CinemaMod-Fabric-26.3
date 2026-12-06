package com.cinemamod.fabric.block;

import com.cinemamod.fabric.CinemaMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

public class PreviewScreenBlock extends Block implements EntityBlock {

    public static Identifier IDENT;
    public static PreviewScreenBlock PREVIEW_SCREEN_BLOCK;

    public PreviewScreenBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PreviewScreenBlockEntity(pos, state);
    }

    public static void register() {
        IDENT = Identifier.fromNamespaceAndPath(CinemaMod.MODID, "preview_screen");
        ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, IDENT);
        BlockBehaviour.Properties props = BlockBehaviour.Properties.of()
                .noCollision()
                .noOcclusion()
                .strength(-1.0f, 3600000.0f)
                .noLootTable()
                .setId(key);
        PREVIEW_SCREEN_BLOCK = new PreviewScreenBlock(props);
        Registry.register(BuiltInRegistries.BLOCK, key, PREVIEW_SCREEN_BLOCK);
    }

}
