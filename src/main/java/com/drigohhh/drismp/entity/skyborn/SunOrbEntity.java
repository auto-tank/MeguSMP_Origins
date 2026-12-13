package com.drigohhh.drismp.entity.skyborn;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.registry.skyborn.SkybornRegistry;
import com.drigohhh.drismp.skyborn.Skyborn;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ExplosionEvent;

import java.util.ArrayList;
import java.util.List;

// O sol do Amanhecer: Segundo Sol. Enquanto a Skyborn canaliza (SecondSun) ele fica parado acima da cabeça dela,
// crescendo de MIN_RADIUS até MAX_RADIUS e soltando chamas brancas; arremessado, voa como a bola de fogo do Ghast (acelera
// ACCELERATION por tick na direção da mira, com o mesmo arrasto) e explode no que tocar (ou some depois de MAX_FLIGHT_TICKS).
// A explosão: do tamanho da de um creeper carregado (EXPLOSION_RADIUS), todos os blocos destruídos caem como item (a
// interação de TNT), o dano nas criaturas é o vanilla reduzido para no máximo MAX_DAMAGE no centro, e ela atinge todo
// mundo, inclusive a própria Skyborn. Blocos de áreas protegidas não são destruídos (onDetonate), e um em cada três
// espaços livres que ela abriu pega fogo branco (como o fogo do fireball do Ghast).
@EventBusSubscriber(modid = DriSMP.MODID)
public class SunOrbEntity extends Projectile {
    public static final float MIN_RADIUS = 0.3f;
    public static final float MAX_RADIUS = 3.0f;
    private static final float EXPLOSION_RADIUS = 6.0f;
    // O dano no centro de uma explosão vanilla desse tamanho (7 × 2 × 6 + 1) e o máximo desta
    private static final float VANILLA_CENTER_DAMAGE = 85.0f;
    private static final float MAX_DAMAGE = 30.0f;
    private static final double ACCELERATION = 0.1;
    private static final double DRAG = 0.95;
    private static final int MAX_FLIGHT_TICKS = 300;

    private static final EntityDataAccessor<Boolean> DATA_CHARGING =
            SynchedEntityData.defineId(SunOrbEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> DATA_RADIUS =
            SynchedEntityData.defineId(SunOrbEntity.class, EntityDataSerializers.FLOAT);

    private Vec3 direction = Vec3.ZERO;
    private int flightTicks;
    // Os espaços que a explosão abriu (já sem os das áreas protegidas), para o fogo branco
    private List<BlockPos> blasted = List.of();

    public SunOrbEntity(EntityType<? extends SunOrbEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    public SunOrbEntity(ServerPlayer owner, Vec3 position) {
        this(SkybornRegistry.SUN_ORB.get(), owner.level());
        this.setOwner(owner);
        this.setPos(position);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_CHARGING, true);
        builder.define(DATA_RADIUS, MIN_RADIUS);
    }

    public boolean isCharging() {
        return this.entityData.get(DATA_CHARGING);
    }

    public float radius() {
        return this.entityData.get(DATA_RADIUS);
    }

    public void setRadius(float radius) {
        this.entityData.set(DATA_RADIUS, radius);
    }

    // Arremessado: daqui para frente ele voa sozinho
    public void launch(Vec3 aim) {
        this.direction = aim.normalize();
        this.setDeltaMovement(this.direction.scale(ACCELERATION));
        this.entityData.set(DATA_CHARGING, false);
    }

    @Override
    public void tick() {
        super.tick();
        Level level = this.level();
        if (level.isClientSide) {
            flames();
            return;
        }
        if (isCharging()) {
            // Sem o dono (saiu, morreu) a canalização já acabou: SecondSun o apaga; isto é só a garantia
            if (!(this.getOwner() instanceof ServerPlayer owner) || !owner.isAlive()) {
                this.discard();
            }
            return;
        }
        HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
        if (hit.getType() != HitResult.Type.MISS) {
            this.setPos(hit.getLocation());
            explode();
            return;
        }
        Vec3 velocity = this.getDeltaMovement().add(this.direction.scale(ACCELERATION)).scale(DRAG);
        this.setDeltaMovement(velocity);
        this.setPos(this.position().add(velocity));
        if (++this.flightTicks >= MAX_FLIGHT_TICKS || this.getY() < level.getMinBuildHeight() - 64) {
            this.discard();
        }
    }

    // Só a criatura na frente (a própria Skyborn não para o sol que ela mesma arremessou)
    @Override
    protected boolean canHitEntity(Entity target) {
        return super.canHitEntity(target) && target != this.getOwner()
                && !(target instanceof SunOrbEntity) && !(target instanceof SkyLanceEntity);
    }

    private void explode() {
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        ServerPlayer owner = this.getOwner() instanceof ServerPlayer player ? player : null;
        DamageSource source = this.damageSources().explosion(this, owner);
        level.explode(this, source, new LimitedDamage(), this.getX(), this.getY(), this.getZ(), EXPLOSION_RADIUS,
                false, Level.ExplosionInteraction.TNT, ParticleTypes.EXPLOSION, ParticleTypes.EXPLOSION_EMITTER,
                SoundEvents.GENERIC_EXPLODE);
        for (BlockPos pos : this.blasted) {
            if (this.random.nextInt(3) == 0) {
                Skyborn.placeWhiteFire(owner, level, pos);
            }
        }
        level.sendParticles(SkybornRegistry.WHITE_FLAME.get(), this.getX(), this.getY(), this.getZ(), 120,
                2.0, 2.0, 2.0, 0.15);
        level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.BEACON_DEACTIVATE,
                this.getSoundSource(), 2.0f, 1.6f);
        this.discard();
    }

    // As chamas brancas saindo dele (mais quanto maior), no cliente
    private void flames() {
        float radius = radius();
        int count = 2 + (int) (radius * 3);
        Vec3 center = this.position().add(0.0, this.getBbHeight() / 2.0, 0.0);
        for (int i = 0; i < count; i++) {
            Vec3 dir = new Vec3(this.random.nextGaussian(), this.random.nextGaussian(), this.random.nextGaussian())
                    .normalize();
            Vec3 at = center.add(dir.scale(radius * (0.9 + this.random.nextDouble() * 0.2)));
            this.level().addParticle(SkybornRegistry.WHITE_FLAME.get(), at.x, at.y, at.z,
                    dir.x * 0.05, dir.y * 0.05, dir.z * 0.05);
        }
    }

    // O dano vanilla da explosão, reduzido para no máximo MAX_DAMAGE no centro
    private static final class LimitedDamage extends ExplosionDamageCalculator {
        @Override
        public float getEntityDamageAmount(Explosion explosion, Entity entity) {
            return super.getEntityDamageAmount(explosion, entity) * MAX_DAMAGE / VANILLA_CENTER_DAMAGE;
        }
    }

    // Os blocos de áreas protegidas (para a Skyborn) não são destruídos; sem o dono no jogo, nenhum é
    @SubscribeEvent
    public static void onDetonate(ExplosionEvent.Detonate event) {
        if (!(event.getExplosion().getDirectSourceEntity() instanceof SunOrbEntity orb)
                || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        ServerPlayer owner = orb.getOwner() instanceof ServerPlayer player ? player : null;
        event.getAffectedBlocks().removeIf(pos -> owner == null || !Skyborn.canBreak(owner, level, pos));
        orb.blasted = new ArrayList<>(event.getAffectedBlocks());
    }

    // Não fica salvo: depois de um reinício ele não existe mais
    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 160.0 * 160.0;
    }
}
