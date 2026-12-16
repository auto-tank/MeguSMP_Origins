package com.drigohhh.megusmporigins.entity.phantomfantasia;

import com.drigohhh.megusmporigins.entity.PlayerLookalike;
import com.drigohhh.megusmporigins.phantomfantasia.Psychosis;
import com.drigohhh.megusmporigins.registry.phantomfantasia.PhantomFantasiaRegistry;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

// O corpo de quem foi mandado para a psicose (Mindless Dungeon): fica no mundo real, paralisado, com a cara, a vida, a
// armadura e os itens nas mãos dele (cópias só de enfeite; o inventário de verdade fica guardado no jogador). No cliente
// o IllusionCloneRenderer (o mesmo da duplicata do Tecelão e da estátua do Pinóquio) o desenha como ele.
// Ele leva dano normalmente, mas nunca fica com menos de 2 corações e nunca morre; não é empurrado nem sofre repulsão.
// Quando o dono volta da psicose, ele reaparece aqui com a vida que o corpo tiver; se o dono não precisa mais dele, o
// corpo some sozinho.
public class PsychosisBodyEntity extends LivingEntity implements PlayerLookalike {
    private static final EntityDataAccessor<Optional<UUID>> DATA_OWNER =
            SynchedEntityData.defineId(PsychosisBodyEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<String> DATA_OWNER_NAME =
            SynchedEntityData.defineId(PsychosisBodyEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Byte> DATA_MODEL_PARTS =
            SynchedEntityData.defineId(PsychosisBodyEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> DATA_LEFT_HANDED =
            SynchedEntityData.defineId(PsychosisBodyEntity.class, EntityDataSerializers.BOOLEAN);
    // 2 corações: menos que isso o corpo não fica
    private static final float MIN_HEALTH = 4.0f;
    private static final int CHECK_INTERVAL = 20;

    private final NonNullList<ItemStack> handItems = NonNullList.withSize(2, ItemStack.EMPTY);
    private final NonNullList<ItemStack> armorItems = NonNullList.withSize(4, ItemStack.EMPTY);
    private float headYaw;
    private float bodyYaw;
    private float pitch;

    public PsychosisBodyEntity(EntityType<? extends PsychosisBodyEntity> type, Level level) {
        super(type, level);
    }

    public static PsychosisBodyEntity create(ServerPlayer owner) {
        PsychosisBodyEntity body = new PsychosisBodyEntity(PhantomFantasiaRegistry.PSYCHOSIS_BODY.get(), owner.level());
        body.copyOwner(owner);
        return body;
    }

    // Com a cara, o lugar, a pose, o equipamento e a vida do dono (também o corpo da Repatriação da Partícula de Deus,
    // RepatriationBodyEntity)
    protected void copyOwner(ServerPlayer owner) {
        moveTo(owner.getX(), owner.getY(), owner.getZ(), owner.yBodyRot, owner.getXRot());
        headYaw = owner.getYHeadRot();
        bodyYaw = owner.yBodyRot;
        pitch = owner.getXRot();
        setPose(owner.getPose() == Pose.CROUCHING ? Pose.CROUCHING : Pose.STANDING);
        entityData.set(DATA_OWNER, Optional.of(owner.getUUID()));
        entityData.set(DATA_OWNER_NAME, owner.getGameProfile().getName());
        entityData.set(DATA_LEFT_HANDED, owner.getMainArm() == HumanoidArm.LEFT);
        byte parts = 0;
        for (PlayerModelPart part : PlayerModelPart.values()) {
            if (owner.isModelPartShown(part)) {
                parts |= (byte) part.getMask();
            }
        }
        entityData.set(DATA_MODEL_PARTS, parts);
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            setItemSlot(slot, owner.getItemBySlot(slot).copy());
        }
        // A mesma vida (e vida máxima) que ele tinha
        AttributeInstance maxHealth = getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) {
            maxHealth.setBaseValue(owner.getMaxHealth());
        }
        setHealth(owner.getHealth());
        lockRotation();
    }

    // Ainda precisam dele (se não, ele some sozinho)
    protected boolean isActive() {
        return Psychosis.isActiveBody(this);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_OWNER, Optional.empty());
        builder.define(DATA_OWNER_NAME, "");
        builder.define(DATA_MODEL_PARTS, (byte) 0);
        builder.define(DATA_LEFT_HANDED, false);
    }

    @Nullable
    @Override
    public UUID getOwnerUUID() {
        return entityData.get(DATA_OWNER).orElse(null);
    }

    @Override
    public boolean isModelPartShown(PlayerModelPart part) {
        return (entityData.get(DATA_MODEL_PARTS) & part.getMask()) == part.getMask();
    }

    @Override
    public boolean isFrozen() {
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        lockRotation();
        if (!level().isClientSide && tickCount % CHECK_INTERVAL == 0 && !isActive()) {
            discard();
        }
    }

    private void lockRotation() {
        setYRot(bodyYaw);
        yRotO = bodyYaw;
        setXRot(pitch);
        xRotO = pitch;
        yHeadRot = yHeadRotO = headYaw;
        yBodyRot = yBodyRotO = bodyYaw;
    }

    // Leva dano até ficar com 2 corações, e nada além disso (nem o /kill nem o vazio passam disso); quem já estava com
    // menos que isso não leva dano nenhum
    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || isRemoved()) {
            return false;
        }
        float allowed = getHealth() - MIN_HEALTH;
        if (allowed <= 0) {
            return false;
        }
        return super.hurt(source, Math.min(amount, allowed));
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.PLAYER_HURT;
    }

    @Override
    protected Component getTypeName() {
        String name = entityData.get(DATA_OWNER_NAME);
        return name.isEmpty() ? super.getTypeName() : Component.literal(name);
    }

    @Override
    public Iterable<ItemStack> getArmorSlots() {
        return armorItems;
    }

    @Override
    public ItemStack getItemBySlot(EquipmentSlot slot) {
        return switch (slot.getType()) {
            case HAND -> handItems.get(slot.getIndex());
            case HUMANOID_ARMOR -> armorItems.get(slot.getIndex());
            default -> ItemStack.EMPTY;
        };
    }

    // Sem o som de equipar do vanilla
    @Override
    public void setItemSlot(EquipmentSlot slot, ItemStack stack) {
        switch (slot.getType()) {
            case HAND -> handItems.set(slot.getIndex(), stack);
            case HUMANOID_ARMOR -> armorItems.set(slot.getIndex(), stack);
            default -> {}
        }
    }

    @Override
    public HumanoidArm getMainArm() {
        return entityData.get(DATA_LEFT_HANDED) ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
    }

    // Paralisado: não é empurrado nem sofre repulsão
    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void doPush(Entity entity) {}

    @Override
    public void knockback(double strength, double x, double z) {}

    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        return false;
    }

    // As cópias do equipamento são só de enfeite: nada cai dele
    @Override
    protected void dropAllDeathLoot(ServerLevel level, DamageSource damageSource) {}

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        UUID owner = getOwnerUUID();
        if (owner != null) {
            tag.putUUID("Owner", owner);
        }
        tag.putString("OwnerName", entityData.get(DATA_OWNER_NAME));
        tag.putByte("ModelParts", entityData.get(DATA_MODEL_PARTS));
        tag.putBoolean("LeftHanded", entityData.get(DATA_LEFT_HANDED));
        tag.putFloat("HeadYaw", headYaw);
        tag.putFloat("BodyYaw", bodyYaw);
        tag.putFloat("Pitch", pitch);
        tag.putBoolean("Crouching", getPose() == Pose.CROUCHING);
        tag.put("HandItems", saveItems(handItems));
        tag.put("ArmorItems", saveItems(armorItems));
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("Owner")) {
            entityData.set(DATA_OWNER, Optional.of(tag.getUUID("Owner")));
        }
        entityData.set(DATA_OWNER_NAME, tag.getString("OwnerName"));
        entityData.set(DATA_MODEL_PARTS, tag.getByte("ModelParts"));
        entityData.set(DATA_LEFT_HANDED, tag.getBoolean("LeftHanded"));
        headYaw = tag.getFloat("HeadYaw");
        bodyYaw = tag.getFloat("BodyYaw");
        pitch = tag.getFloat("Pitch");
        setPose(tag.getBoolean("Crouching") ? Pose.CROUCHING : Pose.STANDING);
        loadItems(tag.getList("HandItems", Tag.TAG_COMPOUND), handItems);
        loadItems(tag.getList("ArmorItems", Tag.TAG_COMPOUND), armorItems);
        lockRotation();
    }

    private ListTag saveItems(NonNullList<ItemStack> items) {
        ListTag list = new ListTag();
        for (ItemStack stack : items) {
            list.add(stack.saveOptional(registryAccess()));
        }
        return list;
    }

    private void loadItems(ListTag list, NonNullList<ItemStack> items) {
        for (int i = 0; i < items.size() && i < list.size(); i++) {
            items.set(i, ItemStack.parseOptional(registryAccess(), list.getCompound(i)));
        }
    }
}
