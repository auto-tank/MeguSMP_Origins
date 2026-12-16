package com.drigohhh.megusmporigins.util;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

// Os efeitos de voltar "como com um Totem da Imortalidade", mas com a cura forte: 1 de vida, Regeneração IV até a vida
// encher (meio coração a cada 6 ticks: de 1 coração ao máximo em uns 6s) em vez da Regeneração II de 45s do totem
// vanilla, lenta demais para quem volta com meio coração; Absorção II por 5s e Resistência ao Fogo por 40s. Se ele levar
// dano no meio, a regeneração continua curando até encher (teto de 60s). As partículas e o som ficam com quem chama.
// Usado pelo revive do Pinóquio (ClockworkBody) e pela Repatriação (Partícula de Deus).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class ReviveHealing {
    private static final int REGEN_AMPLIFIER = 3;
    // Teto de segurança: a regeneração some antes, assim que a vida enche
    private static final int REGEN_MAX_TICKS = 60 * 20;
    private static final int ABSORPTION_TICKS = 5 * 20;
    private static final int FIRE_RESISTANCE_TICKS = 40 * 20;

    // Revividos ainda enchendo a vida com a regeneração do revive (só no servidor)
    private static final Set<UUID> HEALING_UP = new HashSet<>();

    private ReviveHealing() {}

    public static void apply(ServerPlayer player) {
        player.setHealth(1.0f);
        applyEffects(player);
    }

    // Só os efeitos, sem mexer na vida (o Cordeiro de Deus dos Anjos: o golpe entra, mas deixa no mínimo 1 de vida)
    public static void applyEffects(ServerPlayer player) {
        player.removeAllEffects();
        player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, REGEN_MAX_TICKS, REGEN_AMPLIFIER));
        HEALING_UP.add(player.getUUID());
        player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, ABSORPTION_TICKS, 1));
        player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, FIRE_RESISTANCE_TICKS, 0));
    }

    // A regeneração do revive dura até a vida encher; se outra regeneração tomar o lugar dela, para de acompanhar
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !HEALING_UP.contains(player.getUUID())) {
            return;
        }
        MobEffectInstance regen = player.getEffect(MobEffects.REGENERATION);
        if (regen == null || regen.getAmplifier() != REGEN_AMPLIFIER) {
            HEALING_UP.remove(player.getUUID());
        } else if (player.getHealth() >= player.getMaxHealth()) {
            player.removeEffect(MobEffects.REGENERATION);
            HEALING_UP.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        HEALING_UP.remove(event.getEntity().getUUID());
    }
}
