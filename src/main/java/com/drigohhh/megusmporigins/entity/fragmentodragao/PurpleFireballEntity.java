package com.drigohhh.megusmporigins.entity.fragmentodragao;

import com.drigohhh.megusmporigins.fragmentodragao.DragonFragment;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.fragmentodragao.FragmentoDragaoRegistry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;

// A bola de fogo roxa do Hálito Púrpura Flamejante (canalizado por até 1s): voa reto, sem gravidade, a SPEED blocos por
// tick, e some depois de MAX_TICKS. Atravessa os aliados do Fragmento (FTB Teams) e quem ele não pode ferir. Acertando
// uma criatura ou jogador: DAMAGE (3 corações) de chamas roxas (a armadura protege), fogo por FIRE_SECONDS e um empurrão.
// Num bloco ela só se desfaz (não põe fogo em nada). Desenhada como uma fire charge roxa (PurpleFireballRenderer), com um
// rastro de partículas roxas atrás.
public class PurpleFireballEntity extends Projectile {
    private static final double SPEED = 1.3;
    private static final int MAX_TICKS = 40;
    private static final float DAMAGE = 6.0f;
    private static final int FIRE_SECONDS = 4;
    private static final double KNOCKBACK = 0.5;

    public PurpleFireballEntity(EntityType<? extends PurpleFireballEntity> type, Level level) {
        super(type, level);
        this.setNoGravity(true);
    }

    public PurpleFireballEntity(ServerPlayer owner, Vec3 from, Vec3 direction) {
        this(FragmentoDragaoRegistry.PURPLE_FIREBALL.get(), owner.level());
        this.setOwner(owner);
        this.setPos(from);
        this.setDeltaMovement(direction.normalize().scale(SPEED));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    public void tick() {
        super.tick();
        Vec3 velocity = this.getDeltaMovement();
        if (this.level().isClientSide) {
            trail();
            this.setPos(this.position().add(velocity));
            return;
        }
        if (this.tickCount > MAX_TICKS || !(this.getOwner() instanceof ServerPlayer)) {
            fizzle();
            return;
        }
        HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
        if (hit.getType() != HitResult.Type.MISS && !EventHooks.onProjectileImpact(this, hit)) {
            this.onHit(hit);
            return;
        }
        this.setPos(this.position().add(velocity));
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        return super.canHitEntity(target) && target instanceof LivingEntity living
                && this.getOwner() instanceof ServerPlayer owner && MediadorAllies.isHarmableFoe(owner, living);
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        if (!(result.getEntity() instanceof LivingEntity target) || !(this.getOwner() instanceof ServerPlayer owner)) {
            return;
        }
        DamageSource source = DragonFragment.damage(this.level(), FragmentoDragaoRegistry.PURPLE_FLAME, this, owner);
        if (target.hurt(source, DAMAGE)) {
            Vec3 push = this.getDeltaMovement().normalize();
            target.knockback(KNOCKBACK, -push.x, -push.z);
            target.hurtMarked = true;
        }
        target.igniteForSeconds(FIRE_SECONDS);
    }

    // Acertou alguém ou um bloco: estoura em chamas roxas e some
    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        burst(result.getLocation());
        this.discard();
    }

    private void fizzle() {
        if (this.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.DRAGON_BREATH, this.getX(), this.getY(), this.getZ(), 10,
                    0.15, 0.15, 0.15, 0.01);
        }
        this.discard();
    }

    private void burst(Vec3 at) {
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        level.sendParticles(ParticleTypes.DRAGON_BREATH, at.x, at.y, at.z, 40, 0.35, 0.35, 0.35, 0.04);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, at.x, at.y, at.z, 25, 0.2, 0.2, 0.2, 0.15);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 1.0f, 0.7f);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.DRAGON_FIREBALL_EXPLODE, SoundSource.PLAYERS, 0.5f, 1.6f);
    }

    // O rastro da bola (no cliente), um pouco atrás da fire charge para não cobri-la
    private void trail() {
        Vec3 back = this.position().subtract(this.getDeltaMovement().normalize().scale(0.4)).add(0.0, 0.25, 0.0);
        for (int i = 0; i < 4; i++) {
            this.level().addParticle(ParticleTypes.DRAGON_BREATH,
                    back.x + (this.random.nextDouble() - 0.5) * 0.3,
                    back.y + (this.random.nextDouble() - 0.5) * 0.3,
                    back.z + (this.random.nextDouble() - 0.5) * 0.3,
                    0.0, 0.0, 0.0);
        }
        if (this.random.nextBoolean()) {
            this.level().addParticle(ParticleTypes.PORTAL, back.x, back.y, back.z,
                    (this.random.nextDouble() - 0.5) * 0.6, (this.random.nextDouble() - 0.5) * 0.6,
                    (this.random.nextDouble() - 0.5) * 0.6);
        }
    }

    // ===== Sem interação =====

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isAttackable() {
        return false;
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
    public boolean canChangeDimensions(Level from, Level to) {
        return false;
    }
}
