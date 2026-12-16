package com.drigohhh.megusmporigins.block.abysswalker;

import com.drigohhh.megusmporigins.registry.abysswalker.AbysswalkerRegistry;
import com.drigohhh.megusmporigins.abysswalker.RiftAnchor;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import org.joml.Vector3f;

import javax.annotation.Nullable;

// Âncora do Rift Anchor: uma placa fina no chão (como um tapete) com a textura animada do topo da âncora de
// renascimento, soltando partículas roxas.
// Qualquer um pode quebrá-la, sempre no tempo do vidro quebrado na mão (~0,45s), sem importar ferramenta, Pressa,
// água ou estar no ar. Não dropa nada e não tem item. Precisa de um bloco embaixo, como o tapete.
// Quando é removida por qualquer motivo, RiftAnchor decide se o dono deve ser avisado.
public class RiftAnchorBlock extends Block implements EntityBlock {
    public static final MapCodec<RiftAnchorBlock> CODEC = simpleCodec(RiftAnchorBlock::new);
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 1, 16);
    // Vidro na mão: dureza 0,3 e sem ferramenta certa exigida, então 1 / 0,3 / 30 por tick = quebra em 9 ticks
    private static final float GLASS_BY_HAND_PROGRESS = 1.0f / 0.3f / 30.0f;
    // Mesmo roxo do anel que aparece enquanto a âncora é fixada (RiftAnchor)
    private static final ParticleOptions PURPLE_DUST = new DustParticleOptions(new Vector3f(0.55f, 0.2f, 0.95f), 1.0f);

    public RiftAnchorBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        return GLASS_BY_HAND_PROGRESS;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return !level.isEmptyBlock(pos.below());
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState, LevelAccessor level,
                                     BlockPos pos, BlockPos neighborPos) {
        return !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState()
                : super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel serverLevel
                && level.getBlockEntity(pos) instanceof RiftAnchorBlockEntity anchor) {
            RiftAnchor.onAnchorRemoved(serverLevel, pos, anchor);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    // Partículas roxas soltas pairando logo acima da superfície e, de vez em quando, o zumbido de portal
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(100) == 0) {
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                    SoundEvents.PORTAL_AMBIENT, SoundSource.BLOCKS, 0.3f, random.nextFloat() * 0.4f + 0.8f, false);
        }
        for (int i = 0; i < 2; i++) {
            level.addParticle(PURPLE_DUST, pos.getX() + 0.1 + random.nextDouble() * 0.8,
                    pos.getY() + 0.1 + random.nextDouble() * 0.4, pos.getZ() + 0.1 + random.nextDouble() * 0.8,
                    0, 0.02, 0);
        }
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RiftAnchorBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide || type != AbysswalkerRegistry.RIFT_ANCHOR_ENTITY.get()) {
            return null;
        }
        return (tickLevel, pos, tickState, blockEntity) ->
                RiftAnchorBlockEntity.serverTick((ServerLevel) tickLevel, pos, tickState, (RiftAnchorBlockEntity) blockEntity);
    }
}
