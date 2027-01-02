package com.drigohhh.megusmporigins.entity.weaponmaster;

import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.util.WeaponSkills;
import com.drigohhh.megusmporigins.registry.weaponmaster.WeaponMasterRegistry;
import com.drigohhh.megusmporigins.weaponmaster.Arsenal;
import com.drigohhh.megusmporigins.weaponmaster.BladeDomain;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.UUID;

// Uma arma do Non-ending Arsenal arremessada (BladeDomain). Voa como um tridente; acertando uma criatura, dá o dano do
// golpe da arma com os encantamentos dela (WeaponSkills) e o efeito dela (Viperidae, Igna, Obscura), fica presa no alvo por 2s e cai. No chão (ou cravada num
// bloco, pela ponta), só o dono a pega, passando por cima, e ela volta para o Blade Domain. Volta sozinha depois de 20s,
// se o dono sair do jogo ou se ela sumir do mundo por qualquer motivo. Nunca é salva com o mundo.
// Se o arremesso não acertou ninguém (errou, ou o golpe foi bloqueado), ela volta disponível no rodízio; acertando, ela
// continua contando como usada.
public class ThrownWeaponEntity extends AbstractArrow {
    private static final EntityDataAccessor<Integer> DATA_WEAPON =
            SynchedEntityData.defineId(ThrownWeaponEntity.class, EntityDataSerializers.INT);
    // Cravada num bloco: o cliente desenha a ponta no ponto do impacto (o inGround do vanilla não chega ao cliente)
    private static final EntityDataAccessor<Boolean> DATA_IN_GROUND =
            SynchedEntityData.defineId(ThrownWeaponEntity.class, EntityDataSerializers.BOOLEAN);
    // A arma como estava na mão (para o brilho dos encantamentos no desenho)
    private static final EntityDataAccessor<ItemStack> DATA_STACK =
            SynchedEntityData.defineId(ThrownWeaponEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final int STUCK_TICKS = 2 * 20;
    private static final int RETURN_TICKS = 20 * 20;

    @Nullable
    private UUID ownerId;
    @Nullable
    private Entity stuckIn;
    private int stuckTicks;
    private boolean dealtDamage;
    // O dano entrou em alguém: a arma conta como usada no rodízio
    private boolean landed;
    private boolean returned;

    public ThrownWeaponEntity(EntityType<? extends ThrownWeaponEntity> type, Level level) {
        super(type, level);
    }

    public ThrownWeaponEntity(ServerLevel level, ServerPlayer owner, Arsenal weapon, ItemStack stack) {
        super(WeaponMasterRegistry.THROWN_WEAPON.get(), owner, level, stack, null);
        this.ownerId = owner.getUUID();
        this.entityData.set(DATA_WEAPON, weapon.ordinal());
        this.entityData.set(DATA_STACK, stack.copy());
        // Só o dono a pega (tryPickup); o vanilla não deixa ninguém mais
        this.pickup = Pickup.DISALLOWED;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_WEAPON, 0);
        builder.define(DATA_IN_GROUND, false);
        builder.define(DATA_STACK, ItemStack.EMPTY);
    }

    public Arsenal weapon() {
        return Arsenal.byIndex(this.entityData.get(DATA_WEAPON));
    }

    // Para o desenho: a arma de verdade
    public ItemStack displayStack() {
        ItemStack stack = this.entityData.get(DATA_STACK);
        return stack.isEmpty() ? new ItemStack(weapon().item()) : stack;
    }

    @Override
    public ItemStack getWeaponItem() {
        return getPickupItemStackOrigin();
    }

    public boolean isStuckInTarget() {
        return isNoPhysics();
    }

    public boolean isStuckInBlock() {
        return this.entityData.get(DATA_IN_GROUND);
    }

    @Override
    public void tick() {
        if (!level().isClientSide) {
            ServerPlayer owner = ownerId == null ? null : level().getServer().getPlayerList().getPlayer(ownerId);
            if (owner == null || !BladeDomain.isThrown(ownerId, weapon()) || tickCount >= RETURN_TICKS) {
                discard();
                return;
            }
            if (stuckIn != null) {
                followTarget();
            }
        }
        // Presa no alvo (sem física, nos dois lados) ela está parada, e o vanilla tiraria o ângulo da velocidade zero:
        // fica com o ângulo do impacto
        boolean stuck = isNoPhysics();
        float yRot = getYRot();
        float xRot = getXRot();
        super.tick();
        if (stuck) {
            setYRot(yRot);
            setXRot(xRot);
            yRotO = yRot;
            xRotO = xRot;
        }
        if (!level().isClientSide && !isRemoved() && inGround != isStuckInBlock()) {
            this.entityData.set(DATA_IN_GROUND, inGround);
        }
    }

    // Presa no alvo: vai junto com ele, sem física, até soltar e cair
    private void followTarget() {
        Entity target = stuckIn;
        if (target == null || !target.isAlive() || target.level() != level() || ++stuckTicks >= STUCK_TICKS) {
            stuckIn = null;
            setNoPhysics(false);
            setDeltaMovement(0.0, -0.1, 0.0);
            return;
        }
        setPos(target.getX(), target.getY(0.6), target.getZ());
        setDeltaMovement(Vec3.ZERO);
    }

    // Atravessa os aliados do dono (time do FTB Teams). Só o servidor sabe quem é do time, então só ele decide os acertos
    @Override
    protected boolean canHitEntity(Entity target) {
        return !level().isClientSide && super.canHitEntity(target)
                && (ownerId == null || !MediadorAllies.isAlly(ownerId, target));
    }

    // Acerta uma criatura só uma vez
    @Nullable
    @Override
    protected EntityHitResult findHitEntity(Vec3 startVec, Vec3 endVec) {
        return dealtDamage ? null : super.findHitEntity(startVec, endVec);
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        Entity target = result.getEntity();
        Entity owner = getOwner();
        DamageSource source = damageSources().trident(this, owner == null ? this : owner);
        dealtDamage = true;
        // O cliente não prevê os acertos (canHitEntity): recebe a posição e a velocidade já neste tick
        hasImpulse = true;
        float amount = (float) weapon().damage;
        boolean hurt;
        if (owner instanceof ServerPlayer player) {
            amount = WeaponSkills.damage(player, getWeaponItem(), target, amount);
            hurt = WeaponSkills.hurtWithThrown(player, getWeaponItem(), target, source, amount);
        } else {
            hurt = target.hurt(source, amount);
        }
        if (hurt && target instanceof LivingEntity living) {
            landed = true;
            if (owner instanceof ServerPlayer player) {
                // Os encantamentos da armadura do alvo (Espinhos); os da arma vêm no afterHit
                EnchantmentHelper.doPostAttackEffectsWithItemSource(player.serverLevel(), target, source, null);
                WeaponSkills.afterHit(player, getWeaponItem(), target, getDeltaMovement());
            }
            BladeDomain.applyHitEffect(weapon(), living);
            stuckIn = target;
            stuckTicks = 0;
            setNoPhysics(true);
            setDeltaMovement(Vec3.ZERO);
        } else {
            // Bloqueado ou sem efeito: quica e cai, como o tridente
            setDeltaMovement(getDeltaMovement().multiply(-0.01, -0.1, -0.01));
        }
        playSound(SoundEvents.TRIDENT_HIT, 1.0f, 1.0f);
    }

    // Só o dono a pega de volta, e ela vai para o Blade Domain (não para o inventário)
    @Override
    protected boolean tryPickup(Player player) {
        if (ownerId == null || !ownerId.equals(player.getUUID()) || stuckIn != null) {
            return false;
        }
        returnHome();
        return true;
    }

    @Override
    public void playerTouch(Player player) {
        // Também caída de cima de um alvo, antes de cravar no chão
        if (!level().isClientSide && dealtDamage && stuckIn == null && onGround() && tryPickup(player)) {
            player.take(this, 1);
            discard();
            return;
        }
        super.playerTouch(player);
    }

    private void returnHome() {
        if (!returned && ownerId != null) {
            returned = true;
            BladeDomain.returnThrown(ownerId, weapon());
            // Errou: volta disponível no rodízio (precisa do dono no jogo, para mexer no rodízio dele)
            ServerPlayer owner = level().getServer() == null ? null : level().getServer().getPlayerList().getPlayer(ownerId);
            if (!landed && owner != null) {
                BladeDomain.refund(owner, weapon());
            }
        }
    }

    // Qualquer saída do mundo devolve a arma ao Domain (inclusive o chunk descarregar, que não passa por remove)
    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (!level().isClientSide) {
            returnHome();
        }
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected ItemStack getDefaultPickupItem() {
        return new ItemStack(Items.NETHERITE_SWORD);
    }

    @Override
    protected SoundEvent getDefaultHitGroundSoundEvent() {
        return SoundEvents.TRIDENT_HIT_GROUND;
    }

    @Override
    protected float getWaterInertia() {
        return 0.99f;
    }
}
