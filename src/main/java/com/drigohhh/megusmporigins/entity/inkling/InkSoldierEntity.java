package com.drigohhh.megusmporigins.entity.inkling;

import com.drigohhh.megusmporigins.entity.PlayerLookalike;
import com.drigohhh.megusmporigins.inkling.InkCreature;
import com.drigohhh.megusmporigins.inkling.InkSoldiers;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.inkling.InklingRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// O clone de tinta dos Soldados de Tinta (InkSoldiers): o Inkling, todo preto, com uma ferramenta sorteada na mão e um
// tamanho sorteado, que decide a velocidade: os anões correm muito, os gigantes mal andam.
// - Tem 1 de vida: qualquer golpe de quem não é aliado (ou o fogo) o desfaz. Queda, afogamento e afins não fazem nada.
// - Não causa dano: cada golpe dele dá um efeito ruim sorteado (InkCreature.curse).
// - Some quando a área de onde saiu para de fazer soldados. Não fica salvo no mundo.
// No cliente, o IllusionCloneRenderer o desenha como o próprio dono, em preto (PlayerLookalike.isInk).
public class InkSoldierEntity extends PathfinderMob implements InkCreature, PlayerLookalike {
    private static final List<List<Item>> TOOLS = List.of(
            List.of(Items.WOODEN_SWORD, Items.STONE_SWORD, Items.IRON_SWORD, Items.GOLDEN_SWORD, Items.DIAMOND_SWORD),
            List.of(Items.WOODEN_PICKAXE, Items.STONE_PICKAXE, Items.IRON_PICKAXE, Items.GOLDEN_PICKAXE, Items.DIAMOND_PICKAXE),
            List.of(Items.WOODEN_AXE, Items.STONE_AXE, Items.IRON_AXE, Items.GOLDEN_AXE, Items.DIAMOND_AXE),
            List.of(Items.WOODEN_SHOVEL, Items.STONE_SHOVEL, Items.IRON_SHOVEL, Items.GOLDEN_SHOVEL, Items.DIAMOND_SHOVEL),
            List.of(Items.WOODEN_HOE, Items.STONE_HOE, Items.IRON_HOE, Items.GOLDEN_HOE, Items.DIAMOND_HOE),
            List.of(Items.TRIDENT, Items.MACE, Items.FISHING_ROD, Items.SHEARS, Items.BRUSH));
    private static final int THINK_TICKS = 10;
    private static final double STRAY = 30.0;

    private static final EntityDataAccessor<Optional<UUID>> DATA_OWNER =
            SynchedEntityData.defineId(InkSoldierEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Byte> DATA_MODEL_PARTS =
            SynchedEntityData.defineId(InkSoldierEntity.class, EntityDataSerializers.BYTE);

    private int zoneId;

    public InkSoldierEntity(EntityType<? extends InkSoldierEntity> type, Level level) {
        super(type, level);
        this.xpReward = 0;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 1.0).add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.ATTACK_DAMAGE, 0.0).add(Attributes.FOLLOW_RANGE, 64.0).add(Attributes.STEP_HEIGHT, 1.1);
    }

    public static InkSoldierEntity create(ServerLevel level, ServerPlayer owner, int zoneId, RandomSource random) {
        InkSoldierEntity soldier = new InkSoldierEntity(InklingRegistry.INK_SOLDIER.get(), level);
        soldier.zoneId = zoneId;
        soldier.entityData.set(DATA_OWNER, Optional.of(owner.getUUID()));
        byte parts = 0;
        for (PlayerModelPart part : PlayerModelPart.values()) {
            if (owner.isModelPartShown(part)) {
                parts |= (byte) part.getMask();
            }
        }
        soldier.entityData.set(DATA_MODEL_PARTS, parts);
        soldier.setLeftHanded(owner.getMainArm() == HumanoidArm.LEFT);
        List<Item> tools = TOOLS.get(random.nextInt(TOOLS.size()));
        soldier.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(tools.get(random.nextInt(tools.size()))));
        float kind = random.nextFloat();
        if (kind < 0.35f) {
            soldier.resize(random, 0.35, 0.6, 0.48);
        } else if (kind < 0.7f) {
            soldier.resize(random, 0.85, 1.15, 0.3);
        } else {
            soldier.resize(random, 1.8, 3.2, 0.14);
        }
        soldier.setHealth(soldier.getMaxHealth());
        return soldier;
    }

    private void resize(RandomSource random, double least, double most, double speed) {
        getAttribute(Attributes.SCALE).setBaseValue(Mth.lerp(random.nextDouble(), least, most));
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(speed);
        refreshDimensions();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_OWNER, Optional.empty());
        builder.define(DATA_MODEL_PARTS, (byte) 0);
    }

    // ===== De quem é =====

    @Nullable
    @Override
    public UUID getOwnerUUID() {
        return this.entityData.get(DATA_OWNER).orElse(null);
    }

    @Override
    public int zoneId() {
        return this.zoneId;
    }

    @Override
    public boolean isModelPartShown(PlayerModelPart part) {
        return part != PlayerModelPart.CAPE && (this.entityData.get(DATA_MODEL_PARTS) & part.getMask()) == part.getMask();
    }

    @Override
    public boolean isInk() {
        return true;
    }

    // ===== Lutar =====

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.0, true));
        this.goalSelector.addGoal(3, new WaterAvoidingRandomStrollGoal(this, 0.7));
        this.goalSelector.addGoal(4, new RandomLookAroundGoal(this));
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (!(level() instanceof ServerLevel level) || this.tickCount % THINK_TICKS != 0) {
            return;
        }
        if (!InkSoldiers.isActive(this, level)) {
            InkCreature.splash(this);
            return;
        }
        LivingEntity target = InkSoldiers.target(this, level, position());
        if (target != getTarget()) {
            setTarget(target);
        }
        if (target == null) {
            Vec3 home = InkSoldiers.home(this, level);
            if (home != null && distanceToSqr(home) > STRAY * STRAY) {
                getNavigation().moveTo(home.x, home.y, home.z, 1.0);
            }
        }
    }

    @Override
    public void aiStep() {
        updateSwingTime();
        super.aiStep();
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        if (!(target instanceof LivingEntity living) || !living.isAlive()) {
            return false;
        }
        InkCreature.curse(living, getOwnerUUID(), this);
        return true;
    }

    // ===== Apanhar =====

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return hurtInk(this, source);
    }

    // 1 de vida: o golpe de quem não é aliado, o fogo, o /kill e o vazio desfazem; o resto não faz nada
    static boolean hurtInk(Mob ink, DamageSource source) {
        if (ink.level().isClientSide || ink.isRemoved()) {
            return false;
        }
        boolean dissolves = source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || source.is(DamageTypeTags.IS_FIRE);
        if (!dissolves && InkCreature.attacker(source.getEntity()) instanceof LivingEntity attacker) {
            UUID owner = ((InkCreature) ink).getOwnerUUID();
            dissolves = attacker != ink && (owner == null || !attacker.getUUID().equals(owner) && !MediadorAllies.isAlly(owner, attacker));
        }
        if (dissolves) {
            InkCreature.splash(ink);
        }
        return dissolves;
    }

    @Override
    public boolean isAffectedByPotions() {
        return false;
    }

    @Override
    public boolean canBeLeashed() {
        return false;
    }

    @Override
    public boolean canPickUpLoot() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        playSound(SoundEvents.SLIME_SQUISH_SMALL, 0.15f, 0.8f);
    }

    // Empurra os inimigos, mas não atrapalha o dono nem os aliados dele
    @Override
    protected void doPush(Entity entity) {
        UUID owner = getOwnerUUID();
        if (owner == null || !(entity instanceof Player player) || !player.getUUID().equals(owner) && !MediadorAllies.isAlly(owner, player)) {
            super.doPush(entity);
        }
    }
}
