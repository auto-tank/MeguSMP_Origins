package com.drigohhh.drismp.entity.skyborn;

import com.drigohhh.drismp.registry.skyborn.SkybornRegistry;
import com.drigohhh.drismp.skyborn.DreamLance;
import com.drigohhh.drismp.skyborn.Skyborn;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

// A lança branca da Skyborn (desenhada com o modelo do Ignidraco todo branco, SkyLanceRenderer):
// - FLYING: arremessada pelo Paradeiro dos Sonhos, voa reto (sem gravidade) até RANGE blocos de onde saiu; acertando uma
//   criatura que a Skyborn pode atingir ou um bloco, avisa o DreamLance (que dá o dano, prende ou encerra);
// - LATCHED: cravada no alvo, acompanhando-o (com a corrente até a mão da dona, SkybornClient), iluminando em volta como
//   uma tocha (um bloco de luz invisível que vai junto, updateLight);
// - VISUAL: uma das lanças do Ultimato, só o desenho: voa reta até o alvo e some.
public class SkyLanceEntity extends Projectile {
    public static final byte FLYING = 0;
    public static final byte LATCHED = 1;
    public static final byte VISUAL = 2;
    public static final double RANGE = 25.0;
    private static final double SPEED = 2.5;

    private static final EntityDataAccessor<Byte> DATA_STATE =
            SynchedEntityData.defineId(SkyLanceEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> DATA_TARGET =
            SynchedEntityData.defineId(SkyLanceEntity.class, EntityDataSerializers.INT);

    // A luz de uma tocha
    private static final int LIGHT_LEVEL = 14;

    private Vec3 start = Vec3.ZERO;
    private int visualTicks;
    // Onde está o bloco de luz da lança presa (só no servidor), ou null
    @Nullable
    private BlockPos lightPos;

    public SkyLanceEntity(EntityType<? extends SkyLanceEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    // Arremessada da altura dos olhos, na direção da mira
    public static SkyLanceEntity thrown(ServerPlayer owner) {
        SkyLanceEntity lance = new SkyLanceEntity(SkybornRegistry.SKY_LANCE.get(), owner.level());
        lance.setOwner(owner);
        Vec3 eye = owner.getEyePosition();
        lance.setPos(eye.x, eye.y - 0.1, eye.z);
        lance.start = lance.position();
        lance.fly(owner.getViewVector(1.0f).scale(SPEED));
        return lance;
    }

    // Uma lança do Ultimato: de from até o alvo em ticks, e some
    public static SkyLanceEntity visual(ServerPlayer owner, Vec3 from, Vec3 to, int ticks) {
        SkyLanceEntity lance = new SkyLanceEntity(SkybornRegistry.SKY_LANCE.get(), owner.level());
        lance.setOwner(owner);
        lance.setPos(from);
        lance.visualTicks = ticks;
        lance.entityData.set(DATA_STATE, VISUAL);
        lance.fly(to.subtract(from).scale(1.0 / ticks));
        return lance;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_STATE, FLYING);
        builder.define(DATA_TARGET, -1);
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
        this.entityData.set(DATA_TARGET, target.getId());
        this.entityData.set(DATA_STATE, LATCHED);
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
            return;
        }
        switch (state()) {
            case FLYING -> tickFlying();
            case LATCHED -> {
                Entity target = latchedTarget();
                if (target != null) {
                    follow(target);
                }
                updateLight();
            }
            default -> {
                this.setPos(this.position().add(this.getDeltaMovement()));
                if (--this.visualTicks <= 0) {
                    this.discard();
                }
            }
        }
    }

    private void tickFlying() {
        ServerPlayer owner = this.getOwner() instanceof ServerPlayer player ? player : null;
        if (owner == null) {
            this.discard();
            return;
        }
        HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
        if (hit instanceof EntityHitResult entityHit && entityHit.getEntity() instanceof LivingEntity target) {
            this.setPos(hit.getLocation());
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

    // ===== A luz da lança presa =====

    // Um bloco de luz invisível do vanilla (minecraft:light, o do criativo), com a luz de uma tocha, no espaço livre (ar ou
    // água parada) onde a lança está; sai de lá quando ela se move ou some
    private void updateLight() {
        BlockPos want = BlockPos.containing(this.position().add(0.0, this.getBbHeight() / 2.0, 0.0));
        if (want.equals(this.lightPos)) {
            return;
        }
        clearLight();
        Level level = this.level();
        BlockState state = level.getBlockState(want);
        boolean water = state.is(Blocks.WATER) && state.getFluidState().isSource();
        if (state.isAir() || water) {
            BlockState light = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, LIGHT_LEVEL)
                    .setValue(LightBlock.WATERLOGGED, water);
            if (level.setBlock(want, light, Block.UPDATE_ALL)) {
                this.lightPos = want;
            }
        }
    }

    private void clearLight() {
        if (this.lightPos == null) {
            return;
        }
        Level level = this.level();
        BlockState state = level.getBlockState(this.lightPos);
        if (state.is(Blocks.LIGHT)) {
            level.setBlock(this.lightPos, state.getValue(LightBlock.WATERLOGGED)
                    ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        this.lightPos = null;
    }

    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (!this.level().isClientSide) {
            clearLight();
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
