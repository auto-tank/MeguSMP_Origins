package com.drigohhh.megusmporigins.mediador;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;

// O caminho da investida do Fóton (ver Photon), calculado do mesmo jeito no servidor e no cliente (que é quem anda,
// para a investida sair lisa): em linha reta para onde ele olha, 18 blocos em 0,7s. A luz atravessa as estruturas
// vazadas (cercas, portões de cerca, grades, vidros finos, muros e correntes), desliza no chão e no teto e para no
// primeiro bloco que não é vazado. Nenhum bloco muda.
public final class PhotonPath {
    public static final double LENGTH = 18.0;
    public static final int TICKS = 14;
    // Menos que isso não vale a investida (olhando para o chão, encostado numa parede): nada acontece
    public static final double MIN_LENGTH = 1.0;
    private static final int SAMPLES_PER_TICK = 6;
    private static final double SAMPLE = LENGTH / TICKS / SAMPLES_PER_TICK;

    public static final int FREE = 0;
    public static final int THROUGH = 1;
    public static final int BLOCKED = 2;

    private PhotonPath() {}

    public static boolean passable(BlockState state) {
        Block block = state.getBlock();
        // IronBarsBlock também é a classe dos vidros finos (coloridos ou não)
        return block instanceof FenceBlock || block instanceof FenceGateBlock || block instanceof WallBlock
                || block instanceof IronBarsBlock || block instanceof ChainBlock;
    }

    // As posições de cada tick da investida, saindo de start na direção dir. A última é sempre um lugar onde o corpo
    // cabe inteiro (sem nem encostar num vazado). Vazia se não der para andar nem MIN_LENGTH
    public static List<Vec3> trace(Entity entity, Vec3 start, Vec3 dir) {
        EntityDimensions size = entity.getDimensions(entity.getPose());
        Vec3 step = dir.normalize().scale(SAMPLE);
        List<Vec3> samples = new ArrayList<>();
        Vec3 pos = start;
        int lastFree = -1;
        for (int i = 0; i < TICKS * SAMPLES_PER_TICK; i++) {
            Vec3 next = pos.add(step);
            int hit = hitAt(entity, size, next);
            if (hit == BLOCKED) {
                // Chão ou teto: segue deslizando só na horizontal
                Vec3 flat = new Vec3(step.x, 0.0, step.z);
                if (flat.lengthSqr() < 1.0E-6) {
                    break;
                }
                next = pos.add(flat);
                hit = hitAt(entity, size, next);
                if (hit == BLOCKED) {
                    break;
                }
            }
            pos = next;
            samples.add(pos);
            if (hit == FREE) {
                lastFree = samples.size() - 1;
            }
        }
        if (lastFree < 0 || samples.get(lastFree).distanceTo(start) < MIN_LENGTH) {
            return List.of();
        }
        List<Vec3> points = new ArrayList<>();
        for (int i = SAMPLES_PER_TICK - 1; i < lastFree; i += SAMPLES_PER_TICK) {
            points.add(samples.get(i));
        }
        points.add(samples.get(lastFree));
        return points;
    }

    public static int hitAt(Entity entity, Vec3 pos) {
        return hitAt(entity, entity.getDimensions(entity.getPose()), pos);
    }

    // FREE: o corpo cabe; THROUGH: só encosta em vazados; BLOCKED: entra num bloco que não é vazado (ou sai da borda)
    private static int hitAt(Entity entity, EntityDimensions size, Vec3 pos) {
        Level level = entity.level();
        if (!level.getWorldBorder().isWithinBounds(pos.x, pos.z)) {
            return BLOCKED;
        }
        AABB box = size.makeBoundingBox(pos);
        VoxelShape body = Shapes.create(box);
        CollisionContext context = CollisionContext.of(entity);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int result = FREE;
        // Uma camada abaixo: cercas e muros sobem meio bloco acima do bloco deles
        for (int x = Mth.floor(box.minX); x <= Mth.floor(box.maxX); x++) {
            for (int y = Mth.floor(box.minY) - 1; y <= Mth.floor(box.maxY); y++) {
                for (int z = Mth.floor(box.minZ); z <= Mth.floor(box.maxZ); z++) {
                    cursor.set(x, y, z);
                    BlockState state = level.getBlockState(cursor);
                    if (state.isAir()) {
                        continue;
                    }
                    VoxelShape shape = state.getCollisionShape(level, cursor, context);
                    if (shape.isEmpty() || !Shapes.joinIsNotEmpty(shape.move(x, y, z), body, BooleanOp.AND)) {
                        continue;
                    }
                    if (!passable(state)) {
                        return BLOCKED;
                    }
                    result = THROUGH;
                }
            }
        }
        return result;
    }
}
