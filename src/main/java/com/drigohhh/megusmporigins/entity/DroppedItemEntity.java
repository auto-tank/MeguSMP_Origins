package com.drigohhh.megusmporigins.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

// Um item caído que não é a entidade de item vanilla (o NeoForge troca a entidade quando o item cai, ver
// Item.hasCustomEntity e Item.createEntity): assim mobs que pegam itens (do vanilla ou de qualquer mod), funis, o Create,
// ímãs de item e mods de limpeza não o enxergam, só jogadores o pegam, encostando nele (playerTouch de cada um). Cai, boia
// e escorrega como um item comum (a física é a do ItemEntity vanilla, sem juntar com outros itens). No cliente,
// DroppedItemRenderer o desenha.
// Quem usa: o Órgão P do Pinóquio (DroppedHeartEntity) e o Orbe Espectral do Monarca (SpectralOrbEntity).
public abstract class DroppedItemEntity extends Entity {
    private static final EntityDataAccessor<ItemStack> DATA_ITEM =
            SynchedEntityData.defineId(DroppedItemEntity.class, EntityDataSerializers.ITEM_STACK);

    private int pickupDelay;
    // Só para o desenho: em que ponto do sobe-e-desce ele começa, como no item vanilla
    public final float bobOffset;

    protected DroppedItemEntity(EntityType<? extends DroppedItemEntity> type, Level level) {
        super(type, level);
        this.bobOffset = this.random.nextFloat() * (float) Math.PI * 2.0f;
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

    public boolean hasPickupDelay() {
        return pickupDelay > 0;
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
            serverTick();
        }
    }

    // Só no servidor, no fim de cada tick
    protected void serverTick() {}

    // A animação do item "voando até a mão". O take() vanilla só a manda para itens, flechas e XP; o cliente aceita
    // qualquer entidade
    protected void sendTakeAnimation(Player player) {
        ((ServerLevel) level()).getChunkSource().broadcast(this, new ClientboundTakeItemEntityPacket(getId(), player.getId(), 1));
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
