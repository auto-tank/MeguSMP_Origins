package com.drigohhh.megusmporigins.entity.clowntown;

import com.drigohhh.megusmporigins.registry.clowntown.ClownTownRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// A bolha de sabão do Delusion's Gift (o segundo efeito dos presentes). O alvo vai dentro dela como passageiro: ele não
// anda (nem sai agachando, ver DelusionsGift.onDismount), mas ainda ataca e usa itens, e continua levando dano. A bolha
// sobe RISE blocos em RISE_TICKS (para antes, se bater no teto) e fica boiando; aos LIFE_TICKS ela estoura e o alvo cai,
// com o dano de queda normal. Se o alvo morrer ou sair dela de outro jeito (teleporte, troca de dimensão), ela estoura
// na hora. Fica salva com o mundo (com o tempo que já passou): o jogador que sai do jogo dentro dela volta dentro dela.
// O desenho (a esfera furta-cor em volta do alvo e as bolhinhas estourando) fica no SoapBubbleRenderer.
public class SoapBubbleEntity extends Entity {
    public static final int LIFE_TICKS = 10 * 20;
    private static final double RISE = 4.0;
    private static final int RISE_TICKS = 40;
    // O aviso a quem está preso vai um pouco depois de montar, para não ser trocado pelo "agache para descer" do vanilla
    private static final int NOTICE_TICK = 3;
    // Bolhinhas estourando na superfície, por tick (no cliente)
    private static final int BUBBLES_PER_TICK = 5;

    private int age;
    private double startY;
    private boolean popping;

    public SoapBubbleEntity(EntityType<? extends SoapBubbleEntity> type, Level level) {
        super(type, level);
        this.setNoGravity(true);
        this.noPhysics = true;
    }

    // Só no servidor: prende o alvo numa bolha nova, no lugar onde ele está. Devolve false se ele não pode ser preso.
    public static boolean wrap(ServerLevel level, LivingEntity target) {
        if (target.getVehicle() instanceof SoapBubbleEntity || target instanceof EnderDragon || target.isSleeping()) {
            return false;
        }
        SoapBubbleEntity bubble = new SoapBubbleEntity(ClownTownRegistry.SOAP_BUBBLE.get(), level);
        bubble.setPos(target.getX(), target.getY(), target.getZ());
        bubble.startY = target.getY();
        level.addFreshEntity(bubble);
        if (!target.startRiding(bubble, true)) {
            bubble.discard();
            return false;
        }
        target.fallDistance = 0.0f;
        level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE,
                SoundSource.PLAYERS, 1.0f, 1.4f);
        return true;
    }

    // Quem está preso nela agora (null depois que estourou)
    public Entity trapped() {
        return this.getFirstPassenger();
    }

    // Segura o passageiro: agachar não o tira enquanto ela não estourou
    public boolean holds(Entity passenger) {
        return !this.popping && !this.isRemoved() && passenger.isAlive() && !passenger.isRemoved();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        this.age = tag.getInt("Age");
        this.startY = tag.contains("StartY") ? tag.getDouble("StartY") : this.getY();
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("Age", this.age);
        tag.putDouble("StartY", this.startY);
    }

    @Override
    public void tick() {
        super.tick();
        Entity passenger = this.getFirstPassenger();
        if (this.level().isClientSide) {
            if (passenger != null) {
                bubbles(passenger);
            }
            return;
        }
        this.age++;
        if (passenger == null || !passenger.isAlive() || this.age >= LIFE_TICKS) {
            pop();
            return;
        }
        if (this.age == NOTICE_TICK && passenger instanceof ServerPlayer player) {
            player.displayClientMessage(Component.literal("Preso numa bolha de sabão!")
                    .withStyle(ChatFormatting.LIGHT_PURPLE), true);
        }
        rise(passenger);
    }

    // Sobe até RISE blocos acima de onde começou, sem atravessar o teto (a caixa do passageiro é que conta)
    private void rise(Entity passenger) {
        double target = this.startY + RISE * Math.min(1.0, (double) this.age / RISE_TICKS);
        double step = target - this.getY();
        if (step <= 1.0E-3) {
            return;
        }
        AABB moved = passenger.getBoundingBox().move(0.0, step, 0.0);
        if (this.level().noCollision(passenger, moved)) {
            this.setPos(this.getX(), this.getY() + step, this.getZ());
        }
    }

    // Só no servidor: estoura, soltando quem estava dentro onde ele está (e ele cai dali)
    public void pop() {
        if (this.popping) {
            return;
        }
        this.popping = true;
        Entity passenger = this.getFirstPassenger();
        Vec3 center = passenger != null
                ? passenger.position().add(0.0, passenger.getBbHeight() / 2, 0.0)
                : this.position();
        this.ejectPassengers();
        if (passenger != null) {
            passenger.fallDistance = 0.0f;
        }
        if (this.level() instanceof ServerLevel level) {
            double spread = passenger != null ? Math.max(passenger.getBbWidth(), passenger.getBbHeight()) / 2 : 0.5;
            level.sendParticles(ParticleTypes.BUBBLE_POP, center.x, center.y, center.z, 80, spread, spread, spread, 0.08);
            level.sendParticles(ParticleTypes.SPLASH, center.x, center.y, center.z, 50, spread, spread, spread, 0.1);
            level.playSound(null, center.x, center.y, center.z, SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.PLAYERS,
                    2.0f, 0.8f);
        }
        this.discard();
    }

    // Bolhinhas estourando na superfície da bolha (BUBBLES_PER_TICK por tick) e, de vez em quando, uma escorrendo
    private void bubbles(Entity passenger) {
        double radius = radiusFor(passenger);
        Vec3 center = passenger.position().add(0.0, passenger.getBbHeight() / 2, 0.0);
        for (int i = 0; i < BUBBLES_PER_TICK; i++) {
            Vec3 direction = new Vec3(this.random.nextGaussian(), this.random.nextGaussian(), this.random.nextGaussian())
                    .normalize().scale(radius);
            this.level().addParticle(ParticleTypes.BUBBLE_POP, center.x + direction.x, center.y + direction.y,
                    center.z + direction.z, direction.x * 0.01, direction.y * 0.01, direction.z * 0.01);
        }
        if (this.random.nextInt(3) == 0) {
            Vec3 direction = new Vec3(this.random.nextGaussian(), this.random.nextGaussian(), this.random.nextGaussian())
                    .normalize().scale(radius);
            this.level().addParticle(ParticleTypes.SPLASH, center.x + direction.x, center.y + direction.y,
                    center.z + direction.z, 0.0, 0.0, 0.0);
        }
    }

    // O raio da esfera em volta do passageiro (o mesmo no desenho)
    public static double radiusFor(Entity passenger) {
        return Math.max(passenger.getBbWidth(), passenger.getBbHeight()) / 2 + 0.35;
    }

    // O passageiro fica com os pés no ponto da bolha (sem o deslocamento de assento do vanilla)
    @Override
    protected void positionRider(Entity passenger, MoveFunction callback) {
        callback.accept(passenger, this.getX(), this.getY(), this.getZ());
    }

    // Em pé, não sentado
    @Override
    public boolean shouldRiderSit() {
        return false;
    }

    // Sai onde está (o padrão poria o alvo em cima da caixa da bolha)
    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        return passenger.position();
    }

    // Debaixo d'água ele continua preso
    @Override
    public boolean dismountsUnderwater() {
        return false;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return this.getPassengers().isEmpty();
    }

    // A esfera é bem maior que a caixa da entidade: não some da tela antes da hora
    @Override
    public AABB getBoundingBoxForCulling() {
        return this.getBoundingBox().inflate(2.0, 3.0, 2.0);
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

    // Não é algo que dê para interagir nem empurrar
    @Override
    public boolean canBeCollidedWith() {
        return false;
    }
}
