package com.drigohhh.megusmporigins.phantomfantasia;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.network.InsanityPayload;
import com.drigohhh.megusmporigins.registry.phantomfantasia.PhantomFantasiaRegistry;
import com.drigohhh.megusmporigins.util.Modifiers;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Third Eye Tango (passiva do Phantom Fantasia, só dele, e só na forma fantasmagórica: num corpo, de jogador ou de mob,
// ela fica desligada): olhar nos olhos de outro jogador (a cabeça, como o Enderman faz com quem olha para ele, só que
// aqui é o Phantom quem olha) enche a Insanidade do jogador encarado (Insanity: 1,5s até 25%, mais 2,5s até 50%, mais
// 3,5s até 75% e mais 5s até 100%; sem encarada, desce com 1/4 da velocidade). Nada disso causa dano.
// Quem está sendo encarado vê a barra abaixo da mira e sofre os efeitos do estágio em que está:
// - 25%: alucina o Phantom passando pela tela na vertical a cada 10s (só no cliente, ThirdEyeTangoClient);
// - 50%: ao chegar, Cegueira III por 1s e 0,5s parado (os vermes por baixo da pele; o stun no máximo 1 vez a cada
//   30s); daí em diante ouve sons que não existem;
// - 75%: também alucina vários Phantoms passando da esquerda para a direita, sem parar, ouve risadas e fica com
//   Náusea II;
// - 100%: ao chegar, 1s parado (no máximo 1 vez a cada 30s); tudo piora: as verticais a cada 4s, mais sons, mais horizontais e Náusea III.
//   Enquanto a barra estiver cheia, também Fraqueza II, que dura mais 2s depois que a barra baixa dos 100%.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class ThirdEyeTango {
    // Até onde ele "olha nos olhos" (o Enderman vai até 64)
    private static final double RANGE = 32.0;
    // A mesma folga do Enderman: mais apertada quanto mais longe
    private static final double LOOK_TOLERANCE = 0.025;
    private static final int SYNC_INTERVAL_TICKS = 4;

    private static final int BLINDNESS_TICKS = 20;
    private static final int NAUSEA_TICKS = 100;
    private static final int NAUSEA_RENEW_TICKS = 60;
    // Fraqueza II na barra cheia: curta e renovada; quando ela baixa, fica exatamente mais WEAKNESS_TICKS
    private static final int WEAKNESS_TICKS = 40;
    private static final int WEAKNESS_RENEW_TICKS = 20;
    private static final int WEAKNESS_AMPLIFIER = 1;
    // Parado ao chegar aos 50% e aos 100%
    private static final int STUN_TICKS = 10;
    private static final int STUN_MAX_TICKS = 20;
    // Cada um desses dois stuns vale no máximo 1 vez a cada 30s: entrar e sair do estágio não prende o alvo num stun
    // atrás do outro
    private static final int STUN_COOLDOWN_TICKS = 30 * 20;

    private static final ResourceLocation STUN_SPEED_ID = MeguSMPOrigins.id("insanity_stun_speed");
    private static final ResourceLocation STUN_JUMP_ID = MeguSMPOrigins.id("insanity_stun_jump");

    private static final class State {
        float value;
        int stage;
        // O último Phantom que o encarou (a aparência dele nas alucinações)
        @Nullable UUID starer;
        long stunUntil;
        float lastSent = -1;
        // Esteve com a barra cheia (com a Fraqueza II) desde a última vez que ela baixou
        boolean weakened;
    }

    // Só no servidor: quem está com alguma insanidade
    private static final Map<UUID, State> STATES = new HashMap<>();
    // A partir de quando o stun dos 50% ([0]) e o dos 100% ([1]) podem acontecer de novo, em gameTime. Fica fora do
    // State, que some quando a barra zera: zerar e subir de novo não pode furar a recarga.
    private static final Map<UUID, long[]> STUN_COOLDOWNS = new HashMap<>();

    private ThirdEyeTango() {}

    private static long[] cooldowns(ServerPlayer player) {
        return STUN_COOLDOWNS.computeIfAbsent(player.getUUID(), id -> new long[2]);
    }

    // Só o Phantom Fantasia na forma fantasmagórica: num corpo (Poltergeist ou a disputa espiritual), a passiva desliga
    private static boolean canStare(ServerPlayer player) {
        return player.getAttributeValue(PhantomFantasiaRegistry.THIRD_EYE) > 0 && player.isAlive()
                && !player.isSpectator() && GhostlyComposition.isGhost(player);
    }

    // Quem pode enlouquecer: um jogador vivo, no sobrevivência ou no aventura
    private static boolean canBeStared(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && !player.isCreative();
    }

    // Como o Enderman.isLookingAtMe, ao contrário: o olhar do Phantom passa pelos olhos do alvo, com linha de visão
    private static boolean isLookingIntoEyes(ServerPlayer starer, ServerPlayer target) {
        Vec3 view = starer.getViewVector(1.0f).normalize();
        Vec3 toEyes = target.getEyePosition().subtract(starer.getEyePosition());
        double distance = toEyes.length();
        if (distance > RANGE || distance < 1.0e-4) {
            return false;
        }
        double dot = view.dot(toEyes.scale(1.0 / distance));
        return dot > 1.0 - LOOK_TOLERANCE / distance && starer.hasLineOfSight(target);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        // Quem está sendo encarado neste tick, e por quem
        Map<UUID, UUID> staredBy = new HashMap<>();
        for (ServerPlayer starer : server.getPlayerList().getPlayers()) {
            if (!canStare(starer)) {
                continue;
            }
            for (ServerPlayer target : starer.serverLevel().players()) {
                if (target != starer && canBeStared(target) && isLookingIntoEyes(starer, target)
                        && !MediadorAllies.isAlly(starer, target)) {
                    staredBy.put(target.getUUID(), starer.getUUID());
                }
            }
        }
        if (staredBy.isEmpty() && STATES.isEmpty()) {
            return;
        }

        Set<UUID> involved = new HashSet<>(STATES.keySet());
        involved.addAll(staredBy.keySet());
        for (UUID uuid : involved) {
            ServerPlayer player = server.getPlayerList().getPlayer(uuid);
            if (player == null) {
                STATES.remove(uuid);
                continue;
            }
            State state = STATES.computeIfAbsent(uuid, id -> new State());
            UUID starer = staredBy.get(uuid);
            if (starer != null) {
                state.value = Math.min(Insanity.MAX, state.value + Insanity.GAIN_PER_TICK);
                state.starer = starer;
            } else {
                state.value = Math.max(0, state.value - Insanity.DECAY_PER_TICK);
            }
            tick(player, state);
            if (state.value <= 0) {
                clear(player);
                STATES.remove(uuid);
            }
        }
    }

    private static void tick(ServerPlayer player, State state) {
        long now = player.level().getGameTime();
        int stage = Insanity.stage(state.value);
        if (stage > state.stage) {
            if (stage >= 2 && state.stage < 2) {
                // Chegou aos 50%: a Cegueira avisa e os vermes por baixo da pele o fazem parar
                player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, BLINDNESS_TICKS, 2, false, false, false));
                if (now >= cooldowns(player)[0]) {
                    stun(player, state, now, STUN_TICKS);
                    cooldowns(player)[0] = now + STUN_COOLDOWN_TICKS;
                }
            }
            if (stage >= 4 && now >= cooldowns(player)[1]) {
                stun(player, state, now, STUN_MAX_TICKS);
                cooldowns(player)[1] = now + STUN_COOLDOWN_TICKS;
            }
        }
        state.stage = stage;

        if (stage >= 4) {
            state.weakened = true;
            MobEffectInstance weakness = player.getEffect(MobEffects.WEAKNESS);
            if (weakness == null || (weakness.getAmplifier() == WEAKNESS_AMPLIFIER && weakness.getDuration() < WEAKNESS_RENEW_TICKS)) {
                player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, WEAKNESS_TICKS, WEAKNESS_AMPLIFIER, false, false, true));
            }
        } else if (state.weakened) {
            // A barra começou a baixar: a Fraqueza II fica mais WEAKNESS_TICKS (2s) a partir daqui e some sozinha
            state.weakened = false;
            player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, WEAKNESS_TICKS, WEAKNESS_AMPLIFIER, false, false, true));
        }

        if (stage >= 3) {
            int amplifier = stage >= 4 ? 2 : 1;
            MobEffectInstance nausea = player.getEffect(MobEffects.CONFUSION);
            if (nausea == null || nausea.getAmplifier() != amplifier || nausea.getDuration() < NAUSEA_RENEW_TICKS) {
                player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, NAUSEA_TICKS, amplifier, false, false, true));
            }
        }

        if (state.stunUntil != 0 && now >= state.stunUntil) {
            unstun(player);
            state.stunUntil = 0;
        }

        if (now % SYNC_INTERVAL_TICKS == 0 && state.value != state.lastSent) {
            state.lastSent = state.value;
            InsanityPayload.send(player, state.value, state.starer);
        }
    }

    // Parado por um instante (sem dano), coçando os vermes que só ele sente
    private static void stun(ServerPlayer player, State state, long now, int ticks) {
        player.playNotifySound(SoundEvents.SILVERFISH_AMBIENT, SoundSource.PLAYERS, 1.0f, 0.7f);
        Modifiers.set(player, Attributes.MOVEMENT_SPEED, STUN_SPEED_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        Modifiers.set(player, Attributes.JUMP_STRENGTH, STUN_JUMP_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        state.stunUntil = Math.max(state.stunUntil, now + ticks);
    }

    private static void unstun(ServerPlayer player) {
        Modifiers.remove(player, Attributes.MOVEMENT_SPEED, STUN_SPEED_ID);
        Modifiers.remove(player, Attributes.JUMP_STRENGTH, STUN_JUMP_ID);
    }

    // Só a Fraqueza II que veio daqui (a curta, renovada): uma de outra fonte, mais forte ou mais longa, fica
    private static void removeWeakness(ServerPlayer player) {
        MobEffectInstance weakness = player.getEffect(MobEffects.WEAKNESS);
        if (weakness != null && weakness.getAmplifier() == WEAKNESS_AMPLIFIER && weakness.getDuration() <= WEAKNESS_TICKS) {
            player.removeEffect(MobEffects.WEAKNESS);
        }
    }

    // A insanidade zerou (ou ele morreu): sem stun, sem Fraqueza e sem barra. A Náusea que sobrou acaba sozinha.
    private static void clear(ServerPlayer player) {
        unstun(player);
        removeWeakness(player);
        InsanityPayload.send(player, 0, null);
    }

    // Morrer limpa a cabeça
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (event.isWasDeath() && event.getEntity() instanceof ServerPlayer player && STATES.remove(player.getUUID()) != null) {
            clear(player);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && STATES.remove(player.getUUID()) != null) {
            unstun(player);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (UUID uuid : List.copyOf(STATES.keySet())) {
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(uuid);
            if (player != null) {
                unstun(player);
            }
        }
        STATES.clear();
        // São do relógio do mundo: num jogo sozinho, o mundo seguinte começa com o relógio do zero
        STUN_COOLDOWNS.clear();
    }
}
