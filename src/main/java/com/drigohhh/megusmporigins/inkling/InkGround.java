package com.drigohhh.megusmporigins.inkling;

import com.drigohhh.megusmporigins.block.inkling.InkWallBlock;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

// Por onde a tinta escorre (InkZone): o chão é qualquer bloco com a parte de cima quase inteira (terra, lajes, escadas,
// baús, folhas...). Cercas, grades e portas não seguram a tinta: ela passa por baixo. De uma coluna para a do lado ela sobe
// até CLIMB blocos e desce até DROP. Na água ela não pega; lava e fogo a queimam.
public final class InkGround {
    public static final int NONE = Integer.MIN_VALUE;
    private static final int CLIMB = 3;
    private static final int DROP = 12;
    private static final double MIN_WIDTH = 0.75;

    private InkGround() {}

    public static boolean isFloor(BlockGetter level, BlockPos pos, BlockState state) {
        if (state.isAir() || state.getBlock() instanceof InkWallBlock) {
            return false;
        }
        VoxelShape shape = state.getCollisionShape(level, pos);
        if (shape == Shapes.block()) {
            return true;
        }
        if (shape.isEmpty()) {
            return false;
        }
        AABB bounds = shape.bounds();
        return bounds.getXsize() >= MIN_WIDTH && bounds.getZsize() >= MIN_WIDTH && bounds.maxY <= 1.001;
    }

    // O que queima a tinta
    public static boolean isHeat(BlockState state) {
        return state.is(BlockTags.FIRE) || state.getFluidState().is(FluidTags.LAVA);
    }

    // O chão da coluna (x, z) para quem vem de um chão na altura from: o Y do bloco, ou NONE. O calor que achar no caminho
    // entra em heat
    static int floorFrom(BlockGetter level, int x, int z, int from, LongSet heat) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, from + 1, z);
        BlockState state = level.getBlockState(pos);
        if (isFloor(level, pos, state)) {
            for (int y = from + 2; y <= from + 1 + CLIMB; y++) {
                pos.setY(y);
                state = level.getBlockState(pos);
                if (!isFloor(level, pos, state)) {
                    return isOpen(pos, state, heat) ? y - 1 : NONE;
                }
            }
            return NONE;
        }
        for (int y = from + 1; y >= from - DROP; y--) {
            pos.setY(y);
            state = level.getBlockState(pos);
            if (isFloor(level, pos, state)) {
                return y;
            }
            if (!isOpen(pos, state, heat)) {
                return NONE;
            }
        }
        return NONE;
    }

    private static boolean isOpen(BlockPos pos, BlockState state, LongSet heat) {
        if (isHeat(state)) {
            heat.add(pos.asLong());
            return false;
        }
        return state.getFluidState().isEmpty() || state.getBlock() instanceof InkWallBlock;
    }
}
