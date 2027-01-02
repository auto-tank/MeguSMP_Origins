package com.drigohhh.megusmporigins.entity.inkling;

import com.drigohhh.megusmporigins.inkling.InkCreature;
import com.drigohhh.megusmporigins.inkling.InkSoldiers;
import com.drigohhh.megusmporigins.registry.inkling.InklingRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

// O bicho de tinta, a sorte rara dos Soldados de Tinta (InkSoldiers). São três tipos de entidade com a mesma classe: o
// boneco de neve (anda), o ghast e o dragão (voam em volta do alvo). Todos atiram bolas de tinta (InkBallEntity), que não
// causam dano e dão um efeito ruim sorteado. Como os clones, têm 1 de vida e somem com a área.
public class InkBeastEntity extends PathfinderMob implements InkCreature {
    private static final int THINK_TICKS = 10;
    private static final double RANGE = 26.0;
    private static final double WALK_UNTIL = 9.0;
    private static final double STRAY = 30.0;

    private static final EntityDataAccessor<Optional<UUID>> DATA_OWNER =
            SynchedEntityData.defineId(InkBeastEntity.class, EntityDataSerializers.OPTIONAL_UUID);

    private int zoneId;
    private int reload = 20;
    // Só no cliente: o bater das asas do dragão
    public float flapTime;
    public float flapTimeOld;

    public InkBeastEntity(EntityType<? extends InkBeastEntity> type, Level level) {
        super(type, level);
        this.xpReward = 0;
        setNoGravity(flies());
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 1.0).add(Attributes.MOVEMENT_SPEED, 0.28)
                .add(Attributes.FOLLOW_RANGE, 64.0).add(Attributes.STEP_HEIGHT, 1.1);
    }

    public static InkBeastEntity create(ServerLevel level, ServerPlayer owner, int zoneId, RandomSource random) {
        EntityType<InkBeastEntity> type = switch (random.nextInt(3)) {
            case 0 -> InklingRegistry.INK_SNOWMAN.get();
            case 1 -> InklingRegistry.INK_GHAST.get();
            default -> InklingRegistry.INK_DRAGON.get();
        };
        InkBeastEntity beast = new InkBeastEntity(type, level);
        beast.zoneId = zoneId;
        beast.entityData.set(DATA_OWNER, Optional.of(owner.getUUID()));
        beast.setHealth(beast.getMaxHealth());
        return beast;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_OWNER, Optional.empty());
    }

    public boolean isGhast() {
        return getType() == InklingRegistry.INK_GHAST.get();
    }

    public boolean isDragon() {
        return getType() == InklingRegistry.INK_DRAGON.get();
    }

    private boolean flies() {
        return isGhast() || isDragon();
    }

    @Nullable
    @Override
    public UUID getOwnerUUID() {
        return this.entityData.get(DATA_OWNER).orElse(null);
    }

    @Override
    public int zoneId() {
        return this.zoneId;
    }

    // ===== Lutar =====

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (!(level() instanceof ServerLevel level)) {
            return;
        }
        if (this.tickCount % THINK_TICKS == 0) {
            if (!InkSoldiers.isActive(this, level)) {
                InkCreature.splash(this);
                return;
            }
            LivingEntity target = InkSoldiers.target(this, level, position());
            if (target != getTarget()) {
                setTarget(target);
            }
        }
        LivingEntity target = getTarget();
        Vec3 home = InkSoldiers.home(this, level);
        if (flies()) {
            fly(target, home);
        } else {
            walk(target, home);
        }
        if (target != null && target.isAlive() && --this.reload <= 0 && distanceToSqr(target) < RANGE * RANGE
                && hasLineOfSight(target)) {
            shoot(level, target);
        }
    }

    private void walk(@Nullable LivingEntity target, @Nullable Vec3 home) {
        if (target != null) {
            getLookControl().setLookAt(target, 30.0f, 30.0f);
            if (distanceToSqr(target) > WALK_UNTIL * WALK_UNTIL || !hasLineOfSight(target)) {
                if (this.tickCount % THINK_TICKS == 0) {
                    getNavigation().moveTo(target, 1.0);
                }
            } else {
                getNavigation().stop();
            }
        } else if (home != null && this.tickCount % 40 == 0) {
            double reach = distanceToSqr(home) > STRAY * STRAY ? 0.0 : 12.0;
            getNavigation().moveTo(home.x + (this.random.nextDouble() - 0.5) * reach, home.y,
                    home.z + (this.random.nextDouble() - 0.5) * reach, 0.8);
        }
    }

    // Em círculos por cima do alvo (ou do centro da área), virado para ele
    private void fly(@Nullable LivingEntity target, @Nullable Vec3 home) {
        Vec3 center = target != null ? target.position() : home;
        if (center == null) {
            return;
        }
        double angle = (this.tickCount + getId() * 53) * (isDragon() ? 0.045 : 0.018);
        double radius = isDragon() ? 9.0 : 7.0;
        Vec3 goal = center.add(Math.cos(angle) * radius, isDragon() ? 6.0 : 5.0, Math.sin(angle) * radius);
        Vec3 way = goal.subtract(position());
        double distance = way.length();
        double push = Math.min(1.0, distance / 4.0) * (isDragon() ? 0.05 : 0.025);
        setDeltaMovement(getDeltaMovement().add(way.scale(push / Math.max(distance, 0.01))));
        Vec3 look = target != null ? target.getEyePosition().subtract(getEyePosition()) : getDeltaMovement();
        if (look.horizontalDistanceSqr() > 1.0E-4) {
            float yaw = (float) Math.toDegrees(Math.atan2(look.z, look.x)) - 90.0f;
            setYRot(Mth.approachDegrees(getYRot(), yaw, 8.0f));
            this.yBodyRot = getYRot();
            this.yHeadRot = getYRot();
            setXRot((float) -Math.toDegrees(Math.atan2(look.y, look.horizontalDistance())));
        }
    }

    private void shoot(ServerLevel level, LivingEntity target) {
        this.reload = isGhast() ? 50 : isDragon() ? 34 : 24;
        Vec3 look = Vec3.directionFromRotation(0.0f, getYRot());
        Vec3 from = new Vec3(getX() + look.x * getBbWidth() * 0.6, getEyeY() - 0.1, getZ() + look.z * getBbWidth() * 0.6);
        float size = isGhast() ? 1.0f : isDragon() ? 0.7f : 0.4f;
        level.addFreshEntity(InkBallEntity.create(level, this, from, target.getEyePosition().subtract(0.0, 0.3, 0.0), size));
        level.playSound(null, getX(), getY(), getZ(), isGhast() ? SoundEvents.GHAST_SHOOT
                : isDragon() ? SoundEvents.ENDER_DRAGON_SHOOT : SoundEvents.SNOW_GOLEM_SHOOT, SoundSource.PLAYERS, 0.8f, 0.6f);
    }

    // ===== Voar =====

    @Override
    public void travel(Vec3 input) {
        if (!flies()) {
            super.travel(input);
            return;
        }
        if (isControlledByLocalInstance()) {
            move(MoverType.SELF, getDeltaMovement());
            setDeltaMovement(getDeltaMovement().scale(0.9));
        }
        calculateEntityAnimation(false);
    }

    @Override
    protected void checkFallDamage(double y, boolean onGround, BlockState state,
                                   BlockPos pos) {}

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide && isDragon()) {
            this.flapTimeOld = this.flapTime;
            this.flapTime += 0.07f;
        }
    }

    // ===== Apanhar =====

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return InkSoldierEntity.hurtInk(this, source);
    }

    @Override
    public boolean isAffectedByPotions() {
        return false;
    }

    @Override
    public boolean canBeLeashed() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void doPush(Entity entity) {}
}
