package com.drigohhh.megusmporigins.minhoca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.minhoca.MinhocaRegistry;
import com.drigohhh.megusmporigins.util.Modifiers;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.entity.living.LivingBreatheEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.List;
import java.util.Map;
import java.util.UUID;

// A forma Aquática.
// - Respira e minera normalmente dentro d'água. Fora dela só se rasteja (a pose e a velocidade de quem rasteja, WormPose).
// - Nadando correndo ela passa de um barco a remo (8 blocos/s): 9 blocos/s, +10% no nível 10 e mais 15% no nível 20. Levar
//   dano tira 30% dessa velocidade, que volta aos poucos em 6s.
// - Dentro d'água leva 10% menos dano (15% no nível 5). A partir do nível 10 a resistência continua por 10s depois de sair
//   da água, mesmo trocando de forma (tickAfterglow).
// - Nível 15: dentro d'água o nome some e os mobs só a percebem na metade da distância (CosmicForm.onVisibility).
// - Nível 20: sente estruturas (StructureSense) e vira barcos: subindo depressa por baixo de um barco com alguém dentro
//   (menos aliados), derruba todo mundo e passa 10s causando 25% mais dano e levando mais 15% menos.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class AquaticForm {
    private static final ResourceLocation SWIM_ID = MeguSMPOrigins.id("worm_swim");
    private static final ResourceLocation CRAWL_ID = MeguSMPOrigins.id("worm_crawl");
    private static final ResourceLocation MINING_ID = MeguSMPOrigins.id("worm_underwater_mining");

    // Somado à velocidade de nado (1 = nadar correndo a 3,9 blocos/s)
    private static final double SWIM_BONUS = 1.3;
    private static final double CRAWL_BONUS = 0.1;
    private static final double MINING_BONUS = 0.8;
    private static final double HURT_SLOW = 0.3;
    private static final int HURT_TICKS = 6 * 20;
    private static final int HURT_STEPS = 10;
    private static final int AFTERGLOW_TICKS = 10 * 20;
    private static final int CAPSIZE_TICKS = 10 * 20;
    private static final float CAPSIZE_DAMAGE = 1.25f;
    private static final float CAPSIZE_SHIELD = 0.85f;
    // Subindo a pelo menos isso por tick (2,4 blocos/s) conta como o salto por baixo do barco
    private static final double LEAP_SPEED = 0.12;

    private static final class State {
        long hurtAt = Long.MIN_VALUE / 2;
        long resistUntil;
        float resistance = 1.0f;
        long capsizedUntil;

    }

    private static final Map<UUID, State> STATES = PlayerMemory.untilLogout();

    private AquaticForm() {}

    private static State state(ServerPlayer player) {
        return STATES.computeIfAbsent(player.getUUID(), id -> new State());
    }

    private static boolean submerged(Player player) {
        return CosmicWorm.isForm(player, WormForm.AQUATIC) && player.isInWater();
    }

    static void tick(ServerPlayer player, int stage, long now) {
        State state = state(player);
        double swim = (1 + SWIM_BONUS) * (stage >= 4 ? 1.25 : stage >= 2 ? 1.1 : 1.0);
        long sinceHurt = now - state.hurtAt;
        if (sinceHurt < HURT_TICKS) {
            // Em degraus, para não mandar o atributo a cada tick
            double left = Math.ceil((double) (HURT_TICKS - sinceHurt) / HURT_TICKS * HURT_STEPS) / HURT_STEPS;
            swim *= 1 - HURT_SLOW * left;
        }
        Modifiers.set(player, NeoForgeMod.SWIM_SPEED, SWIM_ID, swim - 1, AttributeModifier.Operation.ADD_VALUE);
        Modifiers.set(player, Attributes.SNEAKING_SPEED, CRAWL_ID, CRAWL_BONUS, AttributeModifier.Operation.ADD_VALUE);
        Modifiers.set(player, Attributes.SUBMERGED_MINING_SPEED, MINING_ID, MINING_BONUS, AttributeModifier.Operation.ADD_VALUE);
        boolean inWater = player.isInWater();
        if (inWater) {
            state.resistance = stage >= 1 ? 0.85f : 0.9f;
            state.resistUntil = now + (stage >= 2 ? AFTERGLOW_TICKS : 1);
        }
        CosmicWorm.setNameless(player, stage >= 3 && inWater);
        // O movimento que o cliente dela mandou, e não a diferença de posição: um empurrão na água não é um salto
        if (stage >= 4 && inWater && player.getKnownMovement().y > LEAP_SPEED) {
            capsize(player, state, now);
        }
    }

    // O que continua depois de sair da água ou da forma: só a limpeza (o dano confere o prazo)
    static void tickAfterglow(ServerPlayer player, long now) {
        State state = STATES.get(player.getUUID());
        if (state != null && now >= state.resistUntil && now >= state.capsizedUntil
                && CosmicWorm.form(player) != WormForm.AQUATIC) {
            STATES.remove(player.getUUID());
        }
    }

    static void leave(ServerPlayer player) {
        Modifiers.remove(player, NeoForgeMod.SWIM_SPEED, SWIM_ID);
        Modifiers.remove(player, Attributes.SNEAKING_SPEED, CRAWL_ID);
        Modifiers.remove(player, Attributes.SUBMERGED_MINING_SPEED, MINING_ID);
    }

    static void sense(ServerPlayer player, int stage) {
        if (stage < 4) {
            WormInstinct.refuseLevel(player, 4);
            return;
        }
        StructureSense.sense(player, StructureSense.BASE_CHUNKS, MinhocaRegistry.AQUATIC_SENSE.get());
    }

    // ===== Virar barcos =====

    private static void capsize(ServerPlayer player, State state, long now) {
        AABB above = player.getBoundingBox().expandTowards(0, 1.2, 0).inflate(0.3, 0, 0.3);
        for (Boat boat : player.serverLevel().getEntitiesOfClass(Boat.class, above)) {
            List<Entity> riders = List.copyOf(boat.getPassengers());
            boolean foe = riders.stream().anyMatch(rider -> rider instanceof LivingEntity living
                    && MediadorAllies.isHarmableFoe(player, living));
            if (boat.getY() < player.getY() || !foe) {
                continue;
            }
            boat.ejectPassengers();
            ServerLevel level = player.serverLevel();
            boat.setDeltaMovement(boat.getDeltaMovement().add(0, 0.6, 0));
            boat.setYRot(boat.getYRot() + 140);
            boat.hurtMarked = true;
            for (Entity rider : riders) {
                Vec3 away = rider.position().subtract(player.position()).multiply(1, 0, 1);
                Vec3 push = away.lengthSqr() > 1.0E-4 ? away.normalize().scale(0.35) : Vec3.ZERO;
                rider.setDeltaMovement(push.x, 0.5, push.z);
                rider.hurtMarked = true;
            }
            level.playSound(null, boat.getX(), boat.getY(), boat.getZ(), SoundEvents.PLAYER_SPLASH_HIGH_SPEED,
                    SoundSource.PLAYERS, 1.2f, 0.8f);
            level.sendParticles(ParticleTypes.SPLASH, boat.getX(), boat.getY() + 0.4, boat.getZ(), 80, 0.9, 0.3, 0.9, 0.3);
            state.capsizedUntil = now + CAPSIZE_TICKS;
            player.displayClientMessage(Component.translatable("message.megusmp_origins.worm.capsized")
                    .withColor(WormForm.AQUATIC.color), true);
            return;
        }
    }

    // ===== Ar e dano =====

    // Nos dois lados, para as bolhas do cliente baterem com as do servidor
    @SubscribeEvent
    public static void onBreathe(LivingBreatheEvent event) {
        if (event.getEntity() instanceof Player player && submerged(player)) {
            event.setCanBreathe(true);
        }
    }

    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getSource().getEntity() instanceof ServerPlayer attacker && attacker != event.getEntity()) {
            State state = STATES.get(attacker.getUUID());
            if (state != null && attacker.level().getGameTime() < state.capsizedUntil) {
                event.setAmount(event.getAmount() * CAPSIZE_DAMAGE);
            }
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        State state = STATES.get(player.getUUID());
        if (state == null) {
            return;
        }
        long now = player.level().getGameTime();
        float factor = 1.0f;
        if (now < state.resistUntil) {
            factor *= state.resistance;
        }
        if (now < state.capsizedUntil) {
            factor *= CAPSIZE_SHIELD;
        }
        event.setAmount(event.getAmount() * factor);
    }

    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        if (event.getNewDamage() > 0 && event.getEntity() instanceof ServerPlayer player
                && CosmicWorm.isForm(player, WormForm.AQUATIC)) {
            state(player).hurtAt = player.level().getGameTime();
        }
    }
}
