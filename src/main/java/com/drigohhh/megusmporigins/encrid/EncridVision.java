package com.drigohhh.megusmporigins.encrid;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// A Visão Noturna da Encrid, que vem de duas fontes: a Ecolocalização Sísmica (5s) e a noite fora de caverna dos Olhos
// de Quartzo. Enquanto alguma das duas vale ela fica ligada, e só sai quando a última acaba: assim o fim do pulso não
// apaga a visão da noite (nem o contrário). Mesmo jeito do Senhor das Profundezas do Dwemer:
// - o efeito tem 15s e é renovado, então nunca chega aos últimos 10s, em que a Visão Noturna pisca;
// - ao sair, tira só o efeito daqui (escondido e de até 15s), não o de uma poção.
// Os mesmos renew/removeOurs servem para a Fraqueza I e a Fadiga de Mineração I do sol e a Velocidade I da noite
// (QuartzEyes), para a Pressa I da caverna (DepthsChild) e para a Visão Noturna do Caçador (Mercenário).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class EncridVision {
    public enum Source { ECHO, NIGHT }

    static final int EFFECT_TICKS = 20 * 15;

    // Só no servidor: de onde vem a visão de cada jogador agora
    private static final Map<UUID, EnumSet<Source>> SOURCES = new HashMap<>();

    private EncridVision() {}

    public static void grant(ServerPlayer player, Source source) {
        SOURCES.computeIfAbsent(player.getUUID(), id -> EnumSet.noneOf(Source.class)).add(source);
        renew(player, MobEffects.NIGHT_VISION);
    }

    public static void release(ServerPlayer player, Source source) {
        EnumSet<Source> sources = SOURCES.get(player.getUUID());
        if (sources == null || !sources.remove(source)) {
            return;
        }
        if (sources.isEmpty()) {
            SOURCES.remove(player.getUUID());
            removeOurs(player, MobEffects.NIGHT_VISION);
        }
    }

    // Põe (ou renova) o efeito escondido de 15s. Um mais forte ou mais longo (de poção ou de beacon) fica como está.
    public static void renew(ServerPlayer player, Holder<MobEffect> effect) {
        MobEffectInstance current = player.getEffect(effect);
        if (current == null || (current.getAmplifier() == 0 && !current.isInfiniteDuration()
                && current.getDuration() <= EFFECT_TICKS)) {
            player.addEffect(new MobEffectInstance(effect, EFFECT_TICKS, 0, false, false, true));
        }
    }

    // Tira só o que veio daqui: sem partículas, nível I e de até 15s
    public static void removeOurs(ServerPlayer player, Holder<MobEffect> effect) {
        MobEffectInstance current = player.getEffect(effect);
        if (current != null && current.getAmplifier() == 0 && !current.isInfiniteDuration() && !current.isVisible()
                && current.getDuration() <= EFFECT_TICKS) {
            player.removeEffect(effect);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        SOURCES.remove(event.getEntity().getUUID());
    }
}
