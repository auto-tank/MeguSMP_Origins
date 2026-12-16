package com.drigohhh.megusmporigins.entity.bruxa;

import com.drigohhh.megusmporigins.bruxa.BruxaCoracao;
import com.drigohhh.megusmporigins.bruxa.client.BroomInput;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;

// A vassoura da Locomotiva Espectral (skill 1 da Bruxa Coração). Funciona como um barco: o voo é calculado no cliente de
// quem pilota (que manda a posição ao servidor pelo pacote normal de veículo) e os outros clientes só interpolam.
// - Voa para onde a bruxa olha: W acelera (olhando para cima ela sobe, para baixo ela mergulha), S freia e dá ré
//   devagar, A/D deslizam para os lados, Espaço sobe e a tecla de agachar desce. Sem tecla nenhuma ela para no ar.
// - Sem gravidade (o servidor não expulsa quem fica parado no ar), sem dano de queda, não toma dano e não pode ser
//   mirada. Sem a bruxa em cima (ou se ela perder a origem) a vassoura some.
// - A caixa cobre a bruxa sentada, para ela não atravessar paredes e tetos; o cabo fica logo abaixo das coxas dela,
//   então a vassoura pousada flutua um pouco acima do chão.
// Agachar não derruba a bruxa (ver SpectralBroom.onDismount) e o desenho dela de lado fica no BroomClient.
public class BroomEntity extends Entity {
    // Altura do cabo acima do fundo da caixa (onde a BroomRenderer desenha a vassoura)
    public static final double STICK_HEIGHT = 0.62;
    // 0.1 acima do Player.DEFAULT_VEHICLE_ATTACHMENT (0.6): sentada, o fundo das coxas da bruxa fica ~0.69 acima do
    // fundo da caixa, logo em cima do cabo (topo em ~0.67), em vez de o cabo atravessar as pernas dela
    private static final double SEAT_HEIGHT = 0.7;

    // Voo: a velocidade máxima é ACCELERATION / (1 - DRAG) = 1 bloco por tick (20 blocos/s), alcançada em ~2s
    private static final double ACCELERATION = 0.09;
    private static final double DRAG = 0.91;
    private static final double MAX_SPEED = 1.0;
    private static final double BACKWARD = 0.4;
    private static final double STRAFE = 0.5;
    private static final double LIFT = 0.8;

    // Brilho azul da magia da vassoura
    private static final DustParticleOptions BLUE_DUST = new DustParticleOptions(new Vector3f(0.45f, 0.8f, 1.0f), 1.0f);
    private static final double BRISTLES_BEHIND = 1.1;
    private static final double TIP_AHEAD = 1.9;

    private int lerpSteps;
    private double lerpX;
    private double lerpY;
    private double lerpZ;
    private double lerpYRot;
    private double lerpXRot;

    // Guardada pela skill: o Shift no ar não impede a bruxa de descer
    private boolean released;
    private int riderlessTicks;

    public BroomEntity(EntityType<? extends BroomEntity> type, Level level) {
        super(type, level);
        this.setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    public void release() {
        this.released = true;
    }

    public boolean isReleased() {
        return this.released;
    }

    @Nullable
    @Override
    public LivingEntity getControllingPassenger() {
        return this.getFirstPassenger() instanceof Player player ? player : null;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return this.getPassengers().isEmpty() && passenger instanceof Player;
    }

    @Override
    protected Vec3 getPassengerAttachmentPoint(Entity entity, EntityDimensions dimensions, float scale) {
        return new Vec3(0.0, SEAT_HEIGHT, 0.0);
    }

    // Desce onde está (o padrão poria a bruxa em cima da caixa, quase 2 blocos acima)
    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        return this.position();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean causeFallDamage(float fallDistance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    protected void checkFallDamage(double y, boolean onGround, BlockState state, BlockPos pos) {
        this.resetFallDistance();
    }

    @Override
    public void tick() {
        super.tick();
        this.tickLerp();
        if (this.isControlledByLocalInstance()) {
            if (this.getControllingPassenger() instanceof Player rider) {
                this.steer(rider);
            } else {
                this.setDeltaMovement(this.getDeltaMovement().scale(0.5));
            }
            this.move(MoverType.SELF, this.getDeltaMovement());
        } else {
            this.setDeltaMovement(Vec3.ZERO);
        }

        if (this.level().isClientSide) {
            this.sparkle();
        } else if (this.getFirstPassenger() instanceof Player rider && BruxaCoracao.isWitch(rider)) {
            this.riderlessTicks = 0;
        } else if (++this.riderlessTicks > 1) {
            this.vanish();
        }
    }

    // Só no cliente de quem pilota: a direção vem do olhar da bruxa e as teclas vêm do próprio jogador (xxa/zza/jumping,
    // que o LocalPlayer preenche com o teclado também quando está montado)
    private void steer(Player rider) {
        this.setYRot(rider.getYRot());
        double yaw = Math.toRadians(rider.getYRot());
        Vec3 look = rider.getLookAngle();
        Vec3 left = new Vec3(Math.cos(yaw), 0.0, Math.sin(yaw));
        double forward = rider.zza < 0 ? rider.zza * BACKWARD : rider.zza;
        // Só roda no cliente de quem pilota (ver tick), onde a classe do cliente BroomInput existe
        boolean descending = this.level().isClientSide && BroomInput.descending();
        double lift = (rider.jumping ? 1.0 : 0.0) - (descending ? 1.0 : 0.0);
        Vec3 push = look.scale(forward).add(left.scale(rider.xxa * STRAFE)).add(0.0, lift * LIFT, 0.0);
        Vec3 velocity = this.getDeltaMovement().scale(DRAG).add(push.scale(ACCELERATION));
        if (velocity.lengthSqr() > MAX_SPEED * MAX_SPEED) {
            velocity = velocity.normalize().scale(MAX_SPEED);
        }
        this.setDeltaMovement(velocity);
    }

    // Faíscas azuis saindo da palha (mais quando ela anda) e um brilho de vez em quando na ponta do cabo
    private void sparkle() {
        double yaw = Math.toRadians(this.getYRot());
        Vec3 forward = new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
        Vec3 stick = this.position().add(0.0, STICK_HEIGHT, 0.0);
        double moved = this.position().subtract(this.xo, this.yo, this.zo).length();
        if (moved > 0.05 || this.tickCount % 4 == 0) {
            Vec3 bristles = stick.subtract(forward.scale(BRISTLES_BEHIND));
            this.level().addParticle(BLUE_DUST,
                    bristles.x + (this.random.nextDouble() - 0.5) * 0.3,
                    bristles.y + (this.random.nextDouble() - 0.5) * 0.3,
                    bristles.z + (this.random.nextDouble() - 0.5) * 0.3, 0.0, 0.0, 0.0);
        }
        if (moved > 0.3 && this.tickCount % 2 == 0) {
            Vec3 bristles = stick.subtract(forward.scale(BRISTLES_BEHIND + 0.3));
            this.level().addParticle(ParticleTypes.END_ROD, bristles.x, bristles.y, bristles.z,
                    (this.random.nextDouble() - 0.5) * 0.04, (this.random.nextDouble() - 0.5) * 0.04,
                    (this.random.nextDouble() - 0.5) * 0.04);
        }
        if (this.tickCount % 10 == 0) {
            Vec3 tip = stick.add(forward.scale(TIP_AHEAD));
            this.level().addParticle(ParticleTypes.GLOW, tip.x, tip.y, tip.z, 0.0, 0.0, 0.0);
        }
    }

    // Só no servidor
    public void vanish() {
        if (this.level() instanceof ServerLevel level) {
            Vec3 stick = this.position().add(0.0, STICK_HEIGHT, 0.0);
            level.sendParticles(BLUE_DUST, stick.x, stick.y, stick.z, 25, 0.8, 0.2, 0.8, 0.0);
            level.sendParticles(ParticleTypes.END_ROD, stick.x, stick.y, stick.z, 8, 0.5, 0.2, 0.5, 0.03);
            level.playSound(null, stick.x, stick.y, stick.z, SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.8f, 1.4f);
        }
        this.discard();
    }

    // Interpolação nos outros clientes, como no barco
    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        this.lerpX = x;
        this.lerpY = y;
        this.lerpZ = z;
        this.lerpYRot = yRot;
        this.lerpXRot = xRot;
        this.lerpSteps = Math.max(steps, 3);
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

    @Override
    public float lerpTargetXRot() {
        return this.lerpSteps > 0 ? (float) this.lerpXRot : this.getXRot();
    }

    @Override
    public float lerpTargetYRot() {
        return this.lerpSteps > 0 ? (float) this.lerpYRot : this.getYRot();
    }

    private void tickLerp() {
        if (this.isControlledByLocalInstance()) {
            this.lerpSteps = 0;
            this.syncPacketPositionCodec(this.getX(), this.getY(), this.getZ());
        }
        if (this.lerpSteps > 0) {
            this.lerpPositionAndRotationStep(this.lerpSteps, this.lerpX, this.lerpY, this.lerpZ, this.lerpYRot, this.lerpXRot);
            this.lerpSteps--;
        }
    }
}
