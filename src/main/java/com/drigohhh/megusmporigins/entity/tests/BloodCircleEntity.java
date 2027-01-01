package com.drigohhh.megusmporigins.entity.tests;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.efeitos.EfeitosRegistry;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Sifão Rúbeo: o anel de sangue se expande a partir do conjurador e prende com um laço de sangue todo alvo que alcança.
// Depois de CHANNEL_TICKS os laços drenam 2 corações de cada alvo (ignorando armadura), aplicam Corta-Cura
// e devolvem ao conjurador o que realmente tiraram, até 4 corações no total.
// Se alguém acertar o conjurador antes disso, os laços se rompem e nada é drenado.
public class BloodCircleEntity extends Entity {
    // Tipo de dano próprio (data/megusmp_origins/damage_type): ignora armadura e encantamentos, não empurra e conta como mágico
    public static final ResourceKey<DamageType> BLOOD_SIPHON =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "blood_siphon"));

    private static final float MAX_RADIUS = 7.5f;
    private static final float EXPANSION_RATE = 0.4f;
    private static final double VERTICAL_REACH = 1.2;

    // Janela em que os alvos podem acertar o conjurador para cancelar a drenagem
    private static final int CHANNEL_TICKS = 60;
    // Alvo que se afastar mais que isso do conjurador rompe o próprio laço
    private static final double BOND_BREAK_DISTANCE = 16.0;

    private static final float DRAIN_DAMAGE = 4.0f;
    private static final float MAX_HEAL = 8.0f;
    private static final int HEAL_CUT_TICKS = 100;

    private static final DustParticleOptions RING_DUST = new DustParticleOptions(new Vector3f(0.85f, 0.0f, 0.0f), 1.2f);
    private static final DustParticleOptions BOND_DUST = new DustParticleOptions(new Vector3f(0.55f, 0.0f, 0.05f), 0.8f);
    private static final DustParticleOptions PULSE_DUST = new DustParticleOptions(new Vector3f(1.0f, 0.1f, 0.1f), 1.6f);
    private static final BlockParticleOption BLOOD_SPLASH = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.defaultBlockState());

    // Sifão ativo de cada jogador (só no servidor)
    private static final Map<UUID, BloodCircleEntity> ACTIVE = new HashMap<>();

    private final Set<LivingEntity> bound = new LinkedHashSet<>();
    private Player caster;
    private float currentRadius = 0.5f;
    // -1 enquanto o anel ainda está se expandindo
    private int channelStart = -1;

    public BloodCircleEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    // Registrado em TestEntities no NeoForge.EVENT_BUS
    public static void onCasterDamaged(LivingDamageEvent.Post event) {
        BloodCircleEntity circle = ACTIVE.get(event.getEntity().getUUID());
        if (circle == null || circle.isRemoved() || event.getNewDamage() <= 0) {
            return;
        }
        // Só golpes vindos de alguém contam: queda, fogo do sol, veneno etc. não rompem os laços
        Entity attacker = event.getSource().getEntity();
        if (attacker != null && attacker != circle.caster) {
            circle.breakBonds();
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
        dropInvalidBonds();

        if (this.channelStart < 0) {
            expand();
            if (this.currentRadius >= MAX_RADIUS) {
                if (this.bound.isEmpty()) {
                    this.discard();
                    return;
                }
                this.channelStart = this.tickCount;
            }
        } else {
            if (this.bound.isEmpty()) {
                this.discard();
                return;
            }
            int elapsed = this.tickCount - this.channelStart;
            if (elapsed >= CHANNEL_TICKS) {
                drain();
                this.discard();
                return;
            }
            if (elapsed % 20 == 0) {
                playAt(this.caster, SoundEvents.WARDEN_HEARTBEAT, 1.0f, 1.0f);
            }
        }

        if (this.tickCount % 2 == 0) {
            drawBonds();
        }
    }

    // O NeoOrigins invoca o anel nos pés do conjurador. Se ele já tem um sifão ativo, este é descartado.
    private boolean bindToCaster() {
        Player nearest = this.level().getNearestPlayer(this, 3.0);
        if (nearest == null) {
            return false;
        }
        BloodCircleEntity existing = ACTIVE.get(nearest.getUUID());
        if (existing != null && !existing.isRemoved()) {
            return false;
        }
        this.caster = nearest;
        ACTIVE.put(nearest.getUUID(), this);
        return true;
    }

    private void expand() {
        this.currentRadius = Math.min(MAX_RADIUS, this.currentRadius + EXPANSION_RATE);
        spawnRingParticles();

        double radiusSqr = this.currentRadius * this.currentRadius;
        AABB searchBox = this.getBoundingBox().inflate(this.currentRadius, VERTICAL_REACH, this.currentRadius);
        for (LivingEntity target : this.level().getEntitiesOfClass(LivingEntity.class, searchBox, this::canBind)) {
            double dx = target.getX() - this.getX();
            double dz = target.getZ() - this.getZ();
            if (dx * dx + dz * dz <= radiusSqr && this.bound.add(target)) {
                serverLevel().sendParticles(BLOOD_SPLASH, target.getX(), chest(target).y, target.getZ(),
                        8, 0.2, 0.2, 0.2, 0.1);
                playAt(target, SoundEvents.LEASH_KNOT_PLACE, 1.0f, 0.6f);
            }
        }
    }

    // Não prende o próprio conjurador, aliados de time, pets dele, suportes de armadura nem quem está no criativo
    private boolean canBind(LivingEntity entity) {
        if (entity == this.caster || !entity.isAlive() || entity.isSpectator() || entity instanceof ArmorStand) {
            return false;
        }
        if (entity instanceof Player player && player.isCreative()) {
            return false;
        }
        if (entity instanceof OwnableEntity owned && this.caster.getUUID().equals(owned.getOwnerUUID())) {
            return false;
        }
        return !this.caster.isAlliedTo(entity);
    }

    private void dropInvalidBonds() {
        double maxDistSqr = BOND_BREAK_DISTANCE * BOND_BREAK_DISTANCE;
        Iterator<LivingEntity> it = this.bound.iterator();
        while (it.hasNext()) {
            LivingEntity target = it.next();
            if (!target.isAlive() || target.level() != this.level()) {
                it.remove();
            } else if (target.distanceToSqr(this.caster) > maxDistSqr) {
                it.remove();
                playAt(target, SoundEvents.LEASH_KNOT_BREAK, 1.0f, 0.7f);
            }
        }
    }

    // Aplica o dano e devolve ao conjurador o que realmente saiu da vida dos alvos (absorção conta)
    private void drain() {
        DamageSource source = new DamageSource(
                this.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(BLOOD_SIPHON),
                (Entity) null, this.caster);

        float stolen = 0;
        for (LivingEntity target : this.bound) {
            float before = target.getHealth() + target.getAbsorptionAmount();
            // Dano fixo: um golpe recente no alvo não pode engolir a drenagem
            target.invulnerableTime = 0;
            if (!target.hurt(source, DRAIN_DAMAGE)) {
                continue;
            }
            stolen += before - (target.getHealth() + target.getAbsorptionAmount());
            serverLevel().sendParticles(BLOOD_SPLASH, target.getX(), chest(target).y, target.getZ(),
                    20, 0.2, 0.2, 0.2, 0.15);
            if (target.isAlive()) {
                target.addEffect(new MobEffectInstance(EfeitosRegistry.HEAL_CUT, HEAL_CUT_TICKS), this.caster);
            }
        }

        float heal = Math.min(stolen, MAX_HEAL);
        if (heal > 0) {
            this.caster.heal(heal);
            playAt(this.caster, SoundEvents.GENERIC_DRINK, 1.0f, 0.8f);
        }
    }

    private void breakBonds() {
        for (LivingEntity target : this.bound) {
            serverLevel().sendParticles(BLOOD_SPLASH, target.getX(), chest(target).y, target.getZ(),
                    10, 0.2, 0.2, 0.2, 0.1);
        }
        playAt(this.caster, SoundEvents.LEASH_KNOT_BREAK, 1.2f, 0.6f);
        this.discard();
    }

    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        if (this.caster != null) {
            ACTIVE.remove(this.caster.getUUID(), this);
        }
    }

    private void spawnRingParticles() {
        int count = Math.max(12, (int) (this.currentRadius * 16));
        ParticleBatch batch = new ParticleBatch(serverLevel());
        for (int i = 0; i < count; i++) {
            double angle = 2 * Math.PI * i / count;
            batch.add(RING_DUST,
                    this.getX() + this.currentRadius * Math.cos(angle),
                    this.getY() + 0.15,
                    this.getZ() + this.currentRadius * Math.sin(angle),
                    1, 0, 0, 0, 0);
        }
        batch.send();
    }

    // Cordão de sangue de cada alvo até o conjurador. Durante a drenagem um pulso corre do alvo para ele a cada segundo.
    private void drawBonds() {
        Vec3 to = chest(this.caster);
        double pulse = this.channelStart < 0 ? -1 : ((this.tickCount - this.channelStart) % 20) / 20.0;

        ParticleBatch batch = new ParticleBatch(serverLevel());
        for (LivingEntity target : this.bound) {
            Vec3 from = chest(target);
            int steps = Math.max(4, (int) (from.distanceTo(to) * 3));
            for (int i = 0; i <= steps; i++) {
                Vec3 point = from.lerp(to, (double) i / steps);
                batch.add(BOND_DUST, point.x, point.y, point.z, 1, 0, 0, 0, 0);
            }
            if (pulse >= 0) {
                Vec3 point = from.lerp(to, pulse);
                batch.add(PULSE_DUST, point.x, point.y, point.z, 2, 0.05, 0.05, 0.05, 0);
            }
        }
        batch.send();
    }

    private static Vec3 chest(LivingEntity entity) {
        return entity.position().add(0, entity.getBbHeight() * 0.6, 0);
    }

    private void playAt(Entity at, SoundEvent sound, float volume, float pitch) {
        this.level().playSound(null, at.getX(), at.getY(), at.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
    }

    private ServerLevel serverLevel() {
        return (ServerLevel) this.level();
    }

    // O sifão é temporário: não fica salvo no mundo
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
