package com.drigohhh.megusmporigins.entity.fragmentado;

import com.drigohhh.megusmporigins.registry.fragmentado.FragmentadoRegistry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

import java.util.Optional;
import java.util.UUID;

// Os restos de um jogador fragmentado pela Arayashiki (ver Fragmentation): só visual, sem colisão, some sozinho em 2,5s.
// Leva de quem era o corpo (o cliente pega a skin dele) e para onde ele olhava; o desenho das partes se separando fica
// em FragmentedRemainsRenderer. As partículas saem no cliente: brilho nas rachaduras no começo e, no fim, cada pedaço
// se desfazendo em luz e almas.
public class FragmentedRemainsEntity extends Entity {
    public static final int LIFETIME = 50;
    // Os tempos do desenho, de 0 a 1: rachando parado até CRACK_END, voando até DISSOLVE_START, e se desfazendo
    public static final float CRACK_END = 0.25f;
    public static final float DISSOLVE_START = 0.7f;

    private static final EntityDataAccessor<Optional<UUID>> VICTIM =
            SynchedEntityData.defineId(FragmentedRemainsEntity.class, EntityDataSerializers.OPTIONAL_UUID);

    public FragmentedRemainsEntity(EntityType<? extends FragmentedRemainsEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static FragmentedRemainsEntity of(ServerPlayer victim) {
        FragmentedRemainsEntity remains = new FragmentedRemainsEntity(FragmentadoRegistry.FRAGMENTED_REMAINS.get(), victim.level());
        remains.moveTo(victim.getX(), victim.getY(), victim.getZ(), victim.yBodyRot, 0.0f);
        remains.entityData.set(VICTIM, Optional.of(victim.getUUID()));
        return remains;
    }

    public Optional<UUID> victim() {
        return entityData.get(VICTIM);
    }

    // De 0 (acabou de morrer) a 1 (some)
    public float progress(float partialTick) {
        return Mth.clamp((tickCount + partialTick) / LIFETIME, 0.0f, 1.0f);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(VICTIM, Optional.empty());
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide) {
            if (tickCount >= LIFETIME) {
                discard();
            }
            return;
        }
        RandomSource random = getRandom();
        float progress = progress(0.0f);
        if (progress < CRACK_END) {
            // O brilho saindo das rachaduras
            if (random.nextFloat() < 0.6f) {
                level().addParticle(ParticleTypes.END_ROD, getX() + (random.nextDouble() - 0.5) * 0.6,
                        getY() + random.nextDouble() * 1.8, getZ() + (random.nextDouble() - 0.5) * 0.6, 0.0, 0.01, 0.0);
            }
        } else if (progress >= DISSOLVE_START) {
            // Os pedaços se desfazendo, já longe do centro
            double spread = 0.6 + (progress - CRACK_END) * 2.0;
            for (int i = 0; i < 4; i++) {
                double x = getX() + (random.nextDouble() - 0.5) * spread * 2.0;
                double y = getY() + 0.2 + random.nextDouble() * 2.0;
                double z = getZ() + (random.nextDouble() - 0.5) * spread * 2.0;
                level().addParticle(i % 2 == 0 ? ParticleTypes.END_ROD : ParticleTypes.SOUL, x, y, z,
                        (random.nextDouble() - 0.5) * 0.05, 0.03, (random.nextDouble() - 0.5) * 0.05);
            }
            if (random.nextFloat() < 0.5f) {
                level().addParticle(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 1.0, getZ(),
                        (random.nextDouble() - 0.5) * 0.4, random.nextDouble() * 0.3, (random.nextDouble() - 0.5) * 0.4);
            }
        }
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
