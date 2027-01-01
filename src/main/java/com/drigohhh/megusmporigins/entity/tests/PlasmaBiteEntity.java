package com.drigohhh.megusmporigins.entity.tests;

import com.drigohhh.megusmporigins.util.ParticleBatch;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.Comparator;

// Mordida Plasmática: o raycast do NeoOrigins decide se acertou, marca o conjurador com BITER_TAG
// e invoca esta entidade nos pés do alvo. Aqui ficam a mordida, o sangramento (2s) e o roubo de vida.
public class PlasmaBiteEntity extends Entity {
    public static final String BITER_TAG = "megusmp_origins_biter";

    private static final float BITE_DAMAGE = 5.0f;
    private static final float BLEED_DAMAGE = 1.0f;
    private static final int BLEED_TICKS = 40;
    private static final int BLEED_INTERVAL = 10;
    // Cura tudo o que a mordida e o sangramento tiraram, até 4 corações
    private static final float MAX_HEAL = 8.0f;

    private static final DustParticleOptions BLOOD_DUST = new DustParticleOptions(new Vector3f(0.7f, 0.0f, 0.05f), 1.0f);
    private static final BlockParticleOption BLOOD_SPLASH = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.defaultBlockState());
    private static final BlockParticleOption BLOOD_DRIP = new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.REDSTONE_BLOCK.defaultBlockState());

    private Player caster;
    private LivingEntity target;
    private int startTick;
    private float healed;

    public PlasmaBiteEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            return;
        }

        if (this.target == null && !bind()) {
            this.discard();
            return;
        }
        if (!this.target.isAlive() || !this.caster.isAlive()
                || this.target.level() != this.level() || this.caster.level() != this.level()) {
            this.discard();
            return;
        }

        this.setPos(this.target.getX(), this.target.getY(), this.target.getZ());
        int elapsed = this.tickCount - this.startTick;

        if (elapsed % 4 == 0) {
            serverLevel().sendParticles(BLOOD_DRIP, this.getX(), this.getY() + this.target.getBbHeight() * 0.6, this.getZ(),
                    3, this.target.getBbWidth() / 3, this.target.getBbHeight() / 4, this.target.getBbWidth() / 3, 0);
        }
        if (elapsed > 0 && elapsed % BLEED_INTERVAL == 0) {
            drain(this.level().damageSources().magic(), BLEED_DAMAGE);
        }
        if (elapsed >= BLEED_TICKS) {
            this.discard();
        }
    }

    private boolean bind() {
        this.caster = this.level().getNearestPlayer(this.getX(), this.getY(), this.getZ(), 6.0,
                entity -> entity.getTags().contains(BITER_TAG));
        if (this.caster == null) {
            return false;
        }
        this.caster.removeTag(BITER_TAG);

        // Invocada exatamente nos pés do alvo
        this.target = this.level().getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(0.5),
                        entity -> entity != this.caster && entity.isAlive())
                .stream()
                .min(Comparator.comparingDouble(this::distanceToSqr))
                .orElse(null);
        if (this.target == null) {
            return false;
        }

        this.startTick = this.tickCount;
        serverLevel().sendParticles(BLOOD_SPLASH, this.target.getX(), this.target.getEyeY() - 0.2, this.target.getZ(),
                20, 0.2, 0.2, 0.2, 0.15);
        drain(this.level().damageSources().playerAttack(this.caster), BITE_DAMAGE);
        return true;
    }

    // Aplica o dano e devolve ao conjurador o que realmente saiu da vida do alvo (armadura e escudos contam)
    private void drain(DamageSource source, float amount) {
        float before = this.target.getHealth() + this.target.getAbsorptionAmount();
        this.target.hurt(source, amount);
        float dealt = before - (this.target.getHealth() + this.target.getAbsorptionAmount());

        float heal = Math.min(dealt, MAX_HEAL - this.healed);
        if (heal <= 0) {
            return;
        }
        this.healed += heal;
        this.caster.heal(heal);
        spawnLifeStream();
        this.level().playSound(null, this.caster.getX(), this.caster.getY(), this.caster.getZ(),
                SoundEvents.GENERIC_DRINK, SoundSource.PLAYERS, 0.6f, 0.8f);
    }

    // Linha de sangue saindo do alvo até o conjurador
    private void spawnLifeStream() {
        Vec3 from = this.target.position().add(0, this.target.getBbHeight() * 0.6, 0);
        Vec3 to = this.caster.position().add(0, this.caster.getBbHeight() * 0.6, 0);
        int steps = Math.max(4, (int) (from.distanceTo(to) * 4));
        ParticleBatch batch = new ParticleBatch(serverLevel());
        for (int i = 0; i <= steps; i++) {
            Vec3 point = from.lerp(to, (double) i / steps);
            batch.add(BLOOD_DUST, point.x, point.y, point.z, 1, 0, 0, 0, 0);
        }
        batch.send();
    }

    private ServerLevel serverLevel() {
        return (ServerLevel) this.level();
    }

    // A mordida é temporária: não fica salva no mundo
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
