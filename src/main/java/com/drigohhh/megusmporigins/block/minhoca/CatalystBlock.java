package com.drigohhh.megusmporigins.block.minhoca;

import com.drigohhh.megusmporigins.minhoca.CatalystTier;
import com.drigohhh.megusmporigins.minhoca.Catalysts;
import com.drigohhh.megusmporigins.registry.minhoca.MinhocaRegistry;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

// O catalisador espacial no mundo (inspirado nos Pylons do Terraria): um cristal roxo num pedestal. ACTIVE = já estabilizou:
// o cristal acende. As regras (dona, limite, alcance) ficam em Catalysts.
public class CatalystBlock extends BaseEntityBlock {
    public static final BooleanProperty ACTIVE = BlockStateProperties.LIT;
    private static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 16, 13);

    private final CatalystTier tier;
    private final MapCodec<CatalystBlock> codec;

    public CatalystBlock(CatalystTier tier, Properties properties) {
        super(properties);
        this.tier = tier;
        this.codec = simpleCodec(copy -> new CatalystBlock(tier, copy));
        registerDefaultState(this.stateDefinition.any().setValue(ACTIVE, false));
    }

    public CatalystTier tier() {
        return this.tier;
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return this.codec;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(ACTIVE);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    // Quem quebrou fica anotado para o onRemove, que vem logo depois
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (level.getBlockEntity(pos) instanceof CatalystBlockEntity catalyst) {
            catalyst.setBreaker(player.getUUID());
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel server
                && level.getBlockEntity(pos) instanceof CatalystBlockEntity catalyst) {
            Catalysts.onRemoved(server, pos, this.tier, catalyst.owner(), catalyst.breaker());
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        boolean active = state.getValue(ACTIVE);
        for (int i = 0; i < (active ? 2 : 1); i++) {
            level.addParticle(active ? ParticleTypes.PORTAL : ParticleTypes.ENCHANT, pos.getX() + 0.5, pos.getY() + 0.9,
                    pos.getZ() + 0.5, (random.nextDouble() - 0.5) * 1.5, random.nextDouble() * 0.6 - 0.3,
                    (random.nextDouble() - 0.5) * 1.5);
        }
        if (active && random.nextInt(60) == 0) {
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.AMETHYST_BLOCK_CHIME,
                    SoundSource.BLOCKS, 0.5f, 0.6f + random.nextFloat() * 0.3f, false);
        }
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CatalystBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide || state.getValue(ACTIVE) ? null
                : createTickerHelper(type, MinhocaRegistry.CATALYST_ENTITY.get(), CatalystBlockEntity::serverTick);
    }
}
