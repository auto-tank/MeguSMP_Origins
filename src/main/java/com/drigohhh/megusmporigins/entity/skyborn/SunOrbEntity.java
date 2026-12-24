package com.drigohhh.megusmporigins.entity.skyborn;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.network.SkybornFxPayload;
import com.drigohhh.megusmporigins.registry.skyborn.SkybornRegistry;
import com.drigohhh.megusmporigins.skyborn.Skyborn;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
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
// A explosão: raio EXPLOSION_RADIUS (10, bem maior que a de um creeper carregado), todos os blocos destruídos caem como item (a
// interação de TNT), o dano nas criaturas é o vanilla reduzido para no máximo MAX_DAMAGE no centro, e ela atinge todo
// mundo, inclusive a própria Skyborn. Blocos de áreas protegidas não são destruídos (onDetonate), e um em cada três
// espaços livres que ela abriu pega fogo branco (como o fogo do fireball do Ghast).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public class SunOrbEntity extends Projectile {
    public static final float MIN_RADIUS = 0.3f;
    public static final float MAX_RADIUS = 3.0f;
    // Canalizando: quanto acima dos olhos da Skyborn fica a borda de baixo do sol
    private static final double HEAD_GAP = 2.1;
    private static final float EXPLOSION_RADIUS = 10.0f;
    // O dano no centro de uma explosão vanilla desse tamanho (7 × 2 × 10 + 1) e o máximo desta
    private static final float VANILLA_CENTER_DAMAGE = 141.0f;
    private static final float MAX_DAMAGE = 30.0f;
    private static final double ACCELERATION = 0.1;
    private static final double DRAG = 0.95;
    private static final int MAX_FLIGHT_TICKS = 300;
    private static final float PILLAR_HEIGHT = 15.0f;
    // Quem vê os efeitos do impacto (SkybornFx)
    private static final double FX_RANGE = 96.0;
    private static final int TRAIL_LENGTH = 10;

    private static final EntityDataAccessor<Boolean> DATA_CHARGING =
            SynchedEntityData.defineId(SunOrbEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> DATA_RADIUS =
            SynchedEntityData.defineId(SunOrbEntity.class, EntityDataSerializers.FLOAT);

    // As últimas posições do centro dele no voo, da mais nova para a mais velha (o rastro de luz, só no cliente)
    public final List<Vec3> trail = new ArrayList<>();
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

    // O centro do sol canalizando, acima da cabeça de quem tem os olhos em eye (mais alto quanto maior). O servidor põe a
    // entidade aí a cada tick; o desenho (SunOrbRenderer) usa a mesma conta a cada quadro, para ele seguir a cabeça liso
    public static Vec3 aboveHead(Vec3 eye, float radius) {
        return eye.add(0.0, HEAD_GAP + radius, 0.0);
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
            if (!isCharging()) {
                this.trail.add(0, this.position().add(0.0, this.getBbHeight() / 2.0, 0.0));
                if (this.trail.size() > TRAIL_LENGTH) {
                    this.trail.remove(this.trail.size() - 1);
                }
            }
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
        // A explosão vanilla, com as partículas trocadas pela chama branca e o clarão (a explosão de luz vem do SkybornFx)
        level.explode(this, source, new LimitedDamage(), this.getX(), this.getY(), this.getZ(), EXPLOSION_RADIUS,
                false, Level.ExplosionInteraction.TNT, SkybornRegistry.WHITE_FLAME.get(), ParticleTypes.FLASH,
                SoundEvents.GENERIC_EXPLODE);
        for (BlockPos pos : this.blasted) {
            if (this.random.nextInt(3) == 0) {
                Skyborn.placeWhiteFire(owner, level, pos);
            }
        }
        Vec3 center = this.position();
        Skyborn.farParticles(level, SkybornRegistry.WHITE_FLAME.get(), center.x, center.y, center.z, 160, 2.5, 2.5, 2.5, 0.25);
        // A explosão de luz, a onda de choque pelo chão, a coluna de fogo branco e a tremida leve, para quem está perto
        SkybornFxPayload.send(level, SkybornFxPayload.LIGHT_BURST, center, EXPLOSION_RADIUS, FX_RANGE);
        SkybornFxPayload.send(level, SkybornFxPayload.SHOCKWAVE, Skyborn.groundAt(level, center).getCenter()
                .subtract(0.0, 0.5, 0.0), EXPLOSION_RADIUS + 2.0f, FX_RANGE);
        SkybornFxPayload.send(level, SkybornFxPayload.PILLAR, center, PILLAR_HEIGHT, FX_RANGE);
        SkybornFxPayload.send(level, SkybornFxPayload.SHAKE, center, 1.0f, FX_RANGE);
        // O som pesado do impacto por cima da explosão: o trovão, a âncora se esvaziando e o sino grave
        level.playSound(null, center.x, center.y, center.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS,
                3.0f, 0.7f);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(),
                SoundSource.PLAYERS, 2.5f, 0.6f);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 2.0f, 0.7f);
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
