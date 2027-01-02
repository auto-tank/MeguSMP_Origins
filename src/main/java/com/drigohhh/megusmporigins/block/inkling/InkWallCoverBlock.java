package com.drigohhh.megusmporigins.block.inkling;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

// A parede de tinta no lugar de uma planta: igual à outra, mas guarda qual era (InkWallCoverBlockEntity)
public class InkWallCoverBlock extends InkWallBlock implements EntityBlock {
    public InkWallCoverBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new InkWallCoverBlockEntity(pos, state);
    }
}
