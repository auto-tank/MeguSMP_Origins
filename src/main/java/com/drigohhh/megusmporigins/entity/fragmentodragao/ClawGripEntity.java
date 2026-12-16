package com.drigohhh.megusmporigins.entity.fragmentodragao;

import com.drigohhh.megusmporigins.fragmentodragao.DragonClaws;
import com.drigohhh.megusmporigins.registry.fragmentodragao.FragmentoDragaoRegistry;
import com.drigohhh.megusmporigins.util.Fling;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;

// O agarrão do Me Dá a Mão? (as garras do Fragmento de Dragão). Quem foi agarrado vai nesta entidade invisível como
// passageiro (como na bolha de sabão da Clown Town): não anda nem sai agachando (ver DragonClaws.onDismount) e não fere
// ninguém (DragonClaws.onIncomingDamage); as criaturas presas também perdem o alvo. A cada tick ela fica na frente do
// Fragmento, para onde ele olha, sem entrar em blocos: olhando para baixo, quem está preso desliza pelo chão (sobe até
// MAX_LIFT, como num degrau) em vez de travar.
// Fluidez: no cliente do próprio Fragmento o agarrão se posiciona sozinho, com a mira dele, sem esperar o servidor (as
// posições do servidor são ignoradas ali); nos outros clientes (inclusive o de quem está preso) ele desliza até a posição
// que o servidor manda, em vez de pular de uma para outra.
// Solta quem estava preso quando o Fragmento larga (a tecla de usar), arremessa (o clique de ataque, até
// DragonClaws.THROW_DISTANCE blocos), o tempo acaba (GRIP_TICKS), as garras se retraem ou o Fragmento some, morre ou
// muda de mundo. Nunca é salva com o mundo.
public class ClawGripEntity extends Entity {
    // Segura por até 3s
    public static final int GRIP_TICKS = 3 * 20;
    // O centro de quem está preso fica a essa distância dos olhos do Fragmento, mais metade da largura dele
    private static final double HOLD_DISTANCE = 1.1;
    private static final double WALL_MARGIN = 0.1;
    // Olhando mais para baixo que isso, quem está preso não desce mais (entraria no próprio Fragmento)
    private static final float MAX_PITCH_DOWN = 50.0f;
    // Quanto quem está preso pode subir para não entrar no chão
    private static final double MAX_LIFT = 1.5;

    // O id de rede do Fragmento (o cliente dele precisa saber que o agarrão é dele)
    private static final EntityDataAccessor<Integer> DATA_OWNER = SynchedEntityData.defineId(ClawGripEntity.class,
            EntityDataSerializers.INT);

    // Só no servidor
    private int age;
    private boolean releasing;
    // Nos clientes que não são o do Fragmento: a última posição mandada pelo servidor e em quantos ticks chegar nela
    private int lerpSteps;
    private double lerpX;
    private double lerpY;
    private double lerpZ;

    public ClawGripEntity(EntityType<? extends ClawGripEntity> type, Level level) {
        super(type, level);
        this.setNoGravity(true);
        this.noPhysics = true;
    }

    // Só no servidor: agarra o alvo e já o põe na frente do Fragmento. Devolve null se ele não pode ser agarrado.
    @Nullable
    public static ClawGripEntity grab(ServerPlayer owner, LivingEntity target) {
        if (target.getVehicle() instanceof ClawGripEntity || target.isSleeping() || target.isVehicle()) {
            return null;
        }
        ServerLevel level = owner.serverLevel();
        ClawGripEntity grip = new ClawGripEntity(FragmentoDragaoRegistry.CLAW_GRIP.get(), level);
        grip.entityData.set(DATA_OWNER, owner.getId());
        grip.setPos(target.getX(), target.getY(), target.getZ());
        level.addFreshEntity(grip);
        if (!target.startRiding(grip, true)) {
            grip.discard();
            return null;
        }
        target.fallDistance = 0.0f;
        grip.follow(owner, target);
        return grip;
    }

    @Nullable
    public LivingEntity held() {
        return this.getFirstPassenger() instanceof LivingEntity living ? living : null;
    }

    // Segura o passageiro: agachar não o tira enquanto ela não soltou
    public boolean holds(Entity passenger) {
        return !this.releasing && !this.isRemoved() && passenger.isAlive() && !passenger.isRemoved();
    }

    @Nullable
    private Player owner() {
        return this.level().getEntity(this.entityData.get(DATA_OWNER)) instanceof Player player ? player : null;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_OWNER, -1);
    }

    @Override
    public void tick() {
        super.tick();
        LivingEntity held = held();
        Player owner = owner();
        if (this.level().isClientSide) {
            clientTick(owner, held);
            return;
        }
        if (held == null || !held.isAlive()) {
            release();
            return;
        }
        // (num outro mundo o Fragmento nem é achado)
        if (!(owner instanceof ServerPlayer player) || !player.isAlive() || !DragonClaws.isOut(player)
                || ++this.age >= GRIP_TICKS) {
            if (owner instanceof ServerPlayer player && this.age >= GRIP_TICKS) {
                player.displayClientMessage(Component.literal("As garras não aguentaram mais segurar")
                        .withStyle(ChatFormatting.GRAY), true);
            }
            release();
            return;
        }
        // Um tick depois de agarrar, para não ser coberto pelo "aperte Shift para descer" do vanilla
        if (this.age == 1 && held instanceof ServerPlayer grabbed) {
            grabbed.displayClientMessage(Component.literal("Agarrado pelas garras de um dragão!")
                    .withStyle(ChatFormatting.DARK_PURPLE), true);
        }
        held.fallDistance = 0.0f;
        if (held instanceof Mob mob && mob.getTarget() != null) {
            mob.setTarget(null);
        }
        follow(player, held);
    }

    private void clientTick(@Nullable Player owner, @Nullable LivingEntity held) {
        if (predictedHere(owner, held)) {
            this.lerpSteps = 0;
            follow(owner, held);
        } else if (this.lerpSteps > 0) {
            this.lerpPositionAndRotationStep(this.lerpSteps, this.lerpX, this.lerpY, this.lerpZ, this.getYRot(),
                    this.getXRot());
            this.lerpSteps--;
        }
    }

    // No cliente do próprio Fragmento, segurando alguém: o agarrão se posiciona ali mesmo
    private boolean predictedHere(@Nullable Player owner, @Nullable LivingEntity held) {
        return this.level().isClientSide && owner != null && owner.isLocalPlayer() && held != null;
    }

    // Na frente dos olhos do Fragmento, para onde ele olha; com uma parede no caminho, logo antes dela
    private void follow(Player owner, LivingEntity held) {
        Vec3 eye = owner.getEyePosition();
        Vec3 look = Vec3.directionFromRotation(Math.min(owner.getXRot(), MAX_PITCH_DOWN), owner.getYRot());
        double halfWidth = held.getBbWidth() / 2.0;
        Vec3 center = eye.add(look.scale(HOLD_DISTANCE + halfWidth));
        BlockHitResult wall = this.level().clip(new ClipContext(eye, center, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, owner));
        if (wall.getType() != HitResult.Type.MISS) {
            center = wall.getLocation().subtract(look.scale(halfWidth + WALL_MARGIN));
        }
        this.setPos(fit(held, center.subtract(0.0, held.getBbHeight() / 2.0, 0.0)));
    }

    // Onde quem está preso cabe, o mais perto possível de "feet": ali mesmo; se entrar no chão, logo acima dele (até
    // MAX_LIFT); se nem assim, o quanto der para ir de onde ele está até lá, deslizando pelos blocos
    private Vec3 fit(LivingEntity held, Vec3 feet) {
        Level level = this.level();
        AABB box = held.getBoundingBox().move(feet.subtract(held.position()));
        if (level.noCollision(held, box)) {
            return feet;
        }
        AABB lifted = box.move(0.0, MAX_LIFT, 0.0);
        if (level.noCollision(held, lifted)) {
            double drop = Entity.collideBoundingBox(held, new Vec3(0.0, -MAX_LIFT, 0.0), lifted, level, List.of()).y;
            return feet.add(0.0, MAX_LIFT + drop, 0.0);
        }
        return held.position().add(Entity.collideBoundingBox(held, feet.subtract(held.position()),
                held.getBoundingBox(), level, List.of()));
    }

    // ===== As posições do servidor, no cliente =====

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        if (predictedHere(owner(), held())) {
            return;
        }
        this.lerpX = x;
        this.lerpY = y;
        this.lerpZ = z;
        this.lerpSteps = Math.max(1, steps);
    }

    @Override
    public double lerpTargetX() {
        return this.lerpSteps > 0 ? this.lerpX : this.getX();
    }

    @Override
    public double lerpTargetY() {
        return this.lerpSteps > 0 ? this.lerpY : this.getY();
    }

    @Override
    public double lerpTargetZ() {
        return this.lerpSteps > 0 ? this.lerpZ : this.getZ();
    }

    // ===== Soltar =====

    // Larga quem estava preso onde ele está, parado (ele só cai dali)
    public void release() {
        LivingEntity held = held();
        this.releasing = true;
        this.ejectPassengers();
        if (held != null) {
            held.fallDistance = 0.0f;
            held.setDeltaMovement(Vec3.ZERO);
            held.hurtMarked = true;
        }
        this.discard();
    }

    // Arremessa quem estava preso para onde o Fragmento olha, até "distance" blocos (como se saísse do chão: ele está
    // no ar, mas logo acima dele)
    public void throwHeld(Vec3 look, double distance) {
        LivingEntity held = held();
        this.releasing = true;
        this.ejectPassengers();
        if (held != null) {
            held.fallDistance = 0.0f;
            Fling.launch(held, Fling.velocity(held, look, distance, true));
        }
        this.discard();
    }

    // O passageiro fica com os pés no ponto do agarrão (sem o deslocamento de assento do vanilla)
    @Override
    protected void positionRider(Entity passenger, MoveFunction callback) {
        callback.accept(passenger, this.getX(), this.getY(), this.getZ());
    }

    @Override
    public boolean shouldRiderSit() {
        return false;
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        return passenger.position();
    }

    @Override
    public boolean dismountsUnderwater() {
        return false;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return this.getPassengers().isEmpty();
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

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
