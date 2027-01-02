package com.drigohhh.megusmporigins.block.inkling;

import com.drigohhh.megusmporigins.inkling.Darken;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

// A tinta que o Inkling endurece por cima da lava (Darken): dá para andar em cima. Só entra no lugar de uma fonte de lava e
// volta a ser ela sozinha quando a área de tinta vai embora (mesmo depois de o servidor cair).
public class HardInkBlock extends Block {
    private static final int CHECK_TICKS = 40;

    public HardInkBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        level.scheduleTick(pos, this, CHECK_TICKS + level.random.nextInt(CHECK_TICKS));
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (Darken.holdsHardInk(level, pos)) {
            level.scheduleTick(pos, this, CHECK_TICKS + random.nextInt(CHECK_TICKS));
        } else {
            level.setBlockAndUpdate(pos, Blocks.LAVA.defaultBlockState());
        }
    }
}
