package com.drigohhh.megusmporigins.entity.darkslayer;

import com.drigohhh.megusmporigins.darkslayer.DarkSlayer;
import com.drigohhh.megusmporigins.darkslayer.IllusoryBlades;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.darkslayer.DarkSlayerRegistry;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

// Lâmina Ilusória arremessada (ver IllusoryBlades): uma adaga azul espectral, com metade do tamanho de uma espada.
// - HOVER: surge sobre o ombro do Dark Slayer, já apontada para a mira, e se materializa por 3 ticks;
// - FLYING: voa reta e rápida até 24 blocos (puxando de leve para o alvo que estava na mira);
// - STUCK_ENTITY: acertou um mob ou jogador (2 de dano) e ficou cravada nele: por 10s se marcou o alvo para o teleporte,
//   senão só um instante. A posição e a direção vão em relação ao corpo do alvo (o cliente a desenha presa nele);
// - STUCK_BLOCK: cravada num bloco por 1,5s;
// - FADING: some se desfazendo.
// O desenho é do cliente (IllusoryBladeRenderer); não fica salva no mundo.
public class IllusoryBladeEntity extends Entity {
    public static final byte HOVER = 0;
    public static final byte FLYING = 1;
    public static final byte STUCK_ENTITY = 2;
    public static final byte STUCK_BLOCK = 3;
    public static final byte FADING = 4;

    public static final int HOVER_TICKS = 3;
    public static final int FADE_TICKS = 6;
    public static final double SPEED = 2.4;
    public static final float LENGTH = 0.65f;
    private static final int STUCK_BLOCK_TICKS = 30;
    private static final int UNMARKED_STICK_TICKS = 6;
    // Quanto ela vira por tick para o alvo que estava na mira (em radianos)
    private static final double HOMING = Math.toRadians(6.0);

    private static final EntityDataAccessor<Byte> DATA_STATE =
            SynchedEntityData.defineId(IllusoryBladeEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> DATA_TARGET =
            SynchedEntityData.defineId(IllusoryBladeEntity.class, EntityDataSerializers.INT);
    // A direção da ponta (no mundo; cravada num alvo, em relação ao corpo dele) e, cravada, onde ela está no corpo
    private static final EntityDataAccessor<Vector3f> DATA_DIR =
            SynchedEntityData.defineId(IllusoryBladeEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Vector3f> DATA_OFFSET =
            SynchedEntityData.defineId(IllusoryBladeEntity.class, EntityDataSerializers.VECTOR3);

    @Nullable
    private UUID owner;
    @Nullable
    private LivingEntity homingTarget;
    @Nullable
    private LivingEntity stuckIn;
    private int stateTicks;
    private int stuckTicksLeft;
    private double traveled;
    private double maxTravel = IllusoryBlades.RANGE;
    // Só no cliente: o tickCount em que o estado atual começou (para as animações)
    private int clientStateStart;

    public IllusoryBladeEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    // Surge sobre o ombro esquerdo (o outro lado da Yamato), um pouco acima, apontada para o ponto mirado
    public static void summon(ServerPlayer owner, DarkSlayer.Aim aim) {
        ServerLevel level = owner.serverLevel();
        IllusoryBladeEntity blade = new IllusoryBladeEntity(DarkSlayerRegistry.ILLUSORY_BLADE.get(), level);
        blade.owner = owner.getUUID();
        blade.homingTarget = aim.target();
        double yaw = Math.toRadians(owner.getYRot());
        Vec3 left = new Vec3(Math.cos(yaw), 0.0, Math.sin(yaw));
        double side = 0.45 + owner.getRandom().nextDouble() * 0.35;
        double lift = 0.25 + owner.getRandom().nextDouble() * 0.35;
        Vec3 start = owner.getEyePosition().add(left.scale(side)).add(0.0, lift, 0.0)
                .add(owner.getLookAngle().scale(0.3));
        Vec3 dir = aim.point().subtract(start);
        if (dir.lengthSqr() < 1.0E-4) {
            dir = owner.getLookAngle();
        }
        dir = dir.normalize();
        blade.setPos(start);
        blade.setDir(dir);
        blade.maxTravel = IllusoryBlades.RANGE + start.distanceTo(owner.getEyePosition());
        level.addFreshEntity(blade);
        level.sendParticles(DarkSlayer.CYAN_DUST, start.x, start.y, start.z, 6, 0.12, 0.12, 0.12, 0.0);
        level.playSound(null, start.x, start.y, start.z, SoundEvents.AMETHYST_CLUSTER_PLACE, SoundSource.PLAYERS, 0.7f, 1.7f);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_STATE, HOVER);
        builder.define(DATA_TARGET, -1);
        builder.define(DATA_DIR, new Vector3f(0.0f, 0.0f, 1.0f));
        builder.define(DATA_OFFSET, new Vector3f());
    }

    public byte state() {
        return this.entityData.get(DATA_STATE);
    }

    public Vec3 dir() {
        return new Vec3(this.entityData.get(DATA_DIR));
    }

    public Vec3 stuckOffset() {
        return new Vec3(this.entityData.get(DATA_OFFSET));
    }

    public int stuckTargetId() {
        return this.entityData.get(DATA_TARGET);
    }

    // Só no cliente: há quantos ticks o estado atual começou
    public int clientStateAge() {
        return this.tickCount - this.clientStateStart;
    }

    private void setDir(Vec3 dir) {
        this.entityData.set(DATA_DIR, dir.toVector3f());
    }

    private void setState(byte state) {
        this.entityData.set(DATA_STATE, state);
        this.stateTicks = 0;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_STATE.equals(key)) {
            this.clientStateStart = this.tickCount;
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            clientTick();
            return;
        }
        ServerPlayer owner = owner();
        if (owner == null) {
            discard();
            return;
        }
        this.stateTicks++;
        switch (state()) {
            case HOVER -> {
                if (this.stateTicks >= HOVER_TICKS) {
                    setState(FLYING);
                    playSound(SoundEvents.TRIDENT_THROW.value(), 0.6f, 1.8f);
                }
            }
            case FLYING -> fly(owner);
            case STUCK_ENTITY -> {
                if (this.stuckIn == null || !this.stuckIn.isAlive() || this.stuckIn.level() != this.level()
                        || --this.stuckTicksLeft <= 0) {
                    release();
                } else {
                    followStuckTarget();
                }
            }
            case STUCK_BLOCK -> {
                if (this.stateTicks >= STUCK_BLOCK_TICKS) {
                    release();
                }
            }
            default -> {
                if (this.stateTicks >= FADE_TICKS) {
                    discard();
                }
            }
        }
    }

    @Nullable
    private ServerPlayer owner() {
        if (this.owner == null || this.level().getServer() == null) {
            return null;
        }
        ServerPlayer player = this.level().getServer().getPlayerList().getPlayer(this.owner);
        return player != null && player.level() == this.level() ? player : null;
    }

    // ===== O voo =====

    private void fly(ServerPlayer owner) {
        Vec3 dir = dir();
        if (this.homingTarget != null && this.homingTarget.isAlive() && this.homingTarget.level() == this.level()) {
            Vec3 wanted = this.homingTarget.getBoundingBox().getCenter().subtract(position()).normalize();
            double angle = Math.acos(Mth.clamp(dir.dot(wanted), -1.0, 1.0));
            // Só corrige o que está à frente (não dá meia-volta atrás de quem já passou)
            if (angle > 1.0E-3 && angle < Math.PI / 2) {
                double t = Math.min(1.0, HOMING / angle);
                dir = dir.scale(1.0 - t).add(wanted.scale(t)).normalize();
                setDir(dir);
            }
        }
        Vec3 from = position();
        Vec3 to = from.add(dir.scale(SPEED));
        BlockHitResult block = this.level().clip(new ClipContext(from, to.add(dir.scale(LENGTH / 2)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        boolean hitBlock = block.getType() != HitResult.Type.MISS;
        Vec3 end = hitBlock ? block.getLocation() : to;
        LivingEntity target = findTarget(owner, from, end.add(dir.scale(hitBlock ? 0.0 : LENGTH / 2)));
        if (target != null) {
            hitEntity(owner, target, dir);
            return;
        }
        if (hitBlock) {
            setPos(block.getLocation().subtract(dir.scale(LENGTH * 0.3)));
            setState(STUCK_BLOCK);
            ServerLevel level = (ServerLevel) this.level();
            Vec3 at = block.getLocation();
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 6, 0.1, 0.1, 0.1, 0.15);
            level.sendParticles(DarkSlayer.CYAN_DUST, at.x, at.y, at.z, 6, 0.15, 0.15, 0.15, 0.0);
            playSound(SoundEvents.TRIDENT_HIT_GROUND, 0.7f, 1.6f);
            playSound(SoundEvents.AMETHYST_BLOCK_HIT, 0.8f, 1.4f);
            return;
        }
        setPos(to);
        this.traveled += SPEED;
        if (this.traveled >= this.maxTravel) {
            release();
        }
    }

    // O inimigo mais perto no caminho deste tick (aliados e o próprio dono são atravessados)
    @Nullable
    private LivingEntity findTarget(ServerPlayer owner, Vec3 from, Vec3 to) {
        LivingEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Entity candidate : this.level().getEntities(this, new AABB(from, to).inflate(1.0),
                entity -> entity instanceof LivingEntity living && MediadorAllies.isHarmableFoe(owner, living))) {
            AABB box = candidate.getBoundingBox().inflate(0.2);
            double distance;
            if (box.contains(from)) {
                distance = 0.0;
            } else {
                Optional<Vec3> hit = box.clip(from, to);
                if (hit.isEmpty()) {
                    continue;
                }
                distance = from.distanceToSqr(hit.get());
            }
            if (distance < bestDistance) {
                bestDistance = distance;
                best = (LivingEntity) candidate;
            }
        }
        return best;
    }

    private void hitEntity(ServerPlayer owner, LivingEntity target, Vec3 dir) {
        ServerLevel level = (ServerLevel) this.level();
        // Crava na superfície do alvo, na linha do voo
        AABB box = target.getBoundingBox();
        Vec3 from = position().subtract(dir.scale(SPEED));
        Vec3 surface = box.clip(from, from.add(dir.scale(SPEED * 3))).orElse(box.getCenter());
        boolean hurt = DarkSlayer.strike(target, DarkSlayer.damage(owner, DarkSlayer.ILLUSORY_BLADE_DAMAGE, this),
                IllusoryBlades.BLADE_DAMAGE);
        level.sendParticles(ParticleTypes.ENCHANTED_HIT, surface.x, surface.y, surface.z, 8, 0.15, 0.15, 0.15, 0.2);
        level.sendParticles(DarkSlayer.CYAN_DUST, surface.x, surface.y, surface.z, 8, 0.15, 0.15, 0.15, 0.0);
        playSound(SoundEvents.TRIDENT_HIT, 0.8f, 1.7f);
        playSound(SoundEvents.AMETHYST_BLOCK_HIT, 0.9f, 1.5f);
        boolean marked = hurt && IllusoryBlades.onBladeHit(owner, target, this);

        // A posição e a direção no corpo do alvo: o cliente gira junto com ele
        double yaw = Math.toRadians(target.yBodyRot);
        Vec3 offset = surface.add(dir.scale(LENGTH * 0.2)).subtract(target.position()).yRot((float) yaw);
        Vec3 localDir = dir.yRot((float) yaw);
        this.entityData.set(DATA_OFFSET, offset.toVector3f());
        setDir(localDir);
        this.entityData.set(DATA_TARGET, target.getId());
        this.stuckIn = target;
        this.stuckTicksLeft = marked ? IllusoryBlades.MARK_TICKS + 20 : UNMARKED_STICK_TICKS;
        setState(STUCK_ENTITY);
        followStuckTarget();
    }

    private void followStuckTarget() {
        if (this.stuckIn == null) {
            return;
        }
        double yaw = Math.toRadians(this.stuckIn.yBodyRot);
        Vec3 offset = stuckOffset().yRot((float) -yaw);
        setPos(this.stuckIn.position().add(offset));
    }

    // Some se desfazendo (fim do voo, do tempo cravada ou da marca)
    public void release() {
        if (isRemoved() || state() == FADING) {
            return;
        }
        if (state() == STUCK_ENTITY && this.stuckIn != null) {
            // Fica onde estava no corpo do alvo enquanto some, mas em coordenadas do mundo
            double yaw = Math.toRadians(this.stuckIn.yBodyRot);
            setDir(dir().yRot((float) -yaw));
            this.entityData.set(DATA_TARGET, -1);
        }
        setState(FADING);
        if (this.level() instanceof ServerLevel level) {
            level.sendParticles(DarkSlayer.CYAN_DUST, getX(), getY(), getZ(), 5, 0.15, 0.15, 0.15, 0.0);
            level.sendParticles(ParticleTypes.END_ROD, getX(), getY(), getZ(), 2, 0.1, 0.1, 0.1, 0.02);
            playSound(SoundEvents.AMETHYST_CLUSTER_BREAK, 0.4f, 1.6f);
        }
    }

    // ===== Cliente =====

    // Um rastro de brilho azul atrás da lâmina em voo
    private void clientTick() {
        if (state() != FLYING) {
            return;
        }
        Vec3 back = dir().scale(-1.0);
        for (int i = 0; i < 2; i++) {
            double d = this.random.nextDouble() * SPEED;
            this.level().addParticle(DarkSlayer.CYAN_DUST, getX() + back.x * d, getY() + back.y * d, getZ() + back.z * d,
                    0.0, 0.0, 0.0);
        }
    }

    // A caixa de desenho cobre a lâmina inteira e o rastro
    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(SPEED);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 96.0 * 96.0;
    }

    @Override
    public SoundSource getSoundSource() {
        return SoundSource.PLAYERS;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
