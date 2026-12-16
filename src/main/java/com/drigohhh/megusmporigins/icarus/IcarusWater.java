package com.drigohhh.megusmporigins.icarus;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.icarus.IcarusRegistry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

// A água foi seu único erro de cálculo: decide quando a Réplica de Ícarus está molhada e marca isso com o efeito
// escondido megusmp_origins:wet, que o power do NeoOrigins (persistent_effect com neoorigins:has_effect) troca por Lentidão III
// e Veneno I.
// Por que não o neoorigins:in_rain: ele só olha o bloco dos pés, e o Minecraft diz que não chove dentro de um bloco
// que barra movimento. Em cima de dirt path, terra arada, lajes, degraus, baús, placas de pressão, placas, portões
// abertos etc. os pés ficam dentro desse bloco e a chuva "sumia"; ele também ignora quem está montado. Aqui vale a
// mesma regra do vanilla (Entity.isInWaterOrRain): na água, ou chuva nos pés OU na altura da cabeça. Montado também
// conta; neve não (isRainingAt só aceita bioma com chuva, não com neve).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class IcarusWater {
    // Renovado antes de acabar enquanto estiver molhado (sem mandar pacote todo tick); ao secar, é tirado na hora
    private static final int WET_TICKS = 40;
    private static final int RENEW_BELOW_TICKS = 20;

    private IcarusWater() {}

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        // A marca das asas (power asas_de_metal) diz quem é a Réplica
        boolean replica = player.getAttributeValue(IcarusRegistry.METAL_WINGS) >= 1;
        if (replica && !player.isSpectator() && player.isInWaterOrRain()) {
            MobEffectInstance current = player.getEffect(IcarusRegistry.WET);
            if (current == null || current.getDuration() < RENEW_BELOW_TICKS) {
                player.addEffect(new MobEffectInstance(IcarusRegistry.WET, WET_TICKS, 0, false, false, false));
            }
        } else if (player.hasEffect(IcarusRegistry.WET)) {
            player.removeEffect(IcarusRegistry.WET);
        }
    }
}
