package com.cinemamod.fabric.block;

import com.cinemamod.fabric.CinemaMod;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class PreviewScreenBlockEntity extends BlockEntity {

    public static Identifier IDENT;
    public static BlockEntityType<PreviewScreenBlockEntity> PREVIEW_SCREEN_BLOCK_ENTITY;

    public PreviewScreenBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public PreviewScreenBlockEntity(BlockPos pos, BlockState state) {
        super(PREVIEW_SCREEN_BLOCK_ENTITY, pos, state);
    }

    public static void register() {
        IDENT = Identifier.fromNamespaceAndPath(CinemaMod.MODID, "preview_screen_block_entity");
        PREVIEW_SCREEN_BLOCK_ENTITY = FabricBlockEntityTypeBuilder
                .create(PreviewScreenBlockEntity::new, PreviewScreenBlock.PREVIEW_SCREEN_BLOCK)
                .build();
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, IDENT, PREVIEW_SCREEN_BLOCK_ENTITY);
    }

}
