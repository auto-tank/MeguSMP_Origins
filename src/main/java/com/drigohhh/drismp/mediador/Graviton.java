package com.drigohhh.drismp.mediador;

import com.drigohhh.drismp.DriSMP;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.DustParticleOptions;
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
import net.minecraft.world.level.levelgen.Heightmap;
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
// - no campo, Lentidão de I na borda a III perto do horizonte; dentro do horizonte, Lentidão IV, Fraqueza II, Fadiga
//   de Mineração II e Fome II;
// - quem está no ar é puxado com força para o chão (com o dano de queda normal) e quem plana de Elytra cai;
// - os projéteis caem antes de chegar e os itens no ar caem e escorregam até ele.
// Todos veem um anel sutil no chão na borda do campo e uma esfera de pó roxo-escuro no horizonte, e ouvem o zumbido
// do Beacon, grave, a cada 4s.
@EventBusSubscriber(modid = DriSMP.MODID)
public final class Graviton {
    private static final double RADIUS = 12.0;
    private static final double STILL_RADIUS = 24.0;
    private static final double HORIZON = 2.0;
    private static final double STILL_HORIZON = 4.0;
    // Parado = andou menos que isso na horizontal no tick
    private static final double STILL_MOVE = 0.01;
    private static final int STILL_TICKS = 20;
    private static final int GROW_TICKS = 3 * 20;

    // Os efeitos são renovados de 5 em 5 ticks e duram 10: quem sai do campo os perde logo
    private static final int EFFECT_INTERVAL = 5;
    private static final int EFFECT_TICKS = 10;

    private static final double PULL = 0.3;
    private static final double MAX_FALL_SPEED = 3.0;
    private static final double PROJECTILE_PULL = 0.2;
    private static final double ITEM_PULL = 0.1;
    private static final double ITEM_SLIDE = 0.04;

    private static final int HUM_INTERVAL = 80;
    private static final int RING_INTERVAL = 2;
    private static final DustParticleOptions RING_DUST = new DustParticleOptions(new Vector3f(0.42f, 0.23f, 0.62f), 0.8f);
    private static final DustParticleOptions HORIZON_DUST = new DustParticleOptions(new Vector3f(0.16f, 0.06f, 0.27f), 0.6f);
    // O anel acompanha o chão, desde que ele não esteja muito acima ou abaixo de onde o Mediador está
    private static final int RING_GROUND_RANGE = 4;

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

    // Onde cada jogador estava no tick atual e no anterior (o movimento dele chega do cliente entre os ticks)
    private record Seen(long tick, Vec3 pos, Vec3 previous) {}

    // Só no servidor: o campo de cada Mediador em criticalidade e as posições dos jogadores
    private static final Map<UUID, Field> FIELDS = new HashMap<>();
    private static final Map<UUID, Seen> SEEN = new HashMap<>();

    private Graviton() {}

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        see(player, now);
        if (!HiggsMeter.isCritical(player) || player.isSpectator() || player.isDeadOrDying()) {
            FIELDS.remove(player.getUUID());
            return;
        }
        Field field = FIELDS.computeIfAbsent(player.getUUID(), id -> new Field(player.position(), now));

        Vec3 pos = player.position();
        double dx = pos.x - field.last.x;
        double dz = pos.z - field.last.z;
        field.last = pos;
        field.still = dx * dx + dz * dz < STILL_MOVE * STILL_MOVE ? field.still + 1 : 0;
        field.growth = Mth.clamp(field.growth + (field.still >= STILL_TICKS ? 1.0 : -1.0) / GROW_TICKS, 0.0, 1.0);
        double radius = Mth.lerp(field.growth, RADIUS, STILL_RADIUS);
        double horizon = Mth.lerp(field.growth, HORIZON, STILL_HORIZON);

        Vec3 center = pos.add(0.0, player.getBbHeight() / 2, 0.0);
        boolean effectTick = now % EFFECT_INTERVAL == 0;
        for (Entity entity : level.getEntities(player, new AABB(center, center).inflate(radius),
                entity -> entity.isAlive() && !entity.isSpectator())) {
            double distance = entity.getBoundingBox().getCenter().distanceTo(center);
            if (distance > radius || MediadorAllies.isAlly(player, entity)) {
                continue;
            }
            if (entity instanceof LivingEntity living) {
                affect(player, living, distance, radius, horizon, effectTick, now);
            } else if (entity instanceof Projectile projectile) {
                pullProjectile(projectile);
            } else if (entity instanceof ItemEntity item) {
                pullItem(item, center);
            }
        }

        visuals(level, player, center, radius, horizon, now);
        if (now >= field.humAt) {
            level.playSound(null, center.x, center.y, center.z, SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, 1.2f, 0.6f);
            field.humAt = now + HUM_INTERVAL;
        }
    }

    private static void see(ServerPlayer player, long now) {
        Seen seen = SEEN.get(player.getUUID());
        if (seen == null || seen.tick() != now) {
            SEEN.put(player.getUUID(), new Seen(now, player.position(), seen == null ? player.position() : seen.pos()));
        }
    }

    // O quanto o jogador andou do tick anterior para este (vale antes ou depois do tick dele)
    private static Vec3 movedLastTick(ServerPlayer player, long now) {
        Seen seen = SEEN.get(player.getUUID());
        if (seen == null) {
            return Vec3.ZERO;
        }
        return player.position().subtract(seen.tick() == now ? seen.previous() : seen.pos());
    }

    private static void affect(ServerPlayer mediador, LivingEntity living, double distance, double radius, double horizon,
                               boolean effectTick, long now) {
        if (living instanceof EnderDragon || (living instanceof Player player && player.isCreative())) {
            return;
        }
        if (effectTick) {
            if (distance <= horizon) {
                effect(mediador, living, MobEffects.MOVEMENT_SLOWDOWN, 3);
                effect(mediador, living, MobEffects.WEAKNESS, 1);
                effect(mediador, living, MobEffects.DIG_SLOWDOWN, 1);
                effect(mediador, living, MobEffects.HUNGER, 1);
            } else {
                // 0 na borda do campo, 1 encostando no horizonte
                double closeness = (radius - distance) / (radius - horizon);
                effect(mediador, living, MobEffects.MOVEMENT_SLOWDOWN, closeness < 1.0 / 3 ? 0 : closeness < 2.0 / 3 ? 1 : 2);
            }
        }
        if (living.onGround() || living.isInWater() || living.isInLava() || living.isPassenger()) {
            return;
        }
        if (living instanceof ServerPlayer player) {
            // O movimento do jogador vem do cliente: a velocidade de verdade é o quanto ele andou no último tick
            if (player.isFallFlying()) {
                player.stopFallFlying();
            }
            Vec3 moved = movedLastTick(player, now);
            player.setDeltaMovement(moved.x, Math.max(Math.min(moved.y, 0.0) - PULL, -MAX_FALL_SPEED), moved.z);
        } else {
            Vec3 velocity = living.getDeltaMovement();
            living.setDeltaMovement(velocity.x, Math.max(velocity.y - PULL, -MAX_FALL_SPEED), velocity.z);
        }
        living.hurtMarked = true;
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

    // O anel no chão na borda do campo e a esfera de pó escuro no horizonte de eventos
    private static void visuals(ServerLevel level, ServerPlayer player, Vec3 center, double radius, double horizon, long now) {
        if (now % RING_INTERVAL == 0) {
            int points = (int) Math.ceil(radius * 1.2);
            for (int i = 0; i < points; i++) {
                double angle = level.random.nextDouble() * Math.PI * 2;
                double x = center.x + Math.cos(angle) * radius;
                double z = center.z + Math.sin(angle) * radius;
                int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z));
                double y = Math.abs(ground - player.getY()) <= RING_GROUND_RANGE ? ground : player.getY();
                level.sendParticles(RING_DUST, x, y + 0.1, z, 1, 0.0, 0.0, 0.0, 0.0);
            }
        }
        int points = (int) Math.ceil(6 + horizon * 3);
        for (int i = 0; i < points; i++) {
            Vec3 offset = new Vec3(level.random.nextGaussian(), level.random.nextGaussian(), level.random.nextGaussian())
                    .normalize().scale(horizon);
            level.sendParticles(HORIZON_DUST, center.x + offset.x, center.y + offset.y, center.z + offset.z, 1,
                    0.0, 0.0, 0.0, 0.0);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        FIELDS.remove(event.getEntity().getUUID());
        SEEN.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        FIELDS.clear();
        SEEN.clear();
    }
}
