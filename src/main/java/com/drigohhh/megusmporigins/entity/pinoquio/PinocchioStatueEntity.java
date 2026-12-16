package com.drigohhh.megusmporigins.entity.pinoquio;

import com.drigohhh.megusmporigins.entity.PlayerLookalike;
import com.drigohhh.megusmporigins.pinoquio.ClockworkBody;
import com.drigohhh.megusmporigins.registry.pinoquio.PinoquioRegistry;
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
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

// O corpo do Pinóquio que fica para trás enquanto ele anda como o coração: uma estátua com a cara dele, parada na pose
// e na direção em que ele petrificou, com cópias (só de enfeite) do que ele vestia e segurava. No cliente o
// IllusionCloneRenderer (o mesmo da duplicata do Tecelão) a desenha como ele.
// Nada a machuca nem a empurra; se o vazio ou o /kill a destroem, o dono morre de vez (ver ClockworkBody). O dono, em
// forma de coração, volta para o corpo clicando nela com o botão direito. Ela fica salva no mundo e, se o dono não
// precisa mais dela (voltou ou morreu), some sozinha.
public class PinocchioStatueEntity extends LivingEntity implements PlayerLookalike {
    private static final EntityDataAccessor<Optional<UUID>> DATA_OWNER =
            SynchedEntityData.defineId(PinocchioStatueEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<String> DATA_OWNER_NAME =
            SynchedEntityData.defineId(PinocchioStatueEntity.class, EntityDataSerializers.STRING);
    // Camadas da skin (chapéu, jaqueta, mangas...) e mão principal do dono, para a estátua ficar igual a ele
    private static final EntityDataAccessor<Byte> DATA_MODEL_PARTS =
            SynchedEntityData.defineId(PinocchioStatueEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> DATA_LEFT_HANDED =
            SynchedEntityData.defineId(PinocchioStatueEntity.class, EntityDataSerializers.BOOLEAN);
    private static final int CHECK_INTERVAL = 20;

    private final NonNullList<ItemStack> handItems = NonNullList.withSize(2, ItemStack.EMPTY);
    private final NonNullList<ItemStack> armorItems = NonNullList.withSize(4, ItemStack.EMPTY);
    // Para onde a cabeça, o corpo e o olhar estavam virados quando ele parou
    private float headYaw;
    private float bodyYaw;
    private float pitch;

    public PinocchioStatueEntity(EntityType<? extends PinocchioStatueEntity> type, Level level) {
        super(type, level);
    }

    public static PinocchioStatueEntity create(ServerPlayer owner) {
        PinocchioStatueEntity statue = new PinocchioStatueEntity(PinoquioRegistry.STATUE.get(), owner.level());
        statue.moveTo(owner.getX(), owner.getY(), owner.getZ(), owner.yBodyRot, owner.getXRot());
        statue.headYaw = owner.getYHeadRot();
        statue.bodyYaw = owner.yBodyRot;
        statue.pitch = owner.getXRot();
        statue.setPose(owner.getPose());
        statue.entityData.set(DATA_OWNER, Optional.of(owner.getUUID()));
        statue.entityData.set(DATA_OWNER_NAME, owner.getGameProfile().getName());
        statue.entityData.set(DATA_LEFT_HANDED, owner.getMainArm() == HumanoidArm.LEFT);
        byte parts = 0;
        for (PlayerModelPart part : PlayerModelPart.values()) {
            if (owner.isModelPartShown(part)) {
                parts |= (byte) part.getMask();
            }
        }
        statue.entityData.set(DATA_MODEL_PARTS, parts);
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            statue.setItemSlot(slot, owner.getItemBySlot(slot).copy());
        }
        statue.lockRotation();
        return statue;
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

    // Enquanto a estátua existe, o modelo do dono no CPM é o do coração: ela fica com a skin dele
    @Override
    public boolean wearsOwnerModel() {
        return false;
    }

    @Override
    public boolean isFrozen() {
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        lockRotation();
        if (!level().isClientSide && tickCount % CHECK_INTERVAL == 0 && !ClockworkBody.isActiveStatue(this)) {
            discard();
        }
    }

    // Nunca gira
    private void lockRotation() {
        setYRot(bodyYaw);
        yRotO = bodyYaw;
        setXRot(pitch);
        xRotO = pitch;
        yHeadRot = yHeadRotO = headYaw;
        yBodyRot = yBodyRotO = bodyYaw;
    }

    // O dono, em forma de coração, volta para o corpo
    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (!ClockworkBody.isHeartForm(player) || !player.getUUID().equals(getOwnerUUID())) {
            return InteractionResult.PASS;
        }
        if (player instanceof ServerPlayer serverPlayer) {
            ClockworkBody.returnToBody(serverPlayer, this);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    // Só o vazio e o /kill a destroem, e aí o dono morre de vez
    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || isRemoved() || !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return false;
        }
        ClockworkBody.onStatueLost(this);
        discard();
        return true;
    }

    // Para quem olha (e para mods que mostram o nome da criatura), ela tem o nome do dono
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

    // Parada no lugar: não é empurrada nem sofre repulsão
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

    @Override
    public boolean isAffectedByPotions() {
        return false;
    }

    // As cópias do equipamento são só de enfeite: nada cai dela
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
        tag.putString("FrozenPose", getPose().name());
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
        try {
            setPose(Pose.valueOf(tag.getString("FrozenPose")));
        } catch (IllegalArgumentException e) {
            setPose(Pose.STANDING);
        }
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
