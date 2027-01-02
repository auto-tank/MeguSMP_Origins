package com.drigohhh.megusmporigins.entity.inkling;

import com.drigohhh.megusmporigins.block.inkling.InkWallBlock;
import com.drigohhh.megusmporigins.inkling.InkCreature;
import com.drigohhh.megusmporigins.inkling.InkFusion;
import com.drigohhh.megusmporigins.inkling.InkTide;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.inkling.InklingRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

// A onda do Tsunami de Tinta (InkTide): uma parede de tinta de LANES blocos de largura e HEIGHT de altura, que anda reto,
// SPEED blocos por tick, por LIFE_TICKS.
// - É feita de faixas de um bloco: cada uma acompanha o chão do seu caminho (sobe até CLIMB blocos, escorre nas quedas) e
//   se desfaz sozinha se bater num paredão. O servidor e o cliente andam as faixas com a mesma conta, cada um no seu mundo.
// - Só o servidor acerta alguém: cada inimigo uma vez só, com InkTide.hit. Passa pelas paredes de tinta e pelos aliados.
// O desenho é do cliente (client/InkWaveRenderer); não fica salva no mundo.
public class InkWaveEntity extends Entity {
    public static final int LANES = 17;
    public static final float HEIGHT = 6.0f;
    public static final double SPEED = 0.75;
    public static final int LIFE_TICKS = 75;
    private static final int RISE_TICKS = 8;
    private static final int FALL_TICKS = 14;
    private static final int CLIMB = 5;
    private static final int DROP = 8;
    private static final float STEP_UP = 1.1f;
    private static final float STEP_DOWN = 0.8f;
    private static final double REACH_AHEAD = 1.3;
    private static final double REACH_BEHIND = 1.6;

    private static final EntityDataAccessor<Float> DATA_YAW =
            SynchedEntityData.defineId(InkWaveEntity.class, EntityDataSerializers.FLOAT);

    // O chão de cada faixa (e o do tick anterior, para o desenho); NaN = a faixa se desfez
    private final float[] ground = new float[LANES];
    private final float[] groundOld = new float[LANES];
    private boolean started;

    // Só no servidor
    @Nullable
    private UUID owner;
    private final Set<UUID> hit = new HashSet<>();

    public InkWaveEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.noCulling = true;
    }

    public static InkWaveEntity create(ServerPlayer owner) {
        InkWaveEntity wave = new InkWaveEntity(InklingRegistry.INK_WAVE.get(), owner.level());
        wave.owner = owner.getUUID();
        wave.entityData.set(DATA_YAW, Mth.wrapDegrees(owner.getYRot()));
        Vec3 start = owner.position().add(wave.direction().scale(1.5));
        wave.moveTo(start.x, start.y, start.z, owner.getYRot(), 0.0f);
        return wave;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_YAW, 0.0f);
    }

    // ===== Consultas (o desenho usa) =====

    public float yaw() {
        return this.entityData.get(DATA_YAW);
    }

    public Vec3 direction() {
        return Vec3.directionFromRotation(0.0f, yaw());
    }

    // Para a direita de quem a lançou
    private Vec3 side() {
        Vec3 direction = direction();
        return new Vec3(-direction.z, 0.0, direction.x);
    }

    public boolean isLaneUp(int lane) {
        return this.started && !Float.isNaN(this.ground[lane]);
    }

    public float laneGround(int lane, float partialTick) {
        return Mth.lerp(partialTick, this.groundOld[lane], this.ground[lane]);
    }

    // De 0 a 1: ela se ergue no começo e desaba no fim
    public float rise(float partialTick) {
        float age = this.tickCount + partialTick;
        return Mth.clamp(Math.min(age / RISE_TICKS, (LIFE_TICKS - age) / FALL_TICKS), 0.0f, 1.0f);
    }

    // A altura de cada faixa: as pontas são mais baixas
    public static float laneHeight(int lane) {
        float off = Math.abs(lane - (LANES - 1) / 2.0f) / (LANES / 2.0f);
        return HEIGHT * (1.0f - 0.55f * off * off * off);
    }

    // ===== Andar =====

    @Override
    public void tick() {
        super.tick();
        if (!this.started) {
            this.started = true;
            Arrays.fill(this.ground, (float) getY());
            Arrays.fill(this.groundOld, (float) getY());
        }
        if (this.tickCount > LIFE_TICKS) {
            if (!level().isClientSide) {
                discard();
            }
            return;
        }
        Vec3 direction = direction();
        setPos(position().add(direction.scale(SPEED)));
        boolean anyUp = moveLanes();
        if (level() instanceof ServerLevel level) {
            if (!anyUp) {
                discard();
                return;
            }
            sweep(level, direction);
        } else {
            spray();
        }
    }

    // O cliente anda a onda sozinho: as posições do servidor só chegariam atrasadas
    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {}

    private boolean moveLanes() {
        Vec3 side = side();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        boolean anyUp = false;
        for (int lane = 0; lane < LANES; lane++) {
            this.groundOld[lane] = this.ground[lane];
            if (Float.isNaN(this.ground[lane])) {
                continue;
            }
            double off = lane - (LANES - 1) / 2.0;
            float y = floorAt(pos, Mth.floor(getX() + side.x * off), Mth.floor(getZ() + side.z * off), this.ground[lane]);
            if (Float.isNaN(y)) {
                this.ground[lane] = Float.NaN;
                continue;
            }
            this.ground[lane] = y > this.ground[lane] ? Math.min(y, this.ground[lane] + STEP_UP)
                    : Math.max(y, this.ground[lane] - STEP_DOWN);
            anyUp = true;
        }
        return anyUp;
    }

    // O topo do chão daquela coluna para quem vem da altura from; NaN = um paredão
    private float floorAt(BlockPos.MutableBlockPos pos, int x, int z, float from) {
        int start = Mth.floor(from + 0.01f);
        if (isSolid(pos.set(x, start, z))) {
            for (int y = start + 1; y <= start + CLIMB; y++) {
                if (!isSolid(pos.set(x, y, z))) {
                    return y;
                }
            }
            return Float.NaN;
        }
        for (int y = start - 1; y >= start - DROP; y--) {
            if (isSolid(pos.set(x, y, z)) || !level().getFluidState(pos).isEmpty()) {
                return y + 1;
            }
        }
        return start - DROP;
    }

    private boolean isSolid(BlockPos pos) {
        BlockState state = level().getBlockState(pos);
        return !state.isAir() && !(state.getBlock() instanceof InkWallBlock)
                && state.isCollisionShapeFullBlock(level(), pos);
    }

    // ===== Acertar =====

    private void sweep(ServerLevel level, Vec3 direction) {
        ServerPlayer caster = this.owner == null ? null : level.getServer().getPlayerList().getPlayer(this.owner);
        if (caster == null || caster.level() != level) {
            discard();
            return;
        }
        Vec3 side = side();
        float rise = rise(0.0f);
        AABB area = new AABB(position(), position()).inflate(LANES / 2.0 + 2.0, HEIGHT + 20.0, LANES / 2.0 + 2.0);
        for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, area, living -> !this.hit.contains(living.getUUID())
                && !(living instanceof InkCreature) && !(living instanceof Player fused && InkFusion.isInside(fused))
                && MediadorAllies.isHarmableFoe(caster, living))) {
            Vec3 to = living.position().subtract(position());
            double half = living.getBbWidth() / 2.0;
            double ahead = to.dot(direction);
            int lane = Math.round((float) (to.dot(side) + (LANES - 1) / 2.0));
            if (ahead > REACH_AHEAD + half || ahead < -REACH_BEHIND - half || lane < 0 || lane >= LANES || !isLaneUp(lane)
                    || living.getY() > this.ground[lane] + laneHeight(lane) * rise
                    || living.getY() + living.getBbHeight() < this.ground[lane] - 1.0) {
                continue;
            }
            this.hit.add(living.getUUID());
            InkTide.hit(this, living, caster, direction);
        }
        if (this.tickCount % 5 == 0) {
            level.playSound(null, getX(), getY() + 1.0, getZ(), SoundEvents.GENERIC_SWIM, SoundSource.PLAYERS, 2.5f,
                    0.45f + this.random.nextFloat() * 0.15f);
        }
    }

    // ===== Só no cliente =====

    // A espuma: tinta espirrando da crista e do pé da onda
    private void spray() {
        Vec3 direction = direction();
        Vec3 side = side();
        float rise = rise(0.0f);
        for (int lane = 0; lane < LANES; lane++) {
            if (!isLaneUp(lane) || this.random.nextInt(3) != 0) {
                continue;
            }
            double off = lane - (LANES - 1) / 2.0 + this.random.nextDouble() - 0.5;
            boolean crest = this.random.nextBoolean();
            double ahead = crest ? 1.2 : 0.9;
            double up = crest ? laneHeight(lane) * rise : 0.2;
            level().addParticle(ParticleTypes.SQUID_INK, getX() + side.x * off + direction.x * ahead,
                    this.ground[lane] + up, getZ() + side.z * off + direction.z * ahead,
                    direction.x * 0.18 + this.random.nextGaussian() * 0.03, crest ? 0.05 : 0.1,
                    direction.z * 0.18 + this.random.nextGaussian() * 0.03);
        }
    }

    // ===== O resto do vanilla que não vale para ela =====

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 160.0 * 160.0;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
