package com.drigohhh.megusmporigins.minhoca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.interprete.WindFlight;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.entity.player.PlayerFlyableFallEvent;

import java.util.Map;
import java.util.UUID;

// O voo da Minhoca Cósmica: o vanilla (dois toques no espaço, ou a tecla do Instinto), liberado pelo atributo
// neoforge:creative_flight, como o da Composição Fantasmagórica.
// - COSMIC: até 15s, no máximo 8 blocos acima do chão; a recarga de 30s começa quando ele pousa ou o tempo acaba;
// - WEAK (Espacial longe do domínio): até 3s, no máximo 5 blocos; recarga de 10s;
// - FREE (Espacial no domínio ou na tempestade): livre, sem tempo nem altura.
// O limite de altura e o voo sem corrida ficam no cliente (client/WormMotion). Ao cair de um voo ele leva o dano de queda
// normal: o atributo de voo não protege (onFlyableFall).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class WormFlight {
    public enum Mode {
        NONE(0, 0, 0), COSMIC(15 * 20, 30 * 20, 8), WEAK(3 * 20, 10 * 20, 5), FREE(0, 0, 0);

        public final int ticks;
        public final int cooldown;
        public final double height;

        Mode(int ticks, int cooldown, double height) {
            this.ticks = ticks;
            this.cooldown = cooldown;
            this.height = height;
        }
    }

    private static final ResourceLocation FLIGHT_ID = MeguSMPOrigins.id("worm_flight");
    // A queda refeita passa de novo pelo Player.causeFallDamage: isso evita que ela chame a si mesma
    private static boolean refalling;

    private static final class Flight {
        Mode mode = Mode.NONE;
        int usedTicks;
        long cooldownUntil;
        int cooldownTicks;
        boolean wasFlying;
    }

    // A recarga continua para quem sai e volta
    private static final Map<UUID, Flight> FLIGHTS = PlayerMemory.untilServerStops();

    private WormFlight() {}

    // O voo que a forma dá agora (vale nos dois lados)
    public static Mode mode(Player player) {
        if (!CosmicWorm.isWorm(player)) {
            return Mode.NONE;
        }
        return switch (CosmicWorm.form(player)) {
            case COSMIC -> Mode.COSMIC;
            case SPATIAL -> CosmicWorm.power(player) >= 1 ? Mode.FREE : Mode.WEAK;
            default -> Mode.NONE;
        };
    }

    private static Flight flight(ServerPlayer player) {
        return FLIGHTS.computeIfAbsent(player.getUUID(), id -> new Flight());
    }

    static void tick(ServerPlayer player, long now) {
        // No criativo, quem manda no voo é o modo de jogo
        if (player.isCreative() || player.isSpectator()) {
            return;
        }
        Mode mode = mode(player);
        Flight flight = flight(player);
        if (flight.mode != mode) {
            // Mudou de forma ou saiu do domínio: o voo de antes acaba na hora, e o novo começa do zero
            boolean fell = flight.wasFlying && mode != Mode.FREE;
            flight.mode = mode;
            flight.usedTicks = 0;
            if (fell) {
                end(player, flight, now);
                return;
            }
        }
        Abilities abilities = player.getAbilities();
        if (abilities.flying) {
            flight.wasFlying = true;
            if (mode != Mode.FREE && ++flight.usedTicks >= mode.ticks) {
                end(player, flight, now);
                return;
            }
        } else if (flight.wasFlying) {
            end(player, flight, now);
            return;
        }
        // No domínio, a recarga do voo curto não conta
        setMayFly(player, mode == Mode.FREE || now >= flight.cooldownUntil);
    }

    private static void end(ServerPlayer player, Flight flight, long now) {
        flight.usedTicks = 0;
        flight.wasFlying = false;
        if (flight.mode.cooldown > 0) {
            flight.cooldownUntil = now + flight.mode.cooldown;
            flight.cooldownTicks = flight.mode.cooldown;
        }
        setMayFly(player, flight.mode == Mode.FREE);
    }

    static void leave(ServerPlayer player) {
        Flight flight = flight(player);
        if (flight.wasFlying) {
            end(player, flight, player.level().getGameTime());
        }
        flight.mode = Mode.NONE;
        if (!player.isCreative() && !player.isSpectator()) {
            setMayFly(player, false);
        }
    }

    // A tecla do Instinto: sai do chão voando, ou para de voar
    static void toggle(ServerPlayer player) {
        if (player.isCreative()) {
            return;
        }
        Abilities abilities = player.getAbilities();
        if (abilities.flying) {
            abilities.flying = false;
            player.onUpdateAbilities();
            return;
        }
        Flight flight = flight(player);
        long left = flight.cooldownUntil - player.level().getGameTime();
        if (left > 0 || !player.mayFly()) {
            player.displayClientMessage(Component.translatable("message.megusmp_origins.worm.flight_cooldown",
                    Math.max(1, (left + 19) / 20)).withStyle(ChatFormatting.GRAY), true);
            return;
        }
        // O vanilla desliga o voo de quem está no chão: um empurrãozinho para cima antes
        if (player.onGround()) {
            Vec3 motion = player.getDeltaMovement();
            player.setDeltaMovement(motion.x, 0.5, motion.z);
            player.hurtMarked = true;
        }
        abilities.flying = true;
        player.onUpdateAbilities();
    }

    private static void setMayFly(ServerPlayer player, boolean mayFly) {
        AttributeInstance attribute = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        if (attribute == null) {
            return;
        }
        boolean has = attribute.getModifier(FLIGHT_ID) != null;
        if (mayFly && !has) {
            attribute.addTransientModifier(new AttributeModifier(FLIGHT_ID, 1.0, AttributeModifier.Operation.ADD_VALUE));
        } else if (!mayFly && has) {
            attribute.removeModifier(FLIGHT_ID);
        }
        Abilities abilities = player.getAbilities();
        if (!mayFly && abilities.flying && !player.mayFly()) {
            abilities.flying = false;
            player.onUpdateAbilities();
        }
    }

    static void clear(ServerPlayer player) {
        flight(player).cooldownUntil = 0L;
    }

    // O NeoForge tira o dano de queda de quem pode voar: a queda é refeita sem o nosso voo (se outro mod também dá voo,
    // ela continua sem dano), como na Ascensão do Intérprete dos Ventos
    @SubscribeEvent
    public static void onFlyableFall(PlayerFlyableFallEvent event) {
        if (refalling || !(event.getEntity() instanceof ServerPlayer player) || player.getAbilities().mayfly) {
            return;
        }
        AttributeInstance attribute = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        AttributeModifier ours = attribute == null ? null : attribute.getModifier(FLIGHT_ID);
        if (ours == null) {
            return;
        }
        attribute.removeModifier(FLIGHT_ID);
        try {
            if (!player.mayFly()) {
                refalling = true;
                WindFlight.fall(player, event.getDistance());
            }
        } finally {
            refalling = false;
            attribute.addTransientModifier(ours);
        }
    }

    // O relógio: o tempo de voo que resta e depois a recarga. O voo livre não mostra nada
    public static void syncClock(ServerPlayer player) {
        Flight flight = flight(player);
        long now = player.level().getGameTime();
        Mode mode = mode(player);
        boolean timed = mode == Mode.COSMIC || mode == Mode.WEAK;
        long activeEnd = timed && flight.usedTicks > 0 ? now + mode.ticks - flight.usedTicks : 0L;
        SkillClocks.sync(player, SkillClock.WORM_FLIGHT, timed, activeEnd, mode.ticks, 0L, 0, flight.cooldownUntil,
                flight.cooldownTicks);
    }
}
