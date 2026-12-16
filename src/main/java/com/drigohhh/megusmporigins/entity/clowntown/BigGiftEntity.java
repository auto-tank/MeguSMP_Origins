package com.drigohhh.megusmporigins.entity.clowntown;

import com.drigohhh.megusmporigins.clowntown.DelusionsGift;
import com.drigohhh.megusmporigins.registry.clowntown.ClownTownRegistry;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;

import javax.annotation.Nullable;

// O presente grande do Delusion's Gift (baú duplo natalino, 10% menor). Voa num arco de basquete (sai para cima, ver
// DelusionsGift.THROW_LIFT, e cai com gravidade 1,6x a de uma poção: uns 10 blocos de alcance) com a frente virada para
// onde foi jogado. Se acertar uma criatura que não seja aliada
// da palhaça, perde o embalo e cai aos pés dela; batendo de lado num bloco, cai ali. Caído, ele sacode por WAIT_TICKS e
// explode (DelusionsGift.explode). É um projétil (o ProjectileImpactEvent do acerto vale para o Fóton e outros), mas não
// toma dano, não pode ser mirado e nunca é salvo com o mundo.
public class BigGiftEntity extends Projectile implements GiftVisual {
    private static final EntityDataAccessor<Boolean> DATA_LANDED =
            SynchedEntityData.defineId(BigGiftEntity.class, EntityDataSerializers.BOOLEAN);

    private static final double GRAVITY = 0.08;
    private static final double DRAG = 0.99;
    // 1s inteiro caído antes de explodir
    public static final int WAIT_TICKS = 20;
    // No ar por mais que isso (preso numa teia, afundando na água): conta como caído onde estiver
    private static final int MAX_AIR_TICKS = 100;

    // Só no servidor
    @Nullable
    private DelusionsGift.GiftThrow giftThrow;
    private int landedAt = -1;
    // Perdeu o embalo (acertou alguém ou bateu de lado): só cai
    private boolean dropping;

    // Só no cliente: há quanto tempo está caído (para sacudir)
    private int landedTicks;

    public BigGiftEntity(EntityType<? extends BigGiftEntity> type, Level level) {
        super(type, level);
    }

    public BigGiftEntity(ServerLevel level, ServerPlayer owner, DelusionsGift.GiftThrow giftThrow) {
        this(ClownTownRegistry.BIG_GIFT.get(), level);
        this.setOwner(owner);
        this.giftThrow = giftThrow;
        this.setPos(owner.getX(), owner.getEyeY() - 0.5, owner.getZ());
        this.setYRot(owner.getYRot());
        this.yRotO = owner.getYRot();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_LANDED, false);
    }

    public boolean isLanded() {
        return this.entityData.get(DATA_LANDED);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            if (isLanded()) {
                this.landedTicks++;
            } else {
                fly();
            }
            return;
        }
        if (this.giftThrow == null || this.getY() < this.level().getMinBuildHeight() - 16) {
            this.discard();
            return;
        }
        if (this.landedAt < 0) {
            if (!this.dropping) {
                checkEntityHit();
            }
            fly();
            if (this.onGround() || this.tickCount > MAX_AIR_TICKS) {
                land();
            }
            return;
        }
        if (this.tickCount - this.landedAt >= WAIT_TICKS) {
            DelusionsGift.explode(this, this.giftThrow);
            this.discard();
        }
    }

    // Uma criatura no caminho deste tick (o evento de impacto pode ser cancelado, como no Fóton)
    private void checkEntityHit() {
        Vec3 velocity = this.getDeltaMovement();
        Vec3 from = this.position();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(this.level(), this, from, from.add(velocity),
                this.getBoundingBox().expandTowards(velocity).inflate(1.0), this::canHitEntity);
        if (hit != null && !EventHooks.onProjectileImpact(this, hit)) {
            dropOn(hit.getEntity());
        }
    }

    // Acertou: cai aos pés do alvo (se couber ali)
    private void dropOn(Entity target) {
        this.dropping = true;
        Vec3 feet = new Vec3(target.getX(), this.getY(), target.getZ());
        if (this.level().noCollision(this, this.getBoundingBox().move(feet.subtract(this.position())))) {
            this.setPos(feet);
        }
        this.setDeltaMovement(0.0, Math.min(this.getDeltaMovement().y, 0.0), 0.0);
        this.hasImpulse = true;
    }

    // O arco (nos dois lados, para o cliente não esperar o servidor)
    private void fly() {
        if (this.onGround() && this.landedAt >= 0) {
            return;
        }
        Vec3 velocity = this.getDeltaMovement().scale(DRAG).add(0.0, -GRAVITY, 0.0);
        this.move(MoverType.SELF, velocity);
        if (this.horizontalCollision) {
            velocity = new Vec3(0.0, velocity.y, 0.0);
            this.dropping = true;
        }
        this.setDeltaMovement(this.onGround() ? Vec3.ZERO : velocity);
    }

    private void land() {
        this.landedAt = this.tickCount;
        this.setDeltaMovement(Vec3.ZERO);
        this.hasImpulse = true;
        this.entityData.set(DATA_LANDED, true);
        this.level().playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS,
                0.35f, 1.5f);
        this.level().playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.CHEST_LOCKED,
                SoundSource.PLAYERS, 1.0f, 0.7f);
    }

    // Só criaturas que não são aliadas da palhaça (nem ela mesma logo que joga, como todo projétil)
    @Override
    protected boolean canHitEntity(Entity target) {
        return super.canHitEntity(target) && target instanceof LivingEntity && !(target instanceof ArmorStand)
                && this.giftThrow != null && this.level() instanceof ServerLevel level
                && !DelusionsGift.spared(level, this.giftThrow.owner, target);
    }

    // ===== Desenho =====

    @Override
    public boolean isDouble() {
        return true;
    }

    @Override
    public float lidOpenness(float partialTick) {
        return 0.0f;
    }

    // Sacode cada vez mais forte até explodir
    @Override
    public float shake(float partialTick) {
        if (!isLanded()) {
            return 0.0f;
        }
        return Mth.clamp((this.landedTicks + partialTick) / WAIT_TICKS, 0.0f, 1.0f);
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
