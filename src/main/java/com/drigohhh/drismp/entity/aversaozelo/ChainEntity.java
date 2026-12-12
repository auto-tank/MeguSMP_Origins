package com.drigohhh.drismp.entity.aversaozelo;

import com.drigohhh.drismp.aversaozelo.AversionZeal;
import com.drigohhh.drismp.aversaozelo.StoredHearts;
import com.drigohhh.drismp.registry.aversaozelo.AversaoZeloRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.UUID;

// Uma das correntes da Aversão e Zelo (as duas usam esta entidade; quem decide o que cada uma faz ao prender é o tipo):
// - FLYING: sai do olho do dono (para acertar exatamente o que está na mira; o desenho sai do braço) e voa reto, sem
//   gravidade, até o alcance do arremesso. Atravessa o que não tem colisão (grama, flores) e para no primeiro bloco
//   sólido ou na primeira criatura que ela pode prender (AversionZeal.canAversionLatch / canZealLatch);
// - LATCHED: presa no alvo, anda junto com ele por até LATCH_TICKS:
//   - a Aversão drena 1 coração por segundo (o primeiro na hora), com Cegueira e Lentidão I no alvo, e guarda o que o
//     alvo perdeu de fato (StoredHearts). O dono pode trazer o alvo até ele (a tecla de novo) ou arremessá-lo para onde
//     olha (o clique de ataque, AversionFlingPayload);
//   - o Zelo gasta 1 coração guardado a cada 0,5s: cura meio coração do receptor ou, com ele de vida cheia, conta para a
//     Força (I com 1-3 corações, II com 4-6, III com 7+), que dura 12s desde o último coração gasto. Presa no próprio
//     dono (o modo "você mesmo"), ela é desenhada enrolada nele;
//   longe demais (o alcance do arremesso + SNAP_SLACK), ela arrebenta;
// - RETRACTING: volta voando para o braço e some. A recarga começa quando ela solta (AversionZeal.chainReleased).
// Sem o dono (saiu do jogo, morreu, mudou de mundo, deixou de ser a origem) ela some na hora. Nunca é salva com o mundo.
public class ChainEntity extends Entity {
    public static final byte AVERSION = 0;
    public static final byte ZEAL = 1;

    public static final byte FLYING = 0;
    public static final byte LATCHED = 1;
    public static final byte RETRACTING = 2;

    // Presa no alvo por até 5s
    public static final int LATCH_TICKS = 5 * 20;
    // Aversão: 1 coração (2 de vida) por segundo
    private static final int DRAIN_INTERVAL = 20;
    private static final float DRAIN_DAMAGE = 2.0f;
    // Cegueira e Lentidão no drenado, renovadas a cada dreno (somem logo depois que a corrente solta)
    private static final int DEBUFF_TICKS = 30;
    // Bônus por matar um jogador com o dreno: x1,2 com 1 coração roubado dele, até x1,5 com 5 (o dreno inteiro)
    private static final double KILL_BONUS_MIN = 0.2;
    private static final double KILL_BONUS_MAX = 0.5;
    private static final double KILL_BONUS_FULL_HEARTS = 5.0;
    // Zelo: 1 coração guardado (2 de vida) a cada 0,5s, que cura meio coração (1 de vida)
    private static final int TRANSFER_INTERVAL = 10;
    private static final double TRANSFER = 2.0;
    private static final int STRENGTH_TICKS = 12 * 20;
    private static final String[] ROMAN = {"I", "II", "III"};
    private static final double EPSILON = 1.0E-3;
    // Folga além do alcance do arremesso antes de a corrente arrebentar
    private static final double SNAP_SLACK = 4.0;
    // Trazer: o alvo voa até ficar a uns PULL_STOP blocos do dono (no ar a velocidade cai 9% por tick)
    private static final double PULL_FACTOR = 0.125;
    private static final double PULL_STOP = 2.0;
    private static final double PULL_MAX_SPEED = 3.0;
    private static final double PULL_LIFT = 0.45;
    // Arremessar: para onde o dono olha, até 5 blocos (reto para cima sobe 5; na horizontal anda 5). O pulinho tira do
    // chão quem é jogado na horizontal; olhando para baixo, quem está no ar é jogado para baixo.
    private static final double FLING_DISTANCE = 5.0;
    private static final double FLING_HOP = 0.25;
    private static final double FLING_SLAM_SPEED = 1.0;
    private static final double MAX_FLING_VERTICAL = 4.0;
    // A física do vanilla para quem anda (LivingEntity.travel): no ar 0,91 na horizontal e 0,98 na vertical por tick
    private static final double AIR_FRICTION = 0.91;
    private static final double VERTICAL_DRAG = 0.98;
    private static final int SIMULATION_TICKS = 200;
    // A volta para o braço
    private static final double RETRACT_SPEED = 2.5;
    private static final int MAX_RETRACT_TICKS = 40;
    private static final double HAND_DROP = 0.6;

    public static final int AVERSION_COLOR = 0xB0182E;
    public static final int ZEAL_COLOR = 0xFFC94A;
    private static final DustParticleOptions AVERSION_DUST = dust(AVERSION_COLOR, 1.0f);
    private static final DustParticleOptions ZEAL_DUST = dust(ZEAL_COLOR, 0.9f);

    private static final EntityDataAccessor<Byte> DATA_KIND =
            SynchedEntityData.defineId(ChainEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> DATA_STATE =
            SynchedEntityData.defineId(ChainEntity.class, EntityDataSerializers.BYTE);
    // Ids de rede do dono e do alvo (-1 = nenhum): o cliente desenha a corrente do braço do dono até o alvo
    private static final EntityDataAccessor<Integer> DATA_OWNER =
            SynchedEntityData.defineId(ChainEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_TARGET =
            SynchedEntityData.defineId(ChainEntity.class, EntityDataSerializers.INT);

    // Só no servidor
    @Nullable
    private UUID ownerId;
    @Nullable
    private LivingEntity target;
    private double range;
    private double travelled;
    private int stateTicks;
    private long latchedAt;
    // Aversão: vida roubada do alvo neste agarrão; o alvo morreu pelo dreno (ver AversionZeal.onDeath)
    private double stolen;
    private boolean killedByDrain;
    // Zelo: vida guardada gasta com o receptor de vida cheia (vira Força)
    private double spentWhileFull;
    private boolean released;

    public ChainEntity(EntityType<? extends ChainEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    // Arremessada do olho do dono, na direção da mira
    public static ChainEntity launch(ServerPlayer owner, byte kind, double range, double speed) {
        ChainEntity chain = new ChainEntity(AversaoZeloRegistry.CHAIN.get(), owner.level());
        chain.setup(owner, kind, range);
        Vec3 eye = owner.getEyePosition();
        chain.setPos(eye.x, eye.y, eye.z);
        chain.setOldPosAndRot();
        chain.setDeltaMovement(owner.getLookAngle().scale(speed));
        owner.level().addFreshEntity(chain);
        return chain;
    }

    // O Zelo no modo "você mesmo": já sai presa no dono
    public static ChainEntity latchOnSelf(ServerPlayer owner) {
        ChainEntity chain = new ChainEntity(AversaoZeloRegistry.CHAIN.get(), owner.level());
        chain.setup(owner, ZEAL, 0.0);
        chain.setPos(owner.getX(), owner.getY(0.5), owner.getZ());
        chain.setOldPosAndRot();
        owner.level().addFreshEntity(chain);
        chain.latch(owner, owner);
        return chain;
    }

    private void setup(ServerPlayer owner, byte kind, double range) {
        this.ownerId = owner.getUUID();
        this.range = range;
        this.entityData.set(DATA_KIND, kind);
        this.entityData.set(DATA_OWNER, owner.getId());
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_KIND, AVERSION);
        builder.define(DATA_STATE, FLYING);
        builder.define(DATA_OWNER, -1);
        builder.define(DATA_TARGET, -1);
    }

    // ===== Nos dois lados =====

    public byte kind() {
        return this.entityData.get(DATA_KIND);
    }

    public byte state() {
        return this.entityData.get(DATA_STATE);
    }

    public boolean isLatched() {
        return state() == LATCHED;
    }

    public int ownerNetworkId() {
        return this.entityData.get(DATA_OWNER);
    }

    public int targetNetworkId() {
        return this.entityData.get(DATA_TARGET);
    }

    // ===== Servidor =====

    @Nullable
    public UUID ownerId() {
        return ownerId;
    }

    @Nullable
    public LivingEntity target() {
        return target;
    }

    // gameTime em que ela prendeu no alvo (para o relógio da skill)
    public long latchedAt() {
        return latchedAt;
    }

    @Nullable
    private ServerPlayer owner() {
        return ownerId == null || level().getServer() == null ? null : level().getServer().getPlayerList().getPlayer(ownerId);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            return;
        }
        ServerPlayer owner = owner();
        if (owner == null || !owner.isAlive() || owner.level() != level() || !AversionZeal.isAversaoZelo(owner)) {
            release(owner);
            discard();
            return;
        }
        // O id de rede muda quando alguém volta de outra dimensão
        if (ownerNetworkId() != owner.getId()) {
            this.entityData.set(DATA_OWNER, owner.getId());
        }
        switch (state()) {
            case FLYING -> tickFlying(owner);
            case LATCHED -> tickLatched(owner);
            case RETRACTING -> tickRetracting(owner);
            default -> discard();
        }
    }

    private void tickFlying(ServerPlayer owner) {
        Vec3 from = position();
        Vec3 motion = getDeltaMovement();
        double step = Math.min(motion.length(), range - travelled);
        if (step <= EPSILON) {
            retract(owner);
            return;
        }
        Vec3 to = from.add(motion.normalize().scale(step));
        BlockHitResult block = level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 end = block.getType() == HitResult.Type.MISS ? to : block.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(level(), this, from, end,
                new AABB(from, end).inflate(1.0), entity -> canLatch(owner, entity), 0.4f);
        if (hit != null && hit.getEntity() instanceof LivingEntity living) {
            setPos(hit.getLocation());
            latch(owner, living);
            return;
        }
        setPos(end);
        travelled += from.distanceTo(end);
        if (block.getType() != HitResult.Type.MISS) {
            level().playSound(null, end.x, end.y, end.z, SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.8f, 1.2f);
            retract(owner);
        } else if (travelled >= range - EPSILON) {
            retract(owner);
        } else if (tickCount % 2 == 0) {
            ((ServerLevel) level()).sendParticles(dustParticle(), end.x, end.y, end.z, 1, 0.05, 0.05, 0.05, 0.0);
        }
    }

    private boolean canLatch(ServerPlayer owner, Entity entity) {
        if (!(entity instanceof LivingEntity living) || entity == owner) {
            return false;
        }
        return kind() == AVERSION ? AversionZeal.canAversionLatch(owner, living) : AversionZeal.canZealLatch(owner, living);
    }

    private void latch(ServerPlayer owner, LivingEntity living) {
        this.target = living;
        this.latchedAt = level().getGameTime();
        this.stateTicks = 0;
        setDeltaMovement(Vec3.ZERO);
        this.entityData.set(DATA_STATE, LATCHED);
        this.entityData.set(DATA_TARGET, living.getId());
        level().playSound(null, living.getX(), living.getY(), living.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS,
                1.2f, kind() == AVERSION ? 0.7f : 1.3f);
        if (kind() == ZEAL && living == owner) {
            owner.displayClientMessage(Component.literal("O Zelo se enrola em você").withStyle(ChatFormatting.GOLD), true);
        }
    }

    private void tickLatched(ServerPlayer owner) {
        LivingEntity living = target;
        if (living == null || !living.isAlive() || living.isRemoved() || living.level() != level()) {
            retract(owner);
            return;
        }
        if (living != owner && living.distanceTo(owner) > range + SNAP_SLACK) {
            level().playSound(null, living.getX(), living.getY(), living.getZ(), SoundEvents.CHAIN_BREAK,
                    SoundSource.PLAYERS, 1.0f, 0.8f);
            owner.displayClientMessage(Component.literal(kindName() + " arrebentou: o alvo foi longe demais")
                    .withStyle(ChatFormatting.GRAY), true);
            retract(owner);
            return;
        }
        setPos(living.getX(), living.getY(0.5), living.getZ());
        if (kind() == AVERSION) {
            if (stateTicks % DRAIN_INTERVAL == 0) {
                drain(owner, living);
            }
        } else if (stateTicks % TRANSFER_INTERVAL == 0) {
            transfer(owner, living);
        }
        if (isRemoved() || state() != LATCHED) {
            return;
        }
        if (++stateTicks >= LATCH_TICKS) {
            retract(owner);
        }
    }

    // ===== Aversão =====

    private void drain(ServerPlayer owner, LivingEntity living) {
        float before = living.getHealth() + living.getAbsorptionAmount();
        // O dreno não dá ao alvo o tempo de invulnerabilidade de um golpe (os golpes dos outros continuam entrando)
        int invulnerable = living.invulnerableTime;
        DamageSource source = new DamageSource(level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(AversaoZeloRegistry.AVERSION_DRAIN), owner);
        living.hurt(source, DRAIN_DAMAGE);
        living.invulnerableTime = invulnerable;
        // Morto (ou caído, com o PlayerRevive) pelo dreno: tudo o que ele ainda tinha foi roubado
        double lost = killedByDrain ? before : Math.max(0.0, before - (living.getHealth() + living.getAbsorptionAmount()));
        if (lost > EPSILON) {
            stolen += lost;
            double kept = StoredHearts.add(owner, lost);
            StoredHearts.feed(owner);
            trail((ServerLevel) level(), living.position().add(0, living.getBbHeight() * 0.6, 0),
                    owner.position().add(0, owner.getBbHeight() * 0.6, 0), AVERSION_DUST);
            level().playSound(null, living.getX(), living.getY(), living.getZ(), SoundEvents.CHAIN_STEP,
                    SoundSource.PLAYERS, 1.0f, 0.6f);
            level().playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.WARDEN_HEARTBEAT,
                    SoundSource.PLAYERS, 0.6f, 1.4f);
            if (killedByDrain) {
                killBonus(owner, living);
            } else {
                owner.displayClientMessage(Component.literal("A Aversão roubou " + StoredHearts.formatHearts(stolen)
                        + (kept + EPSILON < lost ? " (estoque cheio)" : "")).withStyle(ChatFormatting.RED), true);
            }
        }
        if (killedByDrain || !living.isAlive()) {
            retract(owner);
            return;
        }
        living.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, DEBUFF_TICKS, 0, false, true, true), owner);
        living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, DEBUFF_TICKS, 0, false, true, true), owner);
    }

    // Avisado pelo AversionZeal.onDeath: o alvo morreu (ou caiu) com o dreno desta corrente
    public void markKilledByDrain() {
        this.killedByDrain = true;
    }

    // Matou um jogador com o dreno: x1,2 a x1,5 do que foi roubado dele neste agarrão, crescendo com o quanto foi
    // roubado (1 coração rende x1,2; 5, o dreno inteiro, rendem x1,5). Criaturas não dão bônus.
    private void killBonus(ServerPlayer owner, LivingEntity victim) {
        if (!(victim instanceof Player)) {
            owner.displayClientMessage(Component.literal("A Aversão roubou " + StoredHearts.formatHearts(stolen))
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        double t = Mth.clamp((stolen / 2.0 - 1.0) / (KILL_BONUS_FULL_HEARTS - 1.0), 0.0, 1.0);
        double extra = KILL_BONUS_MIN + (KILL_BONUS_MAX - KILL_BONUS_MIN) * t;
        double bonus = stolen * extra;
        double kept = StoredHearts.add(owner, bonus);
        level().playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.WARDEN_HEARTBEAT,
                SoundSource.PLAYERS, 1.2f, 0.6f);
        ((ServerLevel) level()).sendParticles(AVERSION_DUST, owner.getX(), owner.getY(0.6), owner.getZ(), 30,
                0.4, 0.6, 0.4, 0.0);
        owner.displayClientMessage(Component.literal("A Aversão roubou " + StoredHearts.formatHearts(stolen) + " + "
                + StoredHearts.formatHearts(bonus) + " de bônus pelo abate (x" + StoredHearts.formatNumber(1.0 + extra) + ")"
                + (kept + EPSILON < bonus ? " (estoque cheio)" : "")).withStyle(ChatFormatting.DARK_RED), true);
    }

    // Trazer: o alvo voa até perto do dono, e a corrente solta
    public void pullTarget(ServerPlayer owner) {
        LivingEntity living = target;
        if (!isLatched() || living == null || living == owner) {
            return;
        }
        Vec3 toOwner = owner.position().subtract(living.position());
        double horizontal = Math.sqrt(toOwner.x * toOwner.x + toOwner.z * toOwner.z);
        double speed = Math.min(PULL_MAX_SPEED, Math.max(0.0, horizontal - PULL_STOP) * PULL_FACTOR);
        double vx = horizontal > EPSILON ? toOwner.x / horizontal * speed : 0.0;
        double vz = horizontal > EPSILON ? toOwner.z / horizontal * speed : 0.0;
        double vy = Mth.clamp(toOwner.y * 0.1, -0.5, 1.2) + PULL_LIFT;
        launchTarget(living, new Vec3(vx, vy, vz));
        level().playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS,
                1.0f, 0.6f);
        retract(owner);
    }

    // Arremessar: o alvo é jogado para onde o dono olha, até FLING_DISTANCE blocos, e a corrente solta
    public void flingTarget(ServerPlayer owner) {
        LivingEntity living = target;
        if (!isLatched() || living == null || living == owner) {
            return;
        }
        launchTarget(living, flingVelocity(living, owner.getLookAngle()));
        level().playSound(null, living.getX(), living.getY(), living.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP,
                SoundSource.PLAYERS, 1.0f, 0.6f);
        level().playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS,
                1.0f, 0.8f);
        retract(owner);
    }

    // A velocidade que leva o alvo a FLING_DISTANCE blocos na direção da mira, pela mesma física do vanilla (a gravidade
    // do próprio alvo, o arrasto do ar e o atrito do bloco embaixo dele), contando com chão plano:
    // - a parte vertical (olhando para cima) vira altura: reto para cima ele sobe 5 blocos e cai;
    // - a parte horizontal vira distância: na horizontal ele anda 5 blocos, com um pulinho (FLING_HOP) para sair do chão;
    // - olhando para baixo, no chão só conta a parte horizontal; no ar ele é jogado para baixo.
    private Vec3 flingVelocity(LivingEntity living, Vec3 look) {
        double gravity = Math.max(0.0, living.getGravity());
        double horizontalLook = Math.sqrt(look.x * look.x + look.z * look.z);
        boolean onGround = living.onGround();
        double vy;
        if (look.y > 0.0) {
            vy = Math.max(FLING_HOP, speedToRise(FLING_DISTANCE * look.y, gravity));
        } else {
            vy = onGround ? FLING_HOP : look.y * FLING_SLAM_SPEED;
        }
        if (horizontalLook < EPSILON) {
            return new Vec3(0.0, vy, 0.0);
        }
        BlockPos below = BlockPos.containing(living.getX(), living.getY() - 0.5, living.getZ());
        double groundFriction = level().getBlockState(below).getFriction(level(), below, living) * AIR_FRICTION;
        // A distância anda junto com a velocidade inicial: basta ver quanto 1 bloco/tick percorre
        double perUnit = horizontalTravel(vy, gravity, onGround, groundFriction);
        double speed = perUnit > EPSILON ? FLING_DISTANCE * horizontalLook / perUnit : 0.0;
        return new Vec3(look.x / horizontalLook * speed, vy, look.z / horizontalLook * speed);
    }

    // A velocidade vertical com que o alvo sobe exatamente "height" blocos (busca binária na altura do pico)
    private static double speedToRise(double height, double gravity) {
        double low = 0.0;
        double high = MAX_FLING_VERTICAL;
        for (int i = 0; i < 40; i++) {
            double middle = (low + high) / 2.0;
            if (riseOf(middle, gravity) < height) {
                low = middle;
            } else {
                high = middle;
            }
        }
        return high;
    }

    // Até onde sobe quem sai com essa velocidade vertical: move, depois a gravidade e o arrasto (como no vanilla)
    private static double riseOf(double vy, double gravity) {
        double height = 0.0;
        for (int tick = 0; tick < SIMULATION_TICKS && vy > 0.0; tick++) {
            height += vy;
            vy = (vy - gravity) * VERTICAL_DRAG;
        }
        return height;
    }

    // Quanto anda na horizontal quem sai a 1 bloco/tick com essa velocidade vertical: no ar perde 9% por tick, até
    // voltar à altura de onde saiu; no chão, o atrito do bloco (o primeiro tick ainda conta como chão, se saiu dele)
    private static double horizontalTravel(double vy, double gravity, boolean onGround, double groundFriction) {
        double distance = 0.0;
        double speed = 1.0;
        double height = 0.0;
        boolean grounded = onGround;
        for (int tick = 0; tick < SIMULATION_TICKS && speed > 1.0E-4; tick++) {
            double friction = grounded ? groundFriction : AIR_FRICTION;
            distance += speed;
            height += vy;
            grounded = height <= 0.0 && vy <= 0.0;
            if (grounded) {
                height = 0.0;
                vy = 0.0;
            } else {
                vy = (vy - gravity) * VERTICAL_DRAG;
            }
            speed *= friction;
        }
        return distance;
    }

    private static void launchTarget(LivingEntity living, Vec3 velocity) {
        living.stopRiding();
        if (living instanceof ServerPlayer player && player.isFallFlying()) {
            player.stopFallFlying();
        }
        living.setDeltaMovement(velocity);
        living.hasImpulse = true;
        // Avisa o cliente (o jogador se move pelo próprio cliente)
        living.hurtMarked = true;
    }

    // ===== Zelo =====

    private void transfer(ServerPlayer owner, LivingEntity receptor) {
        double stored = StoredHearts.stored(owner);
        if (stored <= EPSILON) {
            owner.displayClientMessage(Component.literal("O Zelo esgotou os corações guardados")
                    .withStyle(ChatFormatting.GRAY), true);
            retract(owner);
            return;
        }
        ServerLevel serverLevel = (ServerLevel) level();
        float missing = receptor.getMaxHealth() - receptor.getHealth();
        if (missing > EPSILON) {
            // Só gasta o que falta curar (2 guardados por coração curado)
            double spend = StoredHearts.spend(owner, Math.min(TRANSFER, missing * 2.0));
            receptor.heal((float) (spend / 2.0));
            serverLevel.sendParticles(ParticleTypes.HEART, receptor.getX(), receptor.getY(1.0) + 0.3, receptor.getZ(),
                    1, 0.3, 0.2, 0.3, 0.0);
            level().playSound(null, receptor.getX(), receptor.getY(), receptor.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME,
                    SoundSource.PLAYERS, 1.0f, 1.4f);
        } else {
            double spend = StoredHearts.spend(owner, TRANSFER);
            spentWhileFull += spend;
            int amplifier = strengthAmplifier(spentWhileFull / 2.0);
            receptor.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, STRENGTH_TICKS, amplifier), owner);
            serverLevel.sendParticles(ParticleTypes.CRIT, receptor.getX(), receptor.getY(0.6), receptor.getZ(),
                    6, 0.3, 0.4, 0.3, 0.1);
            level().playSound(null, receptor.getX(), receptor.getY(), receptor.getZ(), SoundEvents.ARMOR_EQUIP_GOLD.value(),
                    SoundSource.PLAYERS, 1.0f, 0.8f + 0.2f * amplifier);
            owner.displayClientMessage(Component.literal("Zelo: Força " + ROMAN[amplifier] + " ("
                    + StoredHearts.formatHearts(spentWhileFull) + " gastos)").withStyle(ChatFormatting.GOLD), true);
        }
        if (receptor != owner) {
            trail(serverLevel, owner.position().add(0, owner.getBbHeight() * 0.6, 0),
                    receptor.position().add(0, receptor.getBbHeight() * 0.6, 0), ZEAL_DUST);
        } else {
            serverLevel.sendParticles(ZEAL_DUST, owner.getX(), owner.getY(0.5), owner.getZ(), 6, 0.4, 0.6, 0.4, 0.0);
        }
        if (StoredHearts.stored(owner) <= EPSILON) {
            owner.displayClientMessage(Component.literal("O Zelo esgotou os corações guardados")
                    .withStyle(ChatFormatting.GRAY), true);
            retract(owner);
        }
    }

    // Força I com 1 a 3 corações gastos, II com 4 a 6 e III com 7 ou mais (o amplificador começa em 0)
    private static int strengthAmplifier(double hearts) {
        if (hearts >= 7.0 - EPSILON) {
            return 2;
        }
        return hearts >= 4.0 - EPSILON ? 1 : 0;
    }

    // ===== Soltar e voltar =====

    // O dono soltou (a tecla do Zelo de novo) ou a corrente foi interrompida (a Proteção de Corrente)
    public void releaseByOwner(ServerPlayer owner) {
        if (state() != RETRACTING) {
            level().playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.CHAIN_FALL, SoundSource.PLAYERS,
                    1.0f, 1.0f);
            retract(owner);
        }
    }

    private void retract(@Nullable ServerPlayer owner) {
        if (state() == RETRACTING) {
            return;
        }
        release(owner);
        this.target = null;
        this.stateTicks = 0;
        this.entityData.set(DATA_STATE, RETRACTING);
        this.entityData.set(DATA_TARGET, -1);
    }

    // A recarga começa (uma vez só): ao soltar, ao voltar sem acertar ou ao sumir de repente
    private void release(@Nullable ServerPlayer owner) {
        if (released || ownerId == null) {
            return;
        }
        released = true;
        AversionZeal.chainReleased(owner, ownerId, kind(), this);
    }

    private void tickRetracting(ServerPlayer owner) {
        Vec3 hand = owner.getEyePosition().subtract(0, HAND_DROP, 0);
        Vec3 toHand = hand.subtract(position());
        double distance = toHand.length();
        if (distance <= RETRACT_SPEED || ++stateTicks > MAX_RETRACT_TICKS) {
            discard();
            return;
        }
        setPos(position().add(toHand.scale(RETRACT_SPEED / distance)));
    }

    // Qualquer saída do mundo (o chunk descarregar, o dono sumir) solta de vez
    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (!level().isClientSide && ownerId != null) {
            release(owner());
            AversionZeal.chainGone(ownerId, kind(), this);
        }
    }

    // ===== Efeitos =====

    private ParticleOptions dustParticle() {
        return kind() == AVERSION ? AVERSION_DUST : ZEAL_DUST;
    }

    private String kindName() {
        return kind() == AVERSION ? "A Aversão" : "O Zelo";
    }

    // A vida correndo pela corrente
    private static void trail(ServerLevel level, Vec3 from, Vec3 to, ParticleOptions particle) {
        int points = Math.max(4, (int) Math.ceil(from.distanceTo(to) * 1.5));
        for (int i = 0; i <= points; i++) {
            Vec3 point = from.lerp(to, (double) i / points);
            level.sendParticles(particle, point.x, point.y, point.z, 1, 0.04, 0.04, 0.04, 0.0);
        }
    }

    private static DustParticleOptions dust(int color, float size) {
        return new DustParticleOptions(new Vector3f((color >> 16 & 0xFF) / 255f, (color >> 8 & 0xFF) / 255f,
                (color & 0xFF) / 255f), size);
    }

    // ===== Entidade =====

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return true;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
