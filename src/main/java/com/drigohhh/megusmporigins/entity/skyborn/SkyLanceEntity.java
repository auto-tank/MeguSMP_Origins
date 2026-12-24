package com.drigohhh.megusmporigins.entity.skyborn;

import com.drigohhh.megusmporigins.registry.skyborn.SkybornRegistry;
import com.drigohhh.megusmporigins.skyborn.DreamLance;
import com.drigohhh.megusmporigins.skyborn.Skyborn;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

// A lança branca da Skyborn (desenhada com o modelo da partisana todo branco, SkyLanceRenderer):
// - MANIFEST: se formando acima do ombro direito da dona por MANIFEST_TICKS, apontada para onde ela olha (o desenho vai
//   aparecendo, com a luz dourada correndo da ponta ao cabo), antes do arremesso (throwFromHand);
// - FLYING: arremessada pelo Paradeiro dos Sonhos, deixando um rastro de luz, voa reto (sem gravidade) até RANGE blocos de onde saiu; acertando uma
//   criatura que a Skyborn pode atingir ou um bloco, avisa o DreamLance (que dá o dano, prende ou encerra). Acerta quem
//   estiver a até HIT_MARGIN blocos da linha de voo, para bastar mirar na direção geral do alvo (os blocos param antes);
// - LATCHED: atravessada no torso do alvo, acompanhando-o (com a corrente até a mão da dona, SkybornClient). O ângulo em
//   que ela entrou fica guardado em relação ao corpo dele (relativeYaw): o desenho gira junto com o corpo e segue a
//   posição dele a cada quadro (a entidade em si só acompanha de tick em tick), como a Lâmina Ilusória do Dark Slayer. No
//   whiplash (whipping), o alvo deixa um rastro de luz no ar;
// - amarrando (bound): do puxão do Paradeiro dos Sonhos até o fim do atordoamento, a corrente branca enrolada no corpo
//   do alvo; depois do puxão ela fica cravada (PINNED, sem a corrente até a mão) por bindFor ticks e some;
// - VISUAL e PINNED: uma das lanças do Ultimato, só o desenho: voa reta até o alvo (VISUAL) e fica cravada nele (PINNED,
//   como a presa, girando junto com o corpo) até o Ultimato acabar e desfazer todas.
public class SkyLanceEntity extends Projectile {
    public static final byte FLYING = 0;
    public static final byte LATCHED = 1;
    public static final byte VISUAL = 2;
    public static final byte MANIFEST = 3;
    public static final byte PINNED = 4;
    public static final double RANGE = 25.0;
    public static final int MANIFEST_TICKS = 10;
    private static final double SPEED = 2.5;
    // Folga em volta da linha de voo: a caixa de cada criatura é aumentada nisso ao checar o acerto
    private static final float HIT_MARGIN = 1.5f;
    private static final int TRAIL_LENGTH = 8;

    private static final EntityDataAccessor<Byte> DATA_STATE =
            SynchedEntityData.defineId(SkyLanceEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> DATA_TARGET =
            SynchedEntityData.defineId(SkyLanceEntity.class, EntityDataSerializers.INT);
    // Presa: o giro da lança somado ao do corpo do alvo na hora em que entrou (o giro no desenho = isto − o do corpo agora)
    private static final EntityDataAccessor<Float> DATA_RELATIVE_YAW =
            SynchedEntityData.defineId(SkyLanceEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> DATA_WHIPPING =
            SynchedEntityData.defineId(SkyLanceEntity.class, EntityDataSerializers.BOOLEAN);
    // O tamanho do desenho (1 = o normal; a lança gigante do Ultimato é maior)
    private static final EntityDataAccessor<Float> DATA_SCALE =
            SynchedEntityData.defineId(SkyLanceEntity.class, EntityDataSerializers.FLOAT);
    // O alvo amarrado: a corrente branca enrolada no corpo dele (SkybornClient), do puxão até o fim do atordoamento
    private static final EntityDataAccessor<Boolean> DATA_BOUND =
            SynchedEntityData.defineId(SkyLanceEntity.class, EntityDataSerializers.BOOLEAN);

    // O rastro de luz (as últimas posições do centro dela no voo, ou do alvo no whiplash), da mais nova para a mais
    // velha. Só no cliente
    public final List<Vec3> trail = new ArrayList<>();

    private Vec3 start = Vec3.ZERO;
    private int visualTicks;
    // Amarrando depois do puxão (bindFor): quantos ticks ainda fica, cravada, antes de sumir (0 = sem prazo)
    private int bindTicks;
    // A lança do Ultimato: em quem ela fica cravada quando chegar (só no servidor)
    @Nullable
    private LivingEntity pinTarget;

    public SkyLanceEntity(EntityType<? extends SkyLanceEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    // Se formando acima do ombro da dona
    public static SkyLanceEntity manifest(ServerPlayer owner) {
        SkyLanceEntity lance = new SkyLanceEntity(SkybornRegistry.SKY_LANCE.get(), owner.level());
        lance.setOwner(owner);
        lance.entityData.set(DATA_STATE, MANIFEST);
        lance.holdAbove(owner);
        lance.yRotO = lance.getYRot();
        lance.xRotO = lance.getXRot();
        return lance;
    }

    // Arremessada de onde se formou, na direção da mira
    public void throwFromHand(ServerPlayer owner) {
        holdAbove(owner);
        this.start = this.position();
        fly(owner.getViewVector(1.0f).scale(SPEED));
        this.entityData.set(DATA_STATE, FLYING);
    }

    // Acima do ombro direito, apontada para onde ela olha (o mesmo ponto do desenho, handAbove)
    private void holdAbove(ServerPlayer owner) {
        Vec3 at = handAbove(owner.getEyePosition(), owner.getYRot());
        this.setPos(at.x, at.y - this.getBbHeight() * 0.5, at.z);
        this.setYRot(-owner.getYRot());
        this.setXRot(-owner.getXRot());
    }

    // O ponto acima do ombro direito de quem tem os olhos em eye e o giro yaw (o centro da lança se formando)
    public static Vec3 handAbove(Vec3 eye, float yaw) {
        float radians = yaw * Mth.DEG_TO_RAD;
        double rightX = -Mth.cos(radians);
        double rightZ = -Mth.sin(radians);
        return eye.add(rightX * 0.5, 0.45, rightZ * 0.5);
    }

    // Uma lança do Ultimato: de from até o meio do alvo em ticks, e fica cravada nele
    public static SkyLanceEntity visual(ServerPlayer owner, LivingEntity target, Vec3 from, Vec3 to, int ticks) {
        SkyLanceEntity lance = new SkyLanceEntity(SkybornRegistry.SKY_LANCE.get(), owner.level());
        lance.setOwner(owner);
        lance.setPos(from);
        lance.visualTicks = ticks;
        lance.pinTarget = target;
        lance.entityData.set(DATA_STATE, VISUAL);
        lance.fly(to.subtract(from).scale(1.0 / ticks));
        return lance;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_STATE, FLYING);
        builder.define(DATA_TARGET, -1);
        builder.define(DATA_RELATIVE_YAW, 0.0f);
        builder.define(DATA_WHIPPING, false);
        builder.define(DATA_SCALE, 1.0f);
        builder.define(DATA_BOUND, false);
    }

    public float scale() {
        return this.entityData.get(DATA_SCALE);
    }

    public SkyLanceEntity withScale(float scale) {
        this.entityData.set(DATA_SCALE, scale);
        return this;
    }

    public boolean isWhipping() {
        return this.entityData.get(DATA_WHIPPING);
    }

    public void setWhipping(boolean whipping) {
        this.entityData.set(DATA_WHIPPING, whipping);
    }

    public boolean isBound() {
        return this.entityData.get(DATA_BOUND);
    }

    public void setBound(boolean bound) {
        this.entityData.set(DATA_BOUND, bound);
    }

    // Depois do puxão: continua cravada e amarrando o alvo por ticks (sem a corrente até a mão), e some
    public void bindFor(int ticks) {
        setBound(true);
        this.bindTicks = ticks;
        this.entityData.set(DATA_STATE, PINNED);
    }

        public float relativeYaw() {
        return this.entityData.get(DATA_RELATIVE_YAW);
    }

    public byte state() {
        return this.entityData.get(DATA_STATE);
    }

    // Quem está preso (nos dois lados), ou null
    @Nullable
    public Entity latchedTarget() {
        int id = this.entityData.get(DATA_TARGET);
        return id < 0 ? null : this.level().getEntity(id);
    }

    public void latch(LivingEntity target) {
        attach(target, LATCHED);
    }

    // Presa (ou cravada) no alvo, com o ângulo em relação ao corpo dele
    private void attach(LivingEntity target, byte state) {
        this.entityData.set(DATA_TARGET, target.getId());
        this.entityData.set(DATA_RELATIVE_YAW, this.getYRot() + target.yBodyRot);
        this.entityData.set(DATA_STATE, state);
        this.setDeltaMovement(Vec3.ZERO);
        follow(target);
    }

    // A velocidade e a ponta virada para onde ela vai (como a flecha e o tridente)
    private void fly(Vec3 velocity) {
        this.setDeltaMovement(velocity);
        double horizontal = velocity.horizontalDistance();
        this.setYRot((float) (Mth.atan2(velocity.x, velocity.z) * Mth.RAD_TO_DEG));
        this.setXRot((float) (Mth.atan2(velocity.y, horizontal) * Mth.RAD_TO_DEG));
        this.yRotO = this.getYRot();
        this.xRotO = this.getXRot();
    }

    // Cravada no meio do corpo do alvo
    private void follow(Entity target) {
        this.setPos(target.getX(), target.getY() + target.getBbHeight() * 0.5 - this.getBbHeight() * 0.5, target.getZ());
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            recordTrail();
            return;
        }
        switch (state()) {
            case MANIFEST -> {
                if (this.getOwner() instanceof ServerPlayer owner) {
                    holdAbove(owner);
                }
            }
            case FLYING -> tickFlying();
            case LATCHED, PINNED -> {
                Entity target = latchedTarget();
                if (target != null && !target.isRemoved()) {
                    follow(target);
                } else if (state() == PINNED) {
                    this.discard();
                }
                if (this.bindTicks > 0 && --this.bindTicks <= 0) {
                    this.discard();
                }
            }
            default -> {
                this.setPos(this.position().add(this.getDeltaMovement()));
                if (--this.visualTicks <= 0) {
                    if (this.pinTarget != null && this.pinTarget.isAlive() && !this.pinTarget.isRemoved()) {
                        attach(this.pinTarget, PINNED);
                    } else {
                        this.discard();
                    }
                }
            }
        }
    }

    // O rastro: o centro dela voando, ou o do alvo no whiplash; fora disso, nada
    private void recordTrail() {
        Vec3 point = null;
        if (state() == FLYING) {
            point = this.position().add(0.0, this.getBbHeight() * 0.5, 0.0);
        } else if (state() == LATCHED && isWhipping() && latchedTarget() instanceof Entity target) {
            point = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0);
        }
        if (point == null) {
            this.trail.clear();
            return;
        }
        this.trail.add(0, point);
        if (this.trail.size() > TRAIL_LENGTH) {
            this.trail.remove(this.trail.size() - 1);
        }
    }

    private void tickFlying() {
        ServerPlayer owner = this.getOwner() instanceof ServerPlayer player ? player : null;
        if (owner == null) {
            this.discard();
            return;
        }
        // Primeiro os blocos (a lança não acerta através de parede), depois as criaturas até onde ela chega neste tick,
        // com a folga HIT_MARGIN em volta da linha
        Vec3 from = this.position();
        Vec3 motion = this.getDeltaMovement();
        HitResult hit = this.level().clip(new ClipContext(from, from.add(motion), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, this));
        Vec3 to = hit.getType() == HitResult.Type.MISS ? from.add(motion) : hit.getLocation();
        EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(this.level(), this, from, to,
                this.getBoundingBox().expandTowards(motion).inflate(HIT_MARGIN + 1.0), this::canHitEntity, HIT_MARGIN);
        if (entityHit != null && entityHit.getEntity() instanceof LivingEntity target) {
            this.setPos(entityHit.getLocation());
            DreamLance.onHit(owner, this, target);
            return;
        }
        if (hit.getType() == HitResult.Type.BLOCK) {
            DreamLance.onMiss(owner, this);
            return;
        }
        this.setPos(this.position().add(this.getDeltaMovement()));
        if (this.position().distanceTo(this.start) > RANGE) {
            DreamLance.onMiss(owner, this);
        }
    }

    @Override
    protected boolean canHitEntity(Entity target) {
        return super.canHitEntity(target) && this.getOwner() instanceof ServerPlayer owner
                && Skyborn.isTarget(owner, target);
    }

    // Não fica salva: depois de um reinício ela não existe mais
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
        return distance < 128.0 * 128.0;
    }
}
