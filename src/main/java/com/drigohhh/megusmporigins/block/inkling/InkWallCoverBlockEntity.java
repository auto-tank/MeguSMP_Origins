package com.drigohhh.megusmporigins.block.inkling;

import com.drigohhh.megusmporigins.registry.inkling.InklingRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

// O que havia no lugar da parede de tinta. Salvo com o chunk: a planta volta mesmo se o servidor cair com a zona fechada
public class InkWallCoverBlockEntity extends BlockEntity {
    private BlockState before = Blocks.AIR.defaultBlockState();

    public InkWallCoverBlockEntity(BlockPos pos, BlockState state) {
        super(InklingRegistry.INK_WALL_COVER_ENTITY.get(), pos, state);
    }

    public void remember(BlockState state) {
        this.before = state;
        setChanged();
    }

    public BlockState remembered() {
        return this.before;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("before", NbtUtils.writeBlockState(this.before));
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        this.before = NbtUtils.readBlockState(registries.lookupOrThrow(Registries.BLOCK), tag.getCompound("before"));
    }
}
