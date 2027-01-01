package com.drigohhh.megusmporigins.mediador;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.mediador.MediadorRegistry;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.DustColorTransitionOptions;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Graviton (passiva do Mediador Fundamental): na criticalidade (HiggsMeter.isCritical) ele vira uma singularidade.
// Um campo de 12 blocos em volta dele, com o horizonte de eventos a 2. Parado por 1s, o campo cresce aos poucos (3s)
// até 24 blocos e o horizonte até 4; andando, volta do mesmo jeito. Vale para todos, menos ele e o time
// (MediadorAllies):
// - no campo, todos são puxados até ele (mais forte quanto mais perto) e ficam com Lentidão de I na borda a IV perto
//   do horizonte; dentro do horizonte, Lentidão V, Fraqueza II, Fadiga de Mineração II e Fome II;
// - quem está no ar é puxado com força para o chão (com o dano de queda normal) e quem plana de Elytra cai;
// - os projéteis caem antes de chegar e os itens no ar caem e escorregam até ele.
// O puxão dos mobs é feito aqui; o dos jogadores, no cliente de cada um (GravitonClient), porque o movimento do jogador
// é dele: aqui ele só recebe a marca escondida megusmp_origins:graviton_pull, com a força do puxão no nível dela.
// Todos veem o campo inteiro cheio de pó roxo flutuando, como um espaço (com partículas de portal escorrendo para ele),
// e uma esfera de pó roxo-escuro no horizonte, e ouvem o zumbido do Beacon, grave, a cada 4s.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Graviton {
    private static final double RADIUS = 12.0;
    private static final double STILL_RADIUS = 24.0;
    private static final double HORIZON = 2.0;
    private static final double STILL_HORIZON = 4.0;
    // Parado = andou menos que isso na horizontal no tick
    private static final double STILL_MOVE = 0.01;
    private static final int STILL_TICKS = 20;
    private static final int GROW_TICKS = 3 * 20;
    // O GravitonClient procura a singularidade até essa distância
    public static final double MAX_RADIUS = STILL_RADIUS;

    // Os efeitos (e a marca do puxão) são renovados de 5 em 5 ticks e duram 10: quem sai do campo os perde logo
    private static final int EFFECT_INTERVAL = 5;
    private static final int EFFECT_TICKS = 10;

    // O puxão até ele, por tick, na horizontal: da borda (PULL_MIN) ao horizonte (PULL_MAX). A marca dos jogadores leva
    // a proximidade em PULL_LEVELS níveis. Bem perto dele o puxão para, para ninguém ficar sacudindo em cima dele
    private static final double PULL_MIN = 0.02;
    private static final double PULL_MAX = 0.08;
    public static final int PULL_LEVELS = 10;
    private static final double PULL_DEAD_ZONE = 1.0;
    // Para o chão, por tick, de quem está no ar
    private static final double DOWN_PULL = 0.3;
    private static final double MAX_FALL_SPEED = 3.0;
    private static final double PROJECTILE_PULL = 0.2;
    private static final double ITEM_PULL = 0.1;
    private static final double ITEM_SLIDE = 0.04;

    private static final int HUM_INTERVAL = 80;
    // O espaço do campo, a cada tick: grupinhos de pó roxo (que escurece ao sumir) espalhados pelo volume, mais em campo
    // maior, e algumas partículas de portal escorrendo um quarto do caminho até ele
    private static final DustColorTransitionOptions SPACE_DUST = new DustColorTransitionOptions(
            new Vector3f(0.62f, 0.38f, 0.86f), new Vector3f(0.22f, 0.08f, 0.36f), 1.0f);
    private static final double SPACE_CLUSTERS_PER_BLOCK = 0.75;
    private static final int SPACE_CLUSTER_SIZE = 3;
    private static final double SPACE_CLUSTER_SPREAD = 0.8;
    private static final int SPACE_STREAKS = 4;
    private static final double STREAK_PULL = 0.25;
    private static final DustParticleOptions HORIZON_DUST = new DustParticleOptions(new Vector3f(0.16f, 0.06f, 0.27f), 0.6f);

    private static final class Field {
        Vec3 last;
        int still;
        double growth;
        long humAt;

        Field(Vec3 last, long humAt) {
            this.last = last;
            this.humAt = humAt;
        }
    }

    // Só no servidor: o campo de cada Mediador em criticalidade
    private static final Map<UUID, Field> FIELDS = new HashMap<>();

    private Graviton() {}

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!HiggsMeter.isCritical(player) || player.isSpectator() || player.isDeadOrDying()) {
            FIELDS.remove(player.getUUID());
            return;
        }
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        Field field = FIELDS.computeIfAbsent(player.getUUID(), id -> new Field(player.position(), now));

        Vec3 pos = player.position();
        double dx = pos.x - field.last.x;
        double dz = pos.z - field.last.z;
        field.last = pos;
        field.still = dx * dx + dz * dz < STILL_MOVE * STILL_MOVE ? field.still + 1 : 0;
        field.growth = Mth.clamp(field.growth + (field.still >= STILL_TICKS ? 1.0 : -1.0) / GROW_TICKS, 0.0, 1.0);
        double radius = Mth.lerp(field.growth, RADIUS, STILL_RADIUS);
        double horizon = Mth.lerp(field.growth, HORIZON, STILL_HORIZON);

        Vec3 center = singularity(player);
        boolean effectTick = now % EFFECT_INTERVAL == 0;
        for (Entity entity : level.getEntities(player, new AABB(center, center).inflate(radius),
                entity -> entity.isAlive() && !entity.isSpectator())) {
            double distance = entity.getBoundingBox().getCenter().distanceTo(center);
            if (distance > radius || MediadorAllies.isAlly(player, entity)) {
                continue;
            }
            if (entity instanceof LivingEntity living) {
                // 0 na borda do campo, 1 do horizonte para dentro
                double closeness = distance <= horizon ? 1.0 : (radius - distance) / (radius - horizon);
                affect(player, living, center, distance <= horizon, closeness, effectTick);
            } else if (entity instanceof Projectile projectile) {
                pullProjectile(projectile);
            } else if (entity instanceof ItemEntity item) {
                pullItem(item, center);
            }
        }

        visuals(level, center, radius, horizon);
        if (now >= field.humAt) {
            level.playSound(null, center.x, center.y, center.z, SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, 1.2f, 0.6f);
            field.humAt = now + HUM_INTERVAL;
        }
    }

    // O centro do campo: o meio do corpo dele
    public static Vec3 singularity(Player mediador) {
        return mediador.position().add(0.0, mediador.getBbHeight() / 2, 0.0);
    }

    private static void affect(ServerPlayer mediador, LivingEntity living, Vec3 center, boolean inHorizon, double closeness,
                               boolean effectTick) {
        if (living instanceof EnderDragon || (living instanceof Player player && player.isCreative())) {
            return;
        }
        if (effectTick) {
            if (inHorizon) {
                effect(mediador, living, MobEffects.MOVEMENT_SLOWDOWN, 4);
                effect(mediador, living, MobEffects.WEAKNESS, 1);
                effect(mediador, living, MobEffects.DIG_SLOWDOWN, 1);
                effect(mediador, living, MobEffects.HUNGER, 1);
            } else {
                // Lentidão I, II, III e IV, em quatro faixas iguais da borda até o horizonte
                effect(mediador, living, MobEffects.MOVEMENT_SLOWDOWN, Math.min(3, (int) (closeness * 4)));
            }
            if (living instanceof ServerPlayer) {
                living.addEffect(new MobEffectInstance(MediadorRegistry.GRAVITON_PULL, EFFECT_TICKS,
                        (int) Math.round(closeness * PULL_LEVELS), false, false, false), mediador);
            }
        }
        if (living instanceof ServerPlayer player) {
            if (player.isFallFlying()) {
                player.stopFallFlying();
            }
            return;
        }
        if (living.isPassenger()) {
            return;
        }
        living.setDeltaMovement(pulled(living, living.getDeltaMovement(), center, closeness));
        living.hurtMarked = true;
    }

    // A velocidade de quem está no campo depois do puxão: até a singularidade e, no ar, para o chão. O mesmo cálculo
    // vale para os mobs (aqui) e para o jogador (no cliente dele)
    public static Vec3 pulled(LivingEntity living, Vec3 velocity, Vec3 center, double closeness) {
        double toX = center.x - living.getX();
        double toZ = center.z - living.getZ();
        double horizontal = Math.sqrt(toX * toX + toZ * toZ);
        if (horizontal > PULL_DEAD_ZONE) {
            double strength = Mth.lerp(closeness, PULL_MIN, PULL_MAX);
            velocity = velocity.add(toX / horizontal * strength, 0.0, toZ / horizontal * strength);
        }
        if (!living.onGround() && !living.isInWater() && !living.isInLava()) {
            velocity = new Vec3(velocity.x, Math.max(velocity.y - DOWN_PULL, -MAX_FALL_SPEED), velocity.z);
        }
        return velocity;
    }

    private static void effect(ServerPlayer mediador, LivingEntity living, Holder<MobEffect> effect, int amplifier) {
        living.addEffect(new MobEffectInstance(effect, EFFECT_TICKS, amplifier, true, true, true), mediador);
    }

    // Os presos no chão (parados) ficam onde estão
    private static void pullProjectile(Projectile projectile) {
        Vec3 velocity = projectile.getDeltaMovement();
        if (velocity.lengthSqr() < 1.0E-4) {
            return;
        }
        projectile.setDeltaMovement(velocity.x, velocity.y - PROJECTILE_PULL, velocity.z);
        projectile.hasImpulse = true;
    }

    private static void pullItem(ItemEntity item, Vec3 center) {
        Vec3 velocity = item.getDeltaMovement();
        double toX = center.x - item.getX();
        double toZ = center.z - item.getZ();
        double horizontal = Math.sqrt(toX * toX + toZ * toZ);
        double slideX = horizontal > 1.0 ? toX / horizontal * ITEM_SLIDE : 0.0;
        double slideZ = horizontal > 1.0 ? toZ / horizontal * ITEM_SLIDE : 0.0;
        double y = item.onGround() ? velocity.y : Math.max(velocity.y - ITEM_PULL, -MAX_FALL_SPEED);
        item.setDeltaMovement(velocity.x + slideX, y, velocity.z + slideZ);
        item.hasImpulse = true;
    }

    // O espaço do campo: pó roxo flutuando espalhado por todo ele (some na borda) e partículas de portal escorrendo
    // devagar para a singularidade; e a esfera de pó escuro no horizonte de eventos
    private static void visuals(ServerLevel level, Vec3 center, double radius, double horizon) {
        int clusters = (int) Math.ceil(radius * SPACE_CLUSTERS_PER_BLOCK);
        ParticleBatch batch = new ParticleBatch(level);
        for (int i = 0; i < clusters; i++) {
            Vec3 point = randomInField(level, center, radius, horizon);
            batch.add(SPACE_DUST, point.x, point.y, point.z, SPACE_CLUSTER_SIZE,
                    SPACE_CLUSTER_SPREAD, SPACE_CLUSTER_SPREAD, SPACE_CLUSTER_SPREAD, 0.0);
        }
        for (int i = 0; i < SPACE_STREAKS; i++) {
            // Com contagem 0, o "deslocamento" vira o lugar de onde a partícula de portal vem até o ponto dado: ela sai
            // de point e anda um pedaço do caminho até ele
            Vec3 point = randomInField(level, center, radius, horizon);
            Vec3 target = point.lerp(center, STREAK_PULL);
            Vec3 from = point.subtract(target);
            batch.add(ParticleTypes.PORTAL, target.x, target.y, target.z, 0, from.x, from.y, from.z, 1.0);
        }
        int points = (int) Math.ceil(6 + horizon * 3);
        for (int i = 0; i < points; i++) {
            Vec3 offset = new Vec3(level.random.nextGaussian(), level.random.nextGaussian(), level.random.nextGaussian())
                    .normalize().scale(horizon);
            batch.add(HORIZON_DUST, center.x + offset.x, center.y + offset.y, center.z + offset.z, 1,
                    0.0, 0.0, 0.0, 0.0);
        }
        batch.send();
    }

    // Um ponto ao acaso no campo, por igual em todo o volume, fora do horizonte (que tem a esfera escura dele)
    private static Vec3 randomInField(ServerLevel level, Vec3 center, double radius, double horizon) {
        Vec3 direction = new Vec3(level.random.nextGaussian(), level.random.nextGaussian(), level.random.nextGaussian())
                .normalize();
        double inner = horizon * horizon * horizon;
        double outer = radius * radius * radius;
        double distance = Math.cbrt(inner + level.random.nextDouble() * (outer - inner));
        return center.add(direction.scale(distance));
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        FIELDS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        FIELDS.clear();
    }
}
