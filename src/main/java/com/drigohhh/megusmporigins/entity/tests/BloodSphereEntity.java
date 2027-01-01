package com.drigohhh.megusmporigins.entity.tests;

import com.drigohhh.megusmporigins.util.ParticleBatch;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Esfera Sangrenta: escudo que segue o conjurador e absorve ataques físicos e projéteis até somar 20 de dano.
// Se um golpe passar do que resta, o escudo quebra e só o excesso atravessa.
// Dano mágico vindo de alguém quebra o escudo na hora e passa normalmente.
// Dano sem atacante (queda, fogo, veneno, afogamento...) não é ataque: o escudo ignora.
public class BloodSphereEntity extends Entity {
    private static final float MAX_SHIELD = 20.0f;
    private static final int DURATION_TICKS = 20 * 20;
    // Mesma janela de invulnerabilidade que o vanilla dá depois de um golpe
    private static final int HIT_GRACE_TICKS = 10;

    private static final double RADIUS = 1.2;
    private static final int SPHERE_POINTS = 64;
    private static final int POINTS_PER_TICK = 16;
    private static final double GOLDEN_ANGLE = Math.PI * (3 - Math.sqrt(5));
    private static final DustParticleOptions BLOOD_DUST = new DustParticleOptions(new Vector3f(0.55f, 0.0f, 0.05f), 1.0f);
    private static final BlockParticleOption BLOOD_SHARDS = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.defaultBlockState());

    // Escudo ativo de cada jogador (só no servidor)
    private static final Map<UUID, BloodSphereEntity> ACTIVE = new HashMap<>();

    private Player caster;
    private float shield;
    private int expireTick;
    private int lastAbsorbTick = -HIT_GRACE_TICKS;

    public BloodSphereEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    // Registrado em TestEntities no NeoForge.EVENT_BUS
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof Player player) {
            BloodSphereEntity sphere = ACTIVE.get(player.getUUID());
            if (sphere != null && !sphere.isRemoved()) {
                sphere.absorb(event);
            }
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            return;
        }

        if (this.caster == null && !bindToCaster()) {
            this.discard();
            return;
        }
        if (!this.caster.isAlive() || this.caster.level() != this.level()) {
            this.discard();
            return;
        }
        if (this.tickCount >= this.expireTick) {
            playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.0f, 0.6f);
            this.discard();
            return;
        }

        this.setPos(this.caster.getX(), this.caster.getY(), this.caster.getZ());
        spawnSphereParticles();
    }

    // O NeoOrigins invoca a esfera nos pés do conjurador. Se ele já tem uma ativa, ela é renovada.
    private boolean bindToCaster() {
        Player nearest = this.level().getNearestPlayer(this, 2.0);
        if (nearest == null) {
            return false;
        }

        BloodSphereEntity existing = ACTIVE.get(nearest.getUUID());
        if (existing != null && !existing.isRemoved()) {
            existing.refresh();
            return false;
        }

        this.caster = nearest;
        ACTIVE.put(nearest.getUUID(), this);
        refresh();
        return true;
    }

    private void refresh() {
        this.shield = MAX_SHIELD;
        this.expireTick = this.tickCount + DURATION_TICKS;
    }

    private void absorb(LivingIncomingDamageEvent event) {
        DamageSource source = event.getSource();
        if (source.getEntity() == null) {
            return;
        }
        if (source.is(Tags.DamageTypes.IS_MAGIC)) {
            shatter();
            return;
        }
        if (!source.is(Tags.DamageTypes.IS_PHYSICAL) && !source.is(DamageTypeTags.IS_PROJECTILE)) {
            return;
        }

        // Golpes seguidos dentro da janela não gastam o escudo de novo
        if (this.tickCount - this.lastAbsorbTick < HIT_GRACE_TICKS) {
            event.setCanceled(true);
            return;
        }
        this.lastAbsorbTick = this.tickCount;

        float overflow = event.getAmount() - this.shield;
        if (overflow > 0) {
            event.setAmount(overflow);
            shatter();
            return;
        }

        event.setCanceled(true);
        this.shield = -overflow;
        if (this.shield <= 0) {
            shatter();
        } else {
            playSound(SoundEvents.AMETHYST_BLOCK_HIT, 1.2f, 0.7f);
            burst(BLOOD_SHARDS, 12, 0.1);
        }
    }

    private void shatter() {
        playSound(SoundEvents.GLASS_BREAK, 1.0f, 0.7f);
        playSound(SoundEvents.AMETHYST_CLUSTER_BREAK, 1.0f, 0.6f);
        burst(BLOOD_SHARDS, 40, 0.2);
        burst(BLOOD_DUST, 30, 0.05);
        this.discard();
    }

    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        if (this.caster != null) {
            ACTIVE.remove(this.caster.getUUID(), this);
        }
    }

    // Esfera de Fibonacci desenhada aos poucos (16 pontos por tick, girando), para não mandar 64 partículas todo tick
    private void spawnSphereParticles() {
        ServerLevel serverLevel = (ServerLevel) this.level();
        double centerY = this.getY() + this.caster.getBbHeight() / 2;
        double spin = this.tickCount * 0.05;
        int start = (this.tickCount * POINTS_PER_TICK) % SPHERE_POINTS;

        ParticleBatch batch = new ParticleBatch(serverLevel);
        for (int n = 0; n < POINTS_PER_TICK; n++) {
            int i = start + n;
            double y = 1 - 2 * (i + 0.5) / SPHERE_POINTS;
            double ring = Math.sqrt(1 - y * y);
            double theta = i * GOLDEN_ANGLE + spin;

            batch.add(BLOOD_DUST,
                    this.getX() + RADIUS * ring * Math.cos(theta),
                    centerY + RADIUS * y,
                    this.getZ() + RADIUS * ring * Math.sin(theta),
                    1, 0, 0, 0, 0);
        }
        batch.send();
    }

    private void burst(ParticleOptions particle, int count, double speed) {
        ((ServerLevel) this.level()).sendParticles(particle,
                this.getX(), this.getY() + this.caster.getBbHeight() / 2, this.getZ(),
                count, RADIUS / 2, RADIUS / 2, RADIUS / 2, speed);
    }

    // Usado pelo playSound do vanilla: os sons da esfera tocam na categoria "Jogadores"
    @Override
    public SoundSource getSoundSource() {
        return SoundSource.PLAYERS;
    }

    // A esfera é temporária: não fica salva no mundo
    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
