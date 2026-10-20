package com.drigohhh.drismp.tecelao;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.registry.tecelao.TecelaoRegistry;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingEvent;

// Presença Escorregadia (passiva): os mobs enxergam o Tecelão de metade da distância de sempre.
// A outra metade da passiva (agachar sem perder velocidade) é só JSON: o power soma 0,7 ao atributo vanilla
// player.sneaking_speed, levando-o ao máximo (1,0 = velocidade normal). Agachado no chão, o vanilla já não toca passos.
@EventBusSubscriber(modid = DriSMP.MODID)
public final class SlipperyPresence {
    // Multiplica a "visibilidade" que os mobs usam para achar alvos: o alcance de detecção cai na mesma proporção
    // (e se soma às reduções do vanilla, como agachar e a Invisibilidade da Sombra do Trapaceiro)
    public static final double MOB_VISIBILITY = 0.5;

    private SlipperyPresence() {}

    public static boolean has(Player player) {
        return player.getAttributeValue(TecelaoRegistry.SLIPPERY_PRESENCE) > 0;
    }

    // Roda em toda checagem de alvo de todo mob, então testa primeiro o que é mais barato
    @SubscribeEvent
    public static void onVisibility(LivingEvent.LivingVisibilityEvent event) {
        if (event.getEntity() instanceof Player player && event.getLookingEntity() instanceof Mob && has(player)) {
            event.modifyVisibility(MOB_VISIBILITY);
        }
    }
}
