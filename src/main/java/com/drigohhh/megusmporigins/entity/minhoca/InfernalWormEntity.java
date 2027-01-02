package com.drigohhh.megusmporigins.entity.minhoca;

import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.minhoca.InfernalForm;
import com.drigohhh.megusmporigins.registry.minhoca.MinhocaRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

// As duas minhocas que acompanham a grande (o jogador) na forma Infernal: a pequena e a média. Quem manda nelas é o
// InfernalForm (o lugar de cada uma, a mordida, o fogo, a explosão, a vida); aqui fica o corpo.
// - Andam sozinhas pelo ar, rente ao dono, passando por dentro dos blocos para nunca ficarem presas.
// - Têm vida própria e qualquer um as acerta, menos o dono, os aliados dele e as irmãs. Não sufocam, não se afogam nem
//   caem. A média é imune a fogo; a pequena só a partir do nível 35.
// - Não são salvas: somem com o dono e voltam com ele.
public class InfernalWormEntity extends PathfinderMob implements OwnableEntity {
    private static final EntityDataAccessor<Optional<UUID>> OWNER =
            SynchedEntityData.defineId(InfernalWormEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    // Longe do calor: azul e tremendo
    private static final EntityDataAccessor<Boolean> COLD =
            SynchedEntityData.defineId(InfernalWormEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> FIREPROOF =
            SynchedEntityData.defineId(InfernalWormEntity.class, EntityDataSerializers.BOOLEAN);

    public InfernalWormEntity(EntityType<? extends InfernalWormEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        setNoGravity(true);
        this.xpReward = 0;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 12.0).add(Attributes.ATTACK_DAMAGE, 3.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(OWNER, Optional.empty());
        builder.define(COLD, false);
        builder.define(FIREPROOF, false);
    }

    public boolean isSmall() {
        return getType() == MinhocaRegistry.SMALL_WORM.get();
    }

    public void setup(ServerPlayer owner) {
        this.entityData.set(OWNER, Optional.of(owner.getUUID()));
    }

    public void setState(boolean cold, boolean fireproof) {
        this.entityData.set(COLD, cold);
        this.entityData.set(FIREPROOF, fireproof);
    }

    public boolean isCold() {
        return this.entityData.get(COLD);
    }

    @Nullable
    @Override
    public UUID getOwnerUUID() {
        return this.entityData.get(OWNER).orElse(null);
    }

    // ===== Movimento =====

    // Para onde o InfernalForm a mandou: desliza até lá, virada para onde vai
    public void slither(Vec3 goal, @Nullable LivingEntity prey) {
        Vec3 way = goal.subtract(position());
        double distance = way.length();
        if (distance > 24.0) {
            moveTo(goal.x, goal.y, goal.z, getYRot(), 0.0f);
            setDeltaMovement(Vec3.ZERO);
            return;
        }
        double speed = Math.min(distance * 0.3, prey == null ? 0.9 : 1.1);
        Vec3 motion = distance < 1.0E-3 ? Vec3.ZERO : way.scale(speed / distance);
        setDeltaMovement(motion);
        Vec3 facing = prey != null ? prey.position().subtract(position()) : motion;
        if (facing.horizontalDistanceSqr() > 1.0E-4) {
            float yaw = (float) (Mth.atan2(facing.z, facing.x) * Mth.RAD_TO_DEG) - 90.0f;
            setYRot(Mth.rotLerp(0.4f, getYRot(), yaw));
            setYBodyRot(getYRot());
            setYHeadRot(getYRot());
        }
        this.hasImpulse = true;
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && !InfernalForm.owns(this)) {
            discard();
            return;
        }
        if (level().isClientSide && !isCold() && this.random.nextInt(4) == 0) {
            level().addParticle(isSmall() ? ParticleTypes.SMALL_FLAME : ParticleTypes.FLAME, getRandomX(0.6), getRandomY(),
                    getRandomZ(0.6), 0.0, 0.01, 0.0);
        }
    }

    // O caminho dela é só o slither (ela não tem nenhum objetivo de IA): sem a gravidade e o atrito do vanilla
    @Override
    public void travel(Vec3 input) {
        if (!level().isClientSide) {
            move(MoverType.SELF, getDeltaMovement());
        }
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void doPush(Entity entity) {
    }

    @Override
    protected void checkFallDamage(double y, boolean onGround, BlockState state, BlockPos pos) {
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
    public void push(Entity entity) {
    }

    // ===== Vida =====

    @Override
    public boolean fireImmune() {
        return super.fireImmune() || this.entityData.get(FIREPROOF);
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return super.isInvulnerableTo(source) || source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.DROWN)
                || source.is(DamageTypes.FALL) || source.is(DamageTypes.CACTUS) || source.is(DamageTypes.CRAMMING)
                || source.is(DamageTypes.HOT_FLOOR);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        UUID owner = getOwnerUUID();
        Entity attacker = source.getEntity();
        // O dono, o time dele e o que é deles não a machucam
        if (owner != null && attacker != null && !level().isClientSide && MediadorAllies.isAlly(owner, attacker)) {
            return false;
        }
        return super.hurt(source, amount * (isSmall() ? 1.0f : InfernalForm.mediumDamageTaken(owner(), isCold())));
    }

    @Nullable
    private ServerPlayer owner() {
        return level() instanceof ServerLevel server && getOwnerUUID() != null
                ? server.getServer().getPlayerList().getPlayer(getOwnerUUID()) : null;
    }

    @Override
    public void die(DamageSource source) {
        boolean wasDead = this.dead;
        super.die(source);
        if (!wasDead && this.dead && level() instanceof ServerLevel server) {
            InfernalForm.onWormDeath(server, this);
        }
    }

    @Override
    protected boolean shouldDropLoot() {
        return isSmall();
    }

    @Override
    public boolean shouldDropExperience() {
        return false;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        getEntityData().get(OWNER).ifPresent(owner -> tag.putUUID("owner", owner));
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("owner")) {
            this.entityData.set(OWNER, Optional.of(tag.getUUID("owner")));
        }
    }

    // ===== Sons =====

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return isSmall() ? MinhocaRegistry.SMALL_HURT.get() : MinhocaRegistry.MEDIUM_HURT.get();
    }

    @Override
    protected SoundEvent getDeathSound() {
        return isSmall() ? MinhocaRegistry.SMALL_DEATH.get() : MinhocaRegistry.MEDIUM_DEATH.get();
    }

    @Override
    public SoundSource getSoundSource() {
        return SoundSource.PLAYERS;
    }

    @Override
    protected float getSoundVolume() {
        return 0.8f;
    }

    // Um jogador não fica "alvo" dela: quem escolhe as presas é o InfernalForm
    @Override
    public boolean canAttack(LivingEntity target) {
        return !(target instanceof Player);
    }
}
