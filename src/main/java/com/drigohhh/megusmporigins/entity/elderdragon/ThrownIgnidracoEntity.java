package com.drigohhh.megusmporigins.entity.elderdragon;

import com.drigohhh.megusmporigins.elderdragon.Ignidraco;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.util.WeaponSkills;
import com.drigohhh.megusmporigins.registry.elderdragon.ElderDragonRegistry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.UUID;

// A Ignidraco arremessada (o Q do Pantheon). Voa como um tridente e acerta uma criatura só, com o dano completo do golpe
// (o dano da lança na mão no momento do arremesso, com Força e o bônus de nível) e os encantamentos dela (WeaponSkills).
// Depois:
// - cravada (no alvo, andando junto com ele, ou num bloco) por STUCK_TICKS: nesse tempo a tecla da Ignidraco puxa o
//   dono até ela (o E+Q do Jarvan; o movimento é feito no cliente dele, ver IgnidracoClient);
// - então volta voando para o dono, como a Lealdade do tridente.
// Se não acertar nada em MAX_FLIGHT_TICKS, ou cair no vazio, ela volta também. Quando chega ao dono (voltando, no fim
// do puxão ou passando por cima dela cravada no chão), vai para a mão dele ou para o espaço exclusivo (Ignidraco.caught).
// Sem o dono por perto (saiu do jogo, morreu, mudou de mundo, deixou de ser Chooser) ela some e volta para o espaço.
// Nunca é salva com o mundo.
public class ThrownIgnidracoEntity extends AbstractArrow {
    public static final byte FLYING = 0;
    public static final byte STUCK = 1;
    public static final byte RETURNING = 2;

    public static final int STUCK_TICKS = 50;
    private static final int MAX_FLIGHT_TICKS = 40;
    private static final int MAX_RETURN_TICKS = 200;
    // Velocidade da volta: a de um tridente com Lealdade III
    private static final int LOYALTY = 3;
    private static final double CATCH_DISTANCE = 1.5;

    // O puxão: blocos por tick, distância máxima e tempo máximo
    public static final double PULL_SPEED = 1.6;
    public static final double PULL_MAX_DISTANCE = 16.0;
    private static final int PULL_MAX_TICKS = 20;

    private static final EntityDataAccessor<Byte> DATA_STATE =
            SynchedEntityData.defineId(ThrownIgnidracoEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> DATA_PULLING =
            SynchedEntityData.defineId(ThrownIgnidracoEntity.class, EntityDataSerializers.BOOLEAN);
    // Cravada num bloco: o cliente desenha a ponta no ponto do impacto (o inGround do vanilla não chega ao cliente)
    private static final EntityDataAccessor<Boolean> DATA_IN_GROUND =
            SynchedEntityData.defineId(ThrownIgnidracoEntity.class, EntityDataSerializers.BOOLEAN);
    // A lança como estava na mão (para o brilho dos encantamentos no desenho)
    private static final EntityDataAccessor<ItemStack> DATA_STACK =
            SynchedEntityData.defineId(ThrownIgnidracoEntity.class, EntityDataSerializers.ITEM_STACK);

    @Nullable
    private UUID ownerId;
    @Nullable
    private Entity stuckIn;
    private float damage;
    private boolean dealtDamage;
    private int stateTicks;
    private int pullTicks;
    private boolean caught;

    public ThrownIgnidracoEntity(EntityType<? extends ThrownIgnidracoEntity> type, Level level) {
        super(type, level);
    }

    public ThrownIgnidracoEntity(ServerLevel level, ServerPlayer owner, ItemStack weapon, float damage) {
        super(ElderDragonRegistry.THROWN_IGNIDRACO.get(), owner, level, weapon, null);
        this.ownerId = owner.getUUID();
        this.damage = damage;
        // Só o dono a pega, e ela não vai para o inventário (ver playerTouch)
        this.pickup = Pickup.DISALLOWED;
        this.entityData.set(DATA_STACK, weapon.copy());
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_STATE, FLYING);
        builder.define(DATA_PULLING, false);
        builder.define(DATA_IN_GROUND, false);
        builder.define(DATA_STACK, ItemStack.EMPTY);
    }

    public byte state() {
        return this.entityData.get(DATA_STATE);
    }

    public boolean isStuck() {
        return state() == STUCK;
    }

    public boolean isPulling() {
        return this.entityData.get(DATA_PULLING);
    }

    public boolean isStuckInBlock() {
        return this.entityData.get(DATA_IN_GROUND);
    }

    public ItemStack displayStack() {
        ItemStack stack = this.entityData.get(DATA_STACK);
        return stack.isEmpty() ? new ItemStack(ElderDragonRegistry.IGNIDRACO.get()) : stack;
    }

    @Nullable
    private ServerPlayer owner() {
        return ownerId == null || level().getServer() == null ? null : level().getServer().getPlayerList().getPlayer(ownerId);
    }

    @Override
    public void tick() {
        if (!level().isClientSide) {
            ServerPlayer owner = owner();
            if (owner == null || !owner.isAlive() || owner.level() != level() || !Ignidraco.isChooser(owner)) {
                discard();
                return;
            }
            tickServer(owner);
            if (isRemoved()) {
                return;
            }
        }
        if (state() == RETURNING) {
            loyalty();
        }
        // Cravada no alvo (sem física) ela está parada, e o vanilla tiraria o ângulo da velocidade zero: fica com o
        // ângulo do impacto
        boolean keepAngle = state() == STUCK && isNoPhysics();
        float yRot = getYRot();
        float xRot = getXRot();
        super.tick();
        if (keepAngle) {
            setYRot(yRot);
            setXRot(xRot);
            yRotO = yRot;
            xRotO = xRot;
        }
        if (!level().isClientSide && !isRemoved() && inGround != isStuckInBlock()) {
            this.entityData.set(DATA_IN_GROUND, inGround);
        }
    }

    private void tickServer(ServerPlayer owner) {
        switch (state()) {
            case FLYING -> {
                if (inGround) {
                    stick(null);
                } else if (++stateTicks > MAX_FLIGHT_TICKS || getY() < level().getMinBuildHeight()) {
                    startReturn();
                }
            }
            case STUCK -> {
                if (stuckIn != null) {
                    if (!stuckIn.isAlive() || stuckIn.level() != level()) {
                        startReturn();
                        return;
                    }
                    setPos(stuckIn.getX(), stuckIn.getY(0.6), stuckIn.getZ());
                    setDeltaMovement(Vec3.ZERO);
                }
                if (isPulling()) {
                    tickPull(owner);
                } else if (++stateTicks >= STUCK_TICKS) {
                    startReturn();
                }
            }
            case RETURNING -> {
                if (owner.getEyePosition().distanceTo(position()) < CATCH_DISTANCE) {
                    catchBy(owner);
                } else if (++stateTicks > MAX_RETURN_TICKS) {
                    discard();
                }
            }
            default -> {
            }
        }
    }

    // A volta, igual à do tridente com Lealdade (roda nos dois lados para o cliente prever o caminho)
    private void loyalty() {
        Entity owner = getOwner();
        if (owner == null) {
            return;
        }
        setNoPhysics(true);
        Vec3 toOwner = owner.getEyePosition().subtract(position());
        setPosRaw(getX(), getY() + toOwner.y * 0.015 * LOYALTY, getZ());
        if (level().isClientSide) {
            yOld = getY();
        }
        setDeltaMovement(getDeltaMovement().scale(0.95).add(toOwner.normalize().scale(0.05 * LOYALTY)));
    }

    private void stick(@Nullable Entity target) {
        this.entityData.set(DATA_STATE, STUCK);
        stateTicks = 0;
        stuckIn = target;
        if (target != null) {
            setNoPhysics(true);
            setDeltaMovement(Vec3.ZERO);
        }
    }

    private void startReturn() {
        stopPull();
        this.entityData.set(DATA_STATE, RETURNING);
        stuckIn = null;
        stateTicks = 0;
        dealtDamage = true;
        inGround = false;
        setNoPhysics(true);
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 1.0f, 0.8f);
    }

    // ===== O puxão =====

    // A tecla da Ignidraco com a lança cravada. Devolve o motivo de não puxar, ou null se puxou.
    @Nullable
    public String startPull(ServerPlayer owner) {
        if (!isStuck() || isPulling()) {
            return isPulling() ? null : "A Ignidraco precisa estar cravada para te puxar";
        }
        if (owner.position().distanceTo(position()) > PULL_MAX_DISTANCE) {
            return "A Ignidraco está longe demais para te puxar";
        }
        this.entityData.set(DATA_PULLING, true);
        pullTicks = 0;
        owner.resetFallDistance();
        level().playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 1.0f, 1.3f);
        level().playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.7f, 0.8f);
        return null;
    }

    private void stopPull() {
        if (isPulling()) {
            this.entityData.set(DATA_PULLING, false);
        }
    }

    private void tickPull(ServerPlayer owner) {
        owner.resetFallDistance();
        ((ServerLevel) level()).sendParticles(ParticleTypes.FLAME, owner.getX(), owner.getY(0.5), owner.getZ(),
                4, 0.25, 0.4, 0.25, 0.01);
        boolean arrived = owner.getBoundingBox().inflate(1.0)
                .intersects(stuckIn != null ? stuckIn.getBoundingBox() : getBoundingBox());
        if (arrived) {
            catchBy(owner);
        } else if (++pullTicks > PULL_MAX_TICKS) {
            startReturn();
        }
    }

    // ===== Acertos =====

    // O dono e os aliados dele (time do FTB Teams) são atravessados, e só uma criatura é acertada por arremesso. Só o
    // servidor sabe quem é do time, então só ele decide os acertos
    @Override
    protected boolean canHitEntity(Entity target) {
        return !level().isClientSide && !dealtDamage && target != getOwner() && super.canHitEntity(target)
                && !(owner() instanceof ServerPlayer owner && MediadorAllies.isAlly(owner, target));
    }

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
        boolean hurt;
        if (owner instanceof ServerPlayer player) {
            float amount = WeaponSkills.damage(player, getWeaponItem(), target, damage);
            hurt = WeaponSkills.hurtWithThrown(player, getWeaponItem(), target, source, amount);
        } else {
            hurt = target.hurt(source, damage);
        }
        if (hurt) {
            if (owner instanceof ServerPlayer player) {
                // Os encantamentos da armadura do alvo (Espinhos); os da arma vêm no afterHit
                EnchantmentHelper.doPostAttackEffectsWithItemSource(player.serverLevel(), target, source, null);
                WeaponSkills.afterHit(player, getWeaponItem(), target, getDeltaMovement());
            }
            if (target instanceof LivingEntity living) {
                doPostHurtEffects(living);
            }
            playSound(SoundEvents.TRIDENT_HIT, 1.0f, 1.0f);
            if (target.isAlive()) {
                stick(target);
            } else {
                startReturn();
            }
        } else {
            // Bloqueado (escudo) ou sem efeito (enderman): volta na hora
            playSound(SoundEvents.TRIDENT_HIT, 1.0f, 1.0f);
            startReturn();
        }
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        super.onHitBlock(result);
        if (!level().isClientSide && state() == FLYING) {
            stick(null);
        }
    }

    // ===== Voltar para o dono =====

    private void catchBy(ServerPlayer owner) {
        if (caught) {
            return;
        }
        caught = true;
        owner.resetFallDistance();
        Ignidraco.caught(owner, this);
        discard();
    }

    // Cravada no chão (ou voltando), o dono a pega passando por cima
    @Override
    public void playerTouch(Player player) {
        if (level().isClientSide || ownerId == null || !ownerId.equals(player.getUUID()) || !(player instanceof ServerPlayer owner)) {
            return;
        }
        if (state() == RETURNING || (state() == STUCK && stuckIn == null && inGround)) {
            catchBy(owner);
        }
    }

    @Override
    protected boolean tryPickup(Player player) {
        return false;
    }

    // Qualquer saída do mundo devolve a lança ao espaço exclusivo (inclusive o chunk descarregar)
    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (!level().isClientSide && ownerId != null) {
            Ignidraco.thrownGone(level().getServer(), ownerId, this);
        }
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public ItemStack getWeaponItem() {
        return getPickupItemStackOrigin();
    }

    @Override
    protected ItemStack getDefaultPickupItem() {
        return new ItemStack(ElderDragonRegistry.IGNIDRACO.get());
    }

    @Override
    protected SoundEvent getDefaultHitGroundSoundEvent() {
        return SoundEvents.TRIDENT_HIT_GROUND;
    }

    @Override
    protected float getWaterInertia() {
        return 0.99f;
    }

    // Some antes por conta própria (STUCK_TICKS e a volta)
    @Override
    protected void tickDespawn() {
    }
}
