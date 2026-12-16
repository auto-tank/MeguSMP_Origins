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
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// O anel de Lâminas Ilusórias (segurar a tecla da Lâmina Ilusória, ver IllusoryBlades): 9 lâminas girando em volta do
// Dark Slayer na altura do peito por 8s. Todo mob ou jogador a até 2 blocos dele leva 2 de dano, cada um no máximo a
// cada 0,5s. A entidade só acompanha o dono; o desenho é do cliente (BladeRingRenderer), em volta da posição do dono.
public class BladeRingEntity extends Entity {
    public static final int BLADES = 9;
    public static final double RADIUS = 1.55;
    // Quantos ticks o anel leva para abrir e para se desfazer
    public static final int OPEN_TICKS = 8;
    public static final int CLOSE_TICKS = 10;

    private static final EntityDataAccessor<Integer> DATA_OWNER =
            SynchedEntityData.defineId(BladeRingEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> DATA_START =
            SynchedEntityData.defineId(BladeRingEntity.class, EntityDataSerializers.LONG);

    @Nullable
    private UUID owner;
    // Quando cada alvo levou o último golpe do anel (pelo id da entidade)
    private final Map<Integer, Long> lastHit = new HashMap<>();

    public BladeRingEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    @Nullable
    public static BladeRingEntity spawn(ServerPlayer owner) {
        BladeRingEntity ring = new BladeRingEntity(DarkSlayerRegistry.BLADE_RING.get(), owner.level());
        ring.owner = owner.getUUID();
        ring.entityData.set(DATA_OWNER, owner.getId());
        ring.entityData.set(DATA_START, owner.level().getGameTime());
        ring.setPos(owner.position());
        return owner.level().addFreshEntity(ring) ? ring : null;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_OWNER, -1);
        builder.define(DATA_START, 0L);
    }

    public int ownerId() {
        return this.entityData.get(DATA_OWNER);
    }

    public long startTime() {
        return this.entityData.get(DATA_START);
    }

    public long endsAt() {
        return startTime() + IllusoryBlades.RING_TICKS;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            clientTick();
            return;
        }
        ServerPlayer owner = this.owner == null || this.level().getServer() == null ? null
                : this.level().getServer().getPlayerList().getPlayer(this.owner);
        if (owner == null || !owner.isAlive() || owner.level() != this.level() || owner.isSpectator()) {
            shatter();
            return;
        }
        setPos(owner.position());
        long now = this.level().getGameTime();
        if (now >= endsAt()) {
            shatter();
            return;
        }
        hitAround(owner, now);
        if ((now - startTime()) % 30 == 0) {
            playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 0.35f, 1.7f);
        }
    }

    private void hitAround(ServerPlayer owner, long now) {
        ServerLevel level = (ServerLevel) this.level();
        Vec3 center = owner.position().add(0.0, owner.getBbHeight() * 0.55, 0.0);
        double reach = IllusoryBlades.RING_REACH;
        DamageSource source = null;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, owner.getBoundingBox().inflate(reach + 1.0),
                living -> living.getBoundingBox().distanceToSqr(center) <= reach * reach
                        && MediadorAllies.isHarmableFoe(owner, living))) {
            Long last = this.lastHit.get(target.getId());
            if (last != null && now - last < IllusoryBlades.RING_HIT_INTERVAL && now >= last) {
                continue;
            }
            this.lastHit.put(target.getId(), now);
            if (source == null) {
                source = DarkSlayer.damage(owner, DarkSlayer.ILLUSORY_BLADE_DAMAGE, this);
            }
            if (DarkSlayer.strike(target, source, IllusoryBlades.RING_DAMAGE)) {
                Vec3 at = target.getBoundingBox().getCenter();
                level.sendParticles(ParticleTypes.ENCHANTED_HIT, at.x, at.y, at.z, 5, 0.2, 0.3, 0.2, 0.15);
                level.sendParticles(DarkSlayer.CYAN_DUST, at.x, at.y, at.z, 4, 0.2, 0.3, 0.2, 0.0);
                level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.4f, 1.8f);
                level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.PLAYERS, 0.6f, 1.6f);
            }
        }
    }

    // As 9 lâminas se partem em brilho
    private void shatter() {
        if (this.level() instanceof ServerLevel level) {
            level.sendParticles(DarkSlayer.CYAN_DUST, getX(), getY() + 1.0, getZ(), 24, RADIUS * 0.6, 0.2, RADIUS * 0.6, 0.0);
            level.sendParticles(ParticleTypes.END_ROD, getX(), getY() + 1.0, getZ(), 9, RADIUS * 0.5, 0.15, RADIUS * 0.5, 0.03);
            playSound(SoundEvents.AMETHYST_CLUSTER_BREAK, 0.7f, 1.3f);
        }
        discard();
    }

    // Faíscas azuis caindo das lâminas enquanto elas giram
    private void clientTick() {
        if (this.random.nextInt(3) != 0) {
            return;
        }
        Entity owner = this.level().getEntity(ownerId());
        Vec3 base = owner != null ? owner.position() : position();
        double angle = this.random.nextDouble() * Math.PI * 2;
        this.level().addParticle(DarkSlayer.CYAN_DUST, base.x + Math.cos(angle) * RADIUS, base.y + 1.0,
                base.z + Math.sin(angle) * RADIUS, 0.0, 0.0, 0.0);
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(RADIUS + 1.0, 2.0, RADIUS + 1.0);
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
