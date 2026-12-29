package com.drigohhh.megusmporigins.entity.megalodon;

import com.drigohhh.megusmporigins.megalodon.Megalodon;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// Um lugar no Megalodon (megalodon/SeaPassengers): o ombro esquerdo, o direito ou o topo da cabeça. Quem senta vai
// nesta entidade invisível como passageiro (como nas garras do Fragmento de Dragão, ClawGripEntity), porque a montaria
// do vanilla põe todos os passageiros de um jogador no mesmo ponto.
// A cada tick ela fica no lugar dela no corpo do Megalodon, virando com ele (o giro do corpo). Calculado nos dois lados:
// todo cliente conhece o Megalodon, então cada um a põe ali sozinho, sem esperar o servidor (as posições dele são
// ignoradas no cliente enquanto o Megalodon é achado) e sem atraso.
// O lugar monta no próprio Megalodon (com força: o vanilla só aceita um passageiro). Assim quem senta fica na mesma
// pilha de montaria dele, e o vanilla não empurra um contra o outro (Entity.push ignora quem tem o mesmo veículo-raiz):
// sem isso o corpo de quem senta nos ombros empurrava o Megalodon para os lados. Como o vanilla põe o passageiro de um
// jogador num ponto só, depois que o Megalodon o posiciona (rideTick) o lugar volta para o ponto dele no corpo.
// Efeito colateral: carregando alguém, o Megalodon não é empurrado por ninguém (o vanilla não empurra quem tem
// passageiros). O cliente do Megalodon fica sabendo dos próprios passageiros pelo HeadPerch.syncCarrier.
// Some quando fica vazia ou o Megalodon some, morre, deixa de ser Megalodon ou muda de mundo (o vanilla tira os
// passageiros de quem muda de mundo). Quem desce cai ao lado dele, no chão (o mesmo lugar livre que o vanilla escolhe
// para quem desce de uma montaria).
public class SeaSeatEntity extends Entity {
    public static final int LEFT_SHOULDER = 0;
    public static final int RIGHT_SHOULDER = 1;
    public static final int HEAD = 2;
    public static final int SEATS = 3;

    // Medidas do modelo do jogador, em frações da altura dele em pé (1,8 bloco = 1): o alto dos ombros e o da cabeça
    // (o modelo tem 1,875 bloco) e a distância do centro do corpo até o meio do ombro, em blocos por escala
    private static final double SHOULDER_HEIGHT = 1.406 / 1.8;
    private static final double HEAD_HEIGHT = 1.875 / 1.8;
    private static final double SHOULDER_SIDE = 0.352;

    private static final EntityDataAccessor<Integer> DATA_OWNER = SynchedEntityData.defineId(SeaSeatEntity.class,
            EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_SLOT = SynchedEntityData.defineId(SeaSeatEntity.class,
            EntityDataSerializers.INT);

    // Nos clientes que ainda não acharam o Megalodon: a última posição mandada pelo servidor
    private int lerpSteps;
    private double lerpX;
    private double lerpY;
    private double lerpZ;

    public SeaSeatEntity(EntityType<? extends SeaSeatEntity> type, Level level) {
        super(type, level);
        this.setNoGravity(true);
        this.noPhysics = true;
    }

    // Só no servidor: cria o lugar e já o põe no corpo do Megalodon
    public static SeaSeatEntity create(EntityType<SeaSeatEntity> type, ServerPlayer owner, int slot) {
        SeaSeatEntity seat = new SeaSeatEntity(type, owner.serverLevel());
        seat.entityData.set(DATA_OWNER, owner.getId());
        seat.entityData.set(DATA_SLOT, slot);
        seat.setPos(point(owner, slot));
        owner.serverLevel().addFreshEntity(seat);
        seat.startRiding(owner, true);
        return seat;
    }

    // Onde fica cada lugar no corpo de "owner" agora
    public static Vec3 point(Player owner, int slot) {
        double height = owner.getBbHeight();
        if (slot == HEAD) {
            return owner.position().add(0.0, height * HEAD_HEIGHT, 0.0);
        }
        float yaw = owner.yBodyRot * Mth.DEG_TO_RAD;
        // A direita de quem olha para "yaw" (olhando para o sul, +Z, a direita é o oeste, -X)
        double side = SHOULDER_SIDE * owner.getScale() * (slot == RIGHT_SHOULDER ? 1.0 : -1.0);
        return owner.position().add(-Mth.cos(yaw) * side, height * SHOULDER_HEIGHT, -Mth.sin(yaw) * side);
    }

    public int slot() {
        return this.entityData.get(DATA_SLOT);
    }

    @Nullable
    public Player owner() {
        return this.level().getEntity(this.entityData.get(DATA_OWNER)) instanceof Player player ? player : null;
    }

    public boolean belongsTo(Player player) {
        return this.entityData.get(DATA_OWNER) == player.getId();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_OWNER, -1);
        builder.define(DATA_SLOT, HEAD);
    }

    @Override
    public void tick() {
        super.tick();
        Player owner = owner();
        if (this.level().isClientSide) {
            if (owner != null) {
                this.lerpSteps = 0;
                this.setPos(point(owner, slot()));
            } else if (this.lerpSteps > 0) {
                this.lerpPositionAndRotationStep(this.lerpSteps, this.lerpX, this.lerpY, this.lerpZ, this.getYRot(),
                        this.getXRot());
                this.lerpSteps--;
            }
            return;
        }
        if (this.getPassengers().isEmpty() || owner == null || !owner.isAlive() || owner.isRemoved()
                || owner.isSpectator() || !Megalodon.isMegalodon(owner)) {
            this.ejectPassengers();
            this.discard();
            return;
        }
        // Caiu do Megalodon (ele dormiu, por exemplo): monta de novo
        if (this.getVehicle() != owner) {
            this.startRiding(owner, true);
        }
        this.setPos(point(owner, slot()));
        this.setYRot(owner.yBodyRot);
    }

    // Montado no Megalodon, o vanilla o põe no ponto único de passageiro dele: volta para o lugar no corpo (nos dois lados)
    @Override
    public void rideTick() {
        super.rideTick();
        Player owner = owner();
        if (owner != null && !this.isRemoved()) {
            this.setPos(point(owner, slot()));
        }
    }

    // ===== As posições do servidor, no cliente =====

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        if (owner() != null) {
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

    // ===== O passageiro =====

    // Sentado, com o assento (o quadril) no ponto do lugar
    @Override
    protected void positionRider(Entity passenger, MoveFunction callback) {
        Vec3 attach = passenger.getVehicleAttachmentPoint(this);
        callback.accept(passenger, this.getX() - attach.x, this.getY() - attach.y, this.getZ() - attach.z);
    }

    // Desce ao lado do Megalodon, no chão
    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        Player owner = owner();
        return owner != null ? owner.getDismountLocationForPassenger(passenger) : super.getDismountLocationForPassenger(passenger);
    }

    // Com os olhos debaixo d'água, quem está sentado desce (não se afoga preso no Megalodon que mergulhou)
    @Override
    public boolean dismountsUnderwater() {
        return true;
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
