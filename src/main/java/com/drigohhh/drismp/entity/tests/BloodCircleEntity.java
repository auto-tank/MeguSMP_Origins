package com.drigohhh.drismp.entity.tests;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;

import java.util.List;

public class BloodCircleEntity extends Entity {
    private Player caster;
    private float currentRadius = 0.5f;
    private static final float MAX_RADIUS = 7.5f;
    private static final float EXPANSION_RATE = 0.4f;

    public BloodCircleEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public void setCaster(Player caster) {
        this.caster = caster;
    }

    @Override
    public void tick() {
        super.tick();

        if (!this.level().isClientSide) {
            if (this.caster == null) {
                this.caster = this.level().getNearestPlayer(this, 3.0);
            }

            this.currentRadius += EXPANSION_RATE;
            spawnRingParticles();

            AABB searchBox = this.getBoundingBox().inflate(currentRadius, 1.2, currentRadius);
            List<LivingEntity> targets = this.level().getEntitiesOfClass(
                    LivingEntity.class,
                    searchBox,
                    e -> e != caster && e.isAlive() && !e.isSpectator() && !(e instanceof Player)
            );

            for (LivingEntity target : targets) {
                double dist = Math.sqrt(target.distanceToSqr(this.position()));
                if (Math.abs(dist - currentRadius) <= 1.0) {
                    executeDrain(target);
                    this.discard();
                    return;
                }
            }

            if (this.currentRadius >= MAX_RADIUS) {
                this.discard();
            }
        }
    }

    private void spawnRingParticles() {
        ServerLevel serverLevel = (ServerLevel) this.level();
        DustParticleOptions redDust = new DustParticleOptions(new Vector3f(0.85f, 0.0f, 0.0f), 1.2f);

        int count = Math.max(12, (int) (currentRadius * 16));
        for (int i = 0; i < count; i++) {
            double angle = 2 * Math.PI * i / count;
            double x = this.getX() + currentRadius * Math.cos(angle);
            double z = this.getZ() + currentRadius * Math.sin(angle);
            double y = this.getY() + 0.15;

            serverLevel.sendParticles(redDust, x, y, z, 1, 0, 0, 0, 0);
        }
    }

    private void executeDrain(LivingEntity target) {
        float drainDamage = Math.min(6.0f, target.getHealth());
        if (target.hurt(this.level().damageSources().magic(), drainDamage)) {
            if (caster != null && caster.isAlive()) {
                caster.heal(drainDamage);

                // Toca o som nativo diretamente no jogador:
                this.level().playSound(
                        null,
                        caster.blockPosition(),
                        SoundEvents.GENERIC_DRINK,
                        SoundSource.PLAYERS,
                        1.0f,
                        0.85f // Pitch levemente mais grave para um tom sombrio
                );
            }
        }
    }

    // O círculo é temporário: não fica salvo no mundo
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
