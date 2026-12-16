package com.drigohhh.megusmporigins.block.skyborn;

import com.drigohhh.megusmporigins.registry.skyborn.SkybornRegistry;
import com.drigohhh.megusmporigins.skyborn.WhiteFire;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

// O fogo branco da Skyborn (o Segundo Sol e os raios do Lamento das Nuvens deixam). Como o fogo das almas: dá o dobro do
// dano de fogo de quem está dentro (2 em vez de 1), mas não se espalha, não queima blocos e não acende portais: some sozinho
// entre LIFETIME_MIN e LIFETIME_MAX ticks depois de aparecer (ou se o bloco de baixo sumir). Quem entra nele queima com fogo
// branco (WhiteFire). A textura é a animada das texturas block/white_fire_0 e _1.
public class WhiteFireBlock extends BaseFireBlock {
    public static final MapCodec<WhiteFireBlock> CODEC = simpleCodec(WhiteFireBlock::new);
    private static final int LIFETIME_MIN = 25 * 20;
    private static final int LIFETIME_MAX = 35 * 20;

    public WhiteFireBlock(Properties properties) {
        super(properties, 2.0f);
    }

    @Override
    public MapCodec<WhiteFireBlock> codec() {
        return CODEC;
    }

    @Override
    protected boolean canBurn(BlockState state) {
        return true;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState();
    }

    // Em cima de qualquer face firme
    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockPos below = pos.below();
        return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
    }

    // Só no lugar de ar, em cima de uma face firme
    public static boolean canPlaceAt(Level level, BlockPos pos) {
        return level.getBlockState(pos).isAir()
                && SkybornRegistry.WHITE_FIRE.get().defaultBlockState().canSurvive(level, pos);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction facing, BlockState facingState, LevelAccessor level,
                                     BlockPos currentPos, BlockPos facingPos) {
        return this.canSurvive(state, level, currentPos) ? state : Blocks.AIR.defaultBlockState();
    }

    // Sem o onPlace do fogo vanilla (que acende portais do Nether): só agenda o fim
    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean isMoving) {
        if (!oldState.is(state.getBlock())) {
            level.scheduleTick(pos, this, LIFETIME_MIN + level.getRandom().nextInt(LIFETIME_MAX - LIFETIME_MIN + 1));
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        level.removeBlock(pos, false);
    }

    // O do vanilla (pega fogo por 8s e leva o dano de dentro do fogo), e o fogo dele vira branco
    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        super.entityInside(state, level, pos, entity);
        if (!level.isClientSide && entity instanceof LivingEntity living && living.getRemainingFireTicks() > 0) {
            WhiteFire.mark(living);
        }
    }

    // As chamas brancas subindo, além da fumaça e do som do fogo vanilla
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        super.animateTick(state, level, pos, random);
        if (random.nextInt(3) == 0) {
            level.addParticle(SkybornRegistry.WHITE_FLAME.get(), pos.getX() + random.nextDouble(),
                    pos.getY() + 0.2 + random.nextDouble() * 0.6, pos.getZ() + random.nextDouble(), 0.0, 0.03, 0.0);
        }
    }
}
