package com.drigohhh.megusmporigins.entity.inkling;

import com.drigohhh.megusmporigins.inkling.InkCreature;
import com.drigohhh.megusmporigins.inkling.InkFusion;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.inkling.InklingRegistry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.UUID;

// A bola de tinta que os bichos dos Soldados de Tinta atiram (InkBeastEntity): não causa dano, dá um efeito ruim sorteado
// em quem acertar (InkCreature.curse). Passa pelo dono, pelos aliados e pelos outros soldados.
public class InkBallEntity extends ThrowableProjectile {
    private static final float SPEED = 1.15f;
    private static final float SPREAD = 3.0f;
    private static final int MAX_TICKS = 80;

    private static final EntityDataAccessor<Float> DATA_SIZE =
            SynchedEntityData.defineId(InkBallEntity.class, EntityDataSerializers.FLOAT);

    // Só no servidor: o Inkling dono do bicho
    @Nullable
    private UUID inkling;

    public InkBallEntity(EntityType<? extends InkBallEntity> type, Level level) {
        super(type, level);
    }

    static InkBallEntity create(ServerLevel level, InkBeastEntity beast, Vec3 from, Vec3 at, float size) {
        InkBallEntity ball = new InkBallEntity(InklingRegistry.INK_BALL.get(), level);
        ball.setOwner(beast);
        ball.inkling = beast.getOwnerUUID();
        ball.entityData.set(DATA_SIZE, size);
        ball.setPos(from);
        Vec3 way = at.subtract(from);
        // Um pouco acima, pela queda no caminho
        double flight = way.length() / SPEED;
        ball.shoot(way.x, way.y + 0.5 * ball.getDefaultGravity() * flight * flight, way.z, SPEED, SPREAD);
        return ball;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_SIZE, 0.5f);
    }

    public float size() {
        return this.entityData.get(DATA_SIZE);
    }

    @Override
    protected double getDefaultGravity() {
        return 0.02;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            level().addParticle(ParticleTypes.SQUID_INK, getX(), getY(0.5), getZ(), 0.0, 0.0, 0.0);
        } else if (this.tickCount > MAX_TICKS) {
            discard();
        }
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        if (!super.canHitEntity(target) || target instanceof InkCreature || !(target instanceof LivingEntity living)
                || living instanceof Player fused && InkFusion.isInside(fused) || !(level() instanceof ServerLevel level)) {
            return false;
        }
        ServerPlayer owner = this.inkling == null ? null : level.getServer().getPlayerList().getPlayer(this.inkling);
        return owner != null && MediadorAllies.isHarmableFoe(owner, living);
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        super.onHitEntity(result);
        if (result.getEntity() instanceof LivingEntity living) {
            InkCreature.curse(living, this.inkling, this);
        }
    }

    @Override
    protected void onHit(HitResult result) {
        super.onHit(result);
        if (level() instanceof ServerLevel level) {
            Vec3 at = result.getLocation();
            level.sendParticles(ParticleTypes.SQUID_INK, at.x, at.y, at.z, 14, 0.2, 0.2, 0.2, 0.05);
            level.playSound(null, at.x, at.y, at.z, SoundEvents.SLIME_BLOCK_BREAK, SoundSource.PLAYERS, 0.7f, 0.8f);
            discard();
        }
    }
}
