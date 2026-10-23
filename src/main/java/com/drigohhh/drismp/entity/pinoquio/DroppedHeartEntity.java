package com.drigohhh.drismp.entity.pinoquio;

import com.drigohhh.drismp.pinoquio.HeartTracker;
import com.drigohhh.drismp.registry.pinoquio.PinoquioRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

// O Órgão P caído no chão. Não é a entidade de item vanilla (o NeoForge troca a entidade quando o item cai, ver
// ClockworkHeartItem.createEntity): assim funis, hoppers, o Create, ímãs de item e mods de limpeza não o enxergam, só
// jogadores o pegam, e nada o destrói (fogo, lava, explosão, cacto, tempo). Cai, boia e escorrega como um item comum
// (a física é a do ItemEntity vanilla). O pulsar e as vozes, a vida do coração e o que acontece no /kill e no vazio ficam em
// HeartTracker. No cliente, DroppedHeartRenderer o desenha como um item caído que treme.
public class DroppedHeartEntity extends Entity {
    private static final EntityDataAccessor<ItemStack> DATA_ITEM =
            SynchedEntityData.defineId(DroppedHeartEntity.class, EntityDataSerializers.ITEM_STACK);
    // Ejetado do peito ou largado por alguém, ele voa um pouco antes de poder ser pego (o mesmo tempo do vanilla)
    public static final int PICKUP_DELAY = 40;

    private int pickupDelay;
    // Só para o desenho: em que ponto do sobe-e-desce ele começa, como no item vanilla
    public final float bobOffset;

    public DroppedHeartEntity(EntityType<? extends DroppedHeartEntity> type, Level level) {
        super(type, level);
        this.bobOffset = this.random.nextFloat() * (float) Math.PI * 2.0f;
    }

    public DroppedHeartEntity(Level level, double x, double y, double z, ItemStack stack) {
        this(PinoquioRegistry.DROPPED_HEART.get(), level);
        setPos(x, y, z);
        setItem(stack);
    }

    // Toma o lugar da entidade de item vanilla, no mesmo ponto e com o mesmo impulso
    public static DroppedHeartEntity replacing(ServerLevel level, Entity location, ItemStack stack) {
        DroppedHeartEntity heart = new DroppedHeartEntity(level, location.getX(), location.getY(), location.getZ(), stack.copy());
        heart.setDeltaMovement(location.getDeltaMovement());
        if (location instanceof ItemEntity item && item.hasPickUpDelay()) {
            heart.pickupDelay = PICKUP_DELAY;
        }
        HeartTracker.onGround(heart);
        return heart;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_ITEM, ItemStack.EMPTY);
    }

    public ItemStack getItem() {
        return entityData.get(DATA_ITEM);
    }

    public void setItem(ItemStack stack) {
        entityData.set(DATA_ITEM, stack);
    }

    public void setPickupDelay(int ticks) {
        pickupDelay = ticks;
    }

    @Override
    protected double getDefaultGravity() {
        return 0.04;
    }

    // A física do ItemEntity vanilla (sem juntar com outros itens e sem sumir com o tempo)
    @Override
    public void tick() {
        if (getItem().isEmpty()) {
            discard();
            return;
        }
        super.tick();
        if (pickupDelay > 0) {
            pickupDelay--;
        }

        xo = getX();
        yo = getY();
        zo = getZ();
        Vec3 before = getDeltaMovement();
        if (isInWater() && getFluidHeight(FluidTags.WATER) > 0.1) {
            Vec3 motion = getDeltaMovement();
            setDeltaMovement(motion.x * 0.99F, motion.y + (motion.y < 0.06F ? 5.0E-4F : 0.0F), motion.z * 0.99F);
        } else if (isInLava() && getFluidHeight(FluidTags.LAVA) > 0.1) {
            Vec3 motion = getDeltaMovement();
            setDeltaMovement(motion.x * 0.95F, motion.y + (motion.y < 0.06F ? 5.0E-4F : 0.0F), motion.z * 0.95F);
        } else {
            applyGravity();
        }

        if (level().isClientSide) {
            noPhysics = false;
        } else {
            noPhysics = !level().noCollision(this, getBoundingBox().deflate(1.0E-7));
            if (noPhysics) {
                moveTowardsClosestSpace(getX(), (getBoundingBox().minY + getBoundingBox().maxY) / 2.0, getZ());
            }
        }

        if (!onGround() || getDeltaMovement().horizontalDistanceSqr() > 1.0E-5F || (tickCount + getId()) % 4 == 0) {
            move(MoverType.SELF, getDeltaMovement());
            float friction = 0.98F;
            if (onGround()) {
                BlockPos ground = getBlockPosBelowThatAffectsMyMovement();
                friction = level().getBlockState(ground).getFriction(level(), ground, this) * 0.98F;
            }
            setDeltaMovement(getDeltaMovement().multiply(friction, 0.98, friction));
            if (onGround() && getDeltaMovement().y < 0.0) {
                setDeltaMovement(getDeltaMovement().multiply(1.0, -0.5, 1.0));
            }
        }

        if (!level().isClientSide) {
            if (getDeltaMovement().subtract(before).lengthSqr() > 0.01) {
                hasImpulse = true;
            }
            HeartTracker.onGroundTick(this);
        }
    }

    // Só jogadores o pegam, encostando nele como num item comum (com a mesma animação de "voar até a mão")
    @Override
    public void playerTouch(Player player) {
        if (level().isClientSide || pickupDelay > 0 || isRemoved() || !(player instanceof ServerPlayer serverPlayer)
                || !HeartTracker.canPickUp(serverPlayer)) {
            return;
        }
        ItemStack stack = getItem();
        if (serverPlayer.getInventory().add(stack.copy())) {
            // O take() vanilla só manda a animação para itens, flechas e XP; o cliente aceita qualquer entidade
            ((ServerLevel) level()).getChunkSource().broadcast(this,
                    new ClientboundTakeItemEntityPacket(getId(), serverPlayer.getId(), 1));
            HeartTracker.onPickedUp(serverPlayer, stack);
            discard();
        }
    }

    // Nada o destrói: nem fogo, lava, explosão, cacto ou golpes
    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    // Explosões também não o arremessam (longe demais ele poderia acabar no vazio)
    @Override
    public boolean ignoreExplosion(Explosion explosion) {
        return true;
    }

    // /kill: tentaram apagar o Órgão P (o dono virar o coração já tira esta entidade do mundo)
    @Override
    public void kill() {
        if (!level().isClientSide && !isRemoved()) {
            HeartTracker.onHeartKilled(this);
        }
        if (!isRemoved()) {
            discard();
        }
    }

    // Caiu no vazio: o dono morre de vez
    @Override
    protected void onBelowWorld() {
        if (!level().isClientSide && !isRemoved()) {
            HeartTracker.onHeartLostInVoid(this);
        }
        if (!isRemoved()) {
            discard();
        }
    }

    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        return false;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    // Para quem olha (e para mods que mostram o nome da entidade), ele tem o nome do item
    @Override
    protected Component getTypeName() {
        ItemStack stack = getItem();
        return stack.isEmpty() ? super.getTypeName() : stack.getHoverName();
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (!getItem().isEmpty()) {
            tag.put("Item", getItem().save(registryAccess()));
        }
        tag.putShort("PickupDelay", (short) pickupDelay);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        pickupDelay = tag.getShort("PickupDelay");
        setItem(ItemStack.parse(registryAccess(), tag.getCompound("Item")).orElse(ItemStack.EMPTY));
    }
}
