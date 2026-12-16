package com.drigohhh.megusmporigins.entity.clowntown;

import com.drigohhh.megusmporigins.clowntown.DelusionsGift;
import com.drigohhh.megusmporigins.registry.clowntown.ClownTownRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

// Um presente pequeno do Delusion's Gift (baú natalino simples, 10% menor): pula do presente grande num arco até o ponto
// sorteado (até 7 blocos), com a frente virada para fora. OPEN_DELAY depois de cair, ele abre a tampa e solta o efeito do
// arremesso (DelusionsGift.open); com a nuvem de veneno no chão, ele cuida dela (DelusionsGift.tickCloud). Fica aberto
// por DelusionsGift.EFFECT_TICKS e some numa fumaça, levando a nuvem junto. Não toma dano, não pode ser mirado nem
// empurrado e nunca é salvo com o mundo (o arremesso só existe na memória do servidor).
public class SmallGiftEntity extends Entity implements GiftVisual {
    private static final EntityDataAccessor<Boolean> DATA_OPEN =
            SynchedEntityData.defineId(SmallGiftEntity.class, EntityDataSerializers.BOOLEAN);

    // 0,5s depois de cair
    private static final int OPEN_DELAY = 10;
    // No ar por mais que isso (preso, afundando na água): abre onde estiver
    private static final int MAX_AIR_TICKS = 60;
    private static final double GRAVITY = 0.06;
    // O pulo: a altura inicial fixa; a velocidade na horizontal é a que leva até o ponto no tempo do pulo
    private static final double HOP_SPEED = 0.55;
    private static final double HOP_TICKS = 2 * HOP_SPEED / GRAVITY;
    // A tampa abre em 1/LID_SPEED ticks
    private static final float LID_SPEED = 0.1f;

    // Só no servidor
    @Nullable
    private DelusionsGift.GiftThrow giftThrow;
    private int landedAt = -1;
    private int openedAt = -1;
    @Nullable
    private AreaEffectCloud cloud;

    // Só no cliente: a tampa
    private float lid;
    private float lidO;

    public SmallGiftEntity(EntityType<? extends SmallGiftEntity> type, Level level) {
        super(type, level);
    }

    // Pula de from até from + (dx, 0, dz)
    public SmallGiftEntity(ServerLevel level, Vec3 from, double dx, double dz, DelusionsGift.GiftThrow giftThrow) {
        this(ClownTownRegistry.SMALL_GIFT.get(), level);
        this.giftThrow = giftThrow;
        this.setPos(from);
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        this.setYRot(yaw);
        this.yRotO = yaw;
        this.setDeltaMovement(dx / HOP_TICKS, HOP_SPEED, dz / HOP_TICKS);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_OPEN, false);
    }

    @Nullable
    public DelusionsGift.GiftThrow giftThrow() {
        return this.giftThrow;
    }

    public boolean isOpen() {
        return this.entityData.get(DATA_OPEN);
    }

    // Quanto falta para ele sumir (a nuvem de veneno dura até lá)
    public int openTicksLeft() {
        return this.openedAt < 0 ? DelusionsGift.EFFECT_TICKS : DelusionsGift.EFFECT_TICKS - (this.tickCount - this.openedAt);
    }

    public void setCloud(AreaEffectCloud cloud) {
        if (this.cloud != null) {
            this.cloud.discard();
        }
        this.cloud = cloud;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            this.lidO = this.lid;
            if (isOpen()) {
                this.lid = Math.min(1.0f, this.lid + LID_SPEED);
            } else {
                fly();
            }
            return;
        }
        if (this.giftThrow == null || this.getY() < this.level().getMinBuildHeight() - 16) {
            this.discard();
            return;
        }
        if (this.openedAt < 0) {
            fly();
            if (this.landedAt < 0 && (this.onGround() || this.tickCount > MAX_AIR_TICKS)) {
                this.landedAt = this.tickCount;
                this.setDeltaMovement(Vec3.ZERO);
            }
            if (this.landedAt >= 0 && this.tickCount - this.landedAt >= OPEN_DELAY) {
                this.openedAt = this.tickCount;
                this.entityData.set(DATA_OPEN, true);
                DelusionsGift.open(this, this.giftThrow);
            }
            return;
        }
        if (this.cloud != null) {
            if (this.cloud.isRemoved()) {
                this.cloud = null;
            } else {
                DelusionsGift.tickCloud(this, this.giftThrow, this.cloud);
            }
        }
        if (this.tickCount - this.openedAt >= DelusionsGift.EFFECT_TICKS) {
            DelusionsGift.poof((ServerLevel) this.level(), this.position());
            this.discard();
        }
    }

    // O arco do pulo (nos dois lados, para o cliente não esperar o servidor): sem arrasto no ar, para no chão e perde o
    // embalo ao bater de lado num bloco
    private void fly() {
        if (this.onGround() && this.landedAt >= 0) {
            return;
        }
        Vec3 velocity = this.getDeltaMovement().add(0.0, -GRAVITY, 0.0);
        this.move(MoverType.SELF, velocity);
        if (this.horizontalCollision) {
            velocity = new Vec3(0.0, velocity.y, 0.0);
        }
        this.setDeltaMovement(this.onGround() ? Vec3.ZERO : velocity);
    }

    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        if (!this.level().isClientSide) {
            DelusionsGift.forget(this);
            if (this.cloud != null) {
                this.cloud.discard();
                this.cloud = null;
            }
        }
    }

    // ===== Desenho =====

    @Override
    public boolean isDouble() {
        return false;
    }

    @Override
    public float lidOpenness(float partialTick) {
        return Mth.lerp(partialTick, this.lidO, this.lid);
    }

    @Override
    public float shake(float partialTick) {
        return 0.0f;
    }

    // ===== Sem interação =====

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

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
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    @Override
    public boolean canChangeDimensions(Level from, Level to) {
        return false;
    }
}
