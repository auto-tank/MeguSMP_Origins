package com.drigohhh.drismp.fragmentado;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.network.OverloadClockPayload;
import com.drigohhh.drismp.network.SkillKeyPayload;
import com.drigohhh.drismp.phantomfantasia.Poltergeist;
import com.drigohhh.drismp.registry.phantomfantasia.PhantomFantasiaRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Além do Limite (skill 2 do Fragmentado): o poder do NeoOrigins só roda /drismp_fragmentado_overload. Só num corpo de
// mob tomado pelo Poltergeist (na versão física ou na de mob). Cada aperto leva o corpo um nível acima do limite:
// - nível 1: Força I e Resistência I, e o corpo começa uma contagem de 30 minutos;
// - nível 2: Força II e Resistência II, e o que falta da contagem cai 75%;
// - nível 3: Força III e Resistência III, e a contagem cai para 1 minuto (se já faltava 1 minuto ou menos, cai pela
//   metade do que falta). Depois disso não sobe mais.
// A aparência não muda (no corpo de mob ele continua desenhado como o mob), e a fumaça do Wither sai do corpo enquanto
// durar. O tempo aparece no relógio acima da fome
// (OverloadClockHud). Quando a contagem zera, o corpo explode e vira pó: o mob morre de verdade (os drops caem) e ele
// volta à forma espectral. Sair do corpo antes disso (pela skill 1, saindo do jogo ou com o servidor desligando) também
// o reduz a pó: o corpo já está condenado.
@EventBusSubscriber(modid = DriSMP.MODID)
public final class Overload {
    public static final int MAX_LEVEL = 3;
    private static final int FIRST_TICKS = 30 * 60 * 20;
    private static final int LAST_STAGE_TICKS = 60 * 20;
    private static final int PARTICLE_INTERVAL_TICKS = 2;

    private static final class State {
        int level;
        int ticksLeft;
        // A duração com que o estágio atual começou (o relógio vai dela até zero)
        int stageTicks;
    }

    // Só no servidor
    private static final Map<UUID, State> ACTIVE = new HashMap<>();
    // Contagem de apertos de tecla de habilidade no último uso (ver WindUp): segurar a tecla não repete a habilidade
    private static final Map<UUID, Integer> LAST_PRESS = new HashMap<>();

    private Overload() {}

    public static boolean isActive(ServerPlayer player) {
        return ACTIVE.containsKey(player.getUUID());
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("drismp_fragmentado_overload")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void use(ServerPlayer player) {
        if (!SpectralForm.isFantasma(player) || !freshPress(player)) {
            return;
        }
        if (Poltergeist.body(player) != PhantomFantasiaRegistry.BODY_MOB) {
            player.displayClientMessage(Component.literal("Você precisa estar num corpo"), true);
            return;
        }
        State state = ACTIVE.get(player.getUUID());
        if (state == null) {
            state = new State();
            state.level = 1;
            state.ticksLeft = FIRST_TICKS;
            ACTIVE.put(player.getUUID(), state);
        } else if (state.level == 1) {
            state.level = 2;
            state.ticksLeft = Math.max(1, state.ticksLeft / 4);
        } else if (state.level == 2) {
            state.level = 3;
            state.ticksLeft = state.ticksLeft > LAST_STAGE_TICKS ? LAST_STAGE_TICKS : Math.max(1, state.ticksLeft / 2);
        } else {
            player.displayClientMessage(Component.literal("Seu corpo já está no limite"), true);
            return;
        }
        state.stageTicks = state.ticksLeft;
        applyEffects(player, state.level);
        syncClock(player, state);

        ServerLevel level = player.serverLevel();
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WITHER_AMBIENT,
                SoundSource.PLAYERS, 0.8f, 0.6f + 0.2f * state.level);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, player.getX(), player.getY() + player.getBbHeight() * 0.5,
                player.getZ(), 15 * state.level, 0.3, 0.5, 0.3, 0.02);
        player.displayClientMessage(Component.literal("Além do Limite " + roman(state.level) + "!")
                .withStyle(ChatFormatting.DARK_RED), true);
    }

    private static boolean freshPress(ServerPlayer player) {
        int presses = SkillKeyPayload.presses(player);
        Integer last = LAST_PRESS.put(player.getUUID(), presses);
        return last == null || presses > last;
    }

    private static String roman(int level) {
        return switch (level) {
            case 1 -> "I";
            case 2 -> "II";
            default -> "III";
        };
    }

    // ===== Efeitos =====

    // Sem fim marcado e sem as partículas próprias do efeito (a fumaça do Wither é nossa). Reaplicados a cada tick, então
    // nem o leite os tira enquanto a habilidade dura.
    private static void applyEffects(ServerPlayer player, int level) {
        ensure(player, MobEffects.DAMAGE_BOOST, level - 1);
        ensure(player, MobEffects.DAMAGE_RESISTANCE, level - 1);
    }

    private static void ensure(ServerPlayer player, Holder<MobEffect> effect, int amplifier) {
        MobEffectInstance current = player.getEffect(effect);
        if (current == null || current.getAmplifier() != amplifier || !current.isInfiniteDuration()) {
            player.removeEffect(effect);
            player.addEffect(new MobEffectInstance(effect, MobEffectInstance.INFINITE_DURATION, amplifier, true, false, true));
        }
    }

    private static void removeEffects(ServerPlayer player) {
        for (Holder<MobEffect> effect : List.of(MobEffects.DAMAGE_BOOST, MobEffects.DAMAGE_RESISTANCE)) {
            MobEffectInstance current = player.getEffect(effect);
            if (current != null && current.isInfiniteDuration()) {
                player.removeEffect(effect);
            }
        }
    }

    // ===== Contagem =====

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (UUID uuid : List.copyOf(ACTIVE.keySet())) {
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(uuid);
            State state = ACTIVE.get(uuid);
            if (player == null || state == null) {
                ACTIVE.remove(uuid);
                continue;
            }
            // Saiu do corpo por outro caminho (o corpo morreu, por exemplo): a habilidade acaba junto
            if (Poltergeist.body(player) != PhantomFantasiaRegistry.BODY_MOB || player.isDeadOrDying()) {
                end(player);
                continue;
            }
            applyEffects(player, state.level);
            if (player.tickCount % PARTICLE_INTERVAL_TICKS == 0) {
                witherSmoke(player, state.level);
            }
            state.ticksLeft--;
            if (state.ticksLeft <= 0) {
                crumble(player);
            }
        }
    }

    // A fumaça escura do Wither saindo do corpo, mais densa a cada nível
    private static void witherSmoke(ServerPlayer player, int level) {
        ServerLevel serverLevel = player.serverLevel();
        double y = player.getY() + player.getBbHeight() * 0.5;
        int color = 0xFF000000 | MobEffects.WITHER.value().getColor();
        serverLevel.sendParticles(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, color),
                player.getX(), y, player.getZ(), level + 1, 0.3, 0.5, 0.3, 1.0);
        serverLevel.sendParticles(ParticleTypes.SMOKE, player.getX(), y, player.getZ(), level, 0.25, 0.4, 0.25, 0.01);
    }

    // O tempo acabou: o corpo explode (só o efeito, sem dano e sem quebrar blocos) e vira pó
    private static void crumble(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, player.getX(), player.getY() + 1.0, player.getZ(), 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.ASH, player.getX(), player.getY() + 1.0, player.getZ(), 60, 0.5, 0.8, 0.5, 0.05);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.PLAYERS, 4.0f, 0.7f);
        // leaveMob chama crumbleSource e end por conta própria
        Poltergeist.leaveBody(player);
        player.displayClientMessage(Component.literal("Seu corpo virou pó! Você voltou a ser um espírito")
                .withStyle(ChatFormatting.GRAY), true);
    }

    // Do que o mob morre quando o corpo vira pó (Poltergeist.leaveMob usa isto em qualquer saída com a habilidade ativa)
    public static DamageSource crumbleSource(ServerPlayer player) {
        return player.damageSources().wither();
    }

    // Acaba com a habilidade: os efeitos saem e o relógio some
    public static void end(ServerPlayer player) {
        if (ACTIVE.remove(player.getUUID()) == null) {
            return;
        }
        removeEffects(player);
        OverloadClockPayload.send(player, 0, 0, 0);
    }

    private static void syncClock(ServerPlayer player, State state) {
        long now = player.level().getGameTime();
        OverloadClockPayload.send(player, now + state.ticksLeft, state.stageTicks, state.level);
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_PRESS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        ACTIVE.clear();
        LAST_PRESS.clear();
    }
}
