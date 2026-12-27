package com.drigohhh.megusmporigins.imunidade;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.imunidade.ImunidadeRegistry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

// Anulação Mágica (power megusmp_origins:imunidade/anulacao_magica): quem tem o atributo magic_immunity não perde vida
// para o dano mágico das spells (a tag megusmp_origins:dano_magico: Iron's Spellbooks e os addons do modpack).
// O golpe ainda acontece, como o da forma de coração do Pinóquio: pisca vermelho, faz o som, empurra e dá os frames de
// invencibilidade, mas o dano vira 0. Zerado já na entrada (e não no LivingDamageEvent), então também não gasta
// absorção nem durabilidade da armadura. Os efeitos que a spell aplica à parte (lentidão, fogo, congelamento...) não
// são dano e continuam valendo.
// Resistência mágica (power oculto megusmp_origins:imunidade/resistencia_magica, em todas as origins): o nerf base das
// magias. Corta a fração do atributo magic_resistance (50%) do mesmo dano. Quem tem a Anulação não precisa dela.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class MagicImmunity {
    public static final TagKey<DamageType> MAGIC_DAMAGE = TagKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "dano_magico"));

    private MagicImmunity() {}

    public static boolean isImmune(Player player) {
        return player.getAttributeValue(ImunidadeRegistry.MAGIC_IMMUNITY) > 0.5;
    }

    // Fração do dano mágico das spells que o jogador corta (0 a 1)
    public static double resistance(Player player) {
        return Math.min(1.0, Math.max(0.0, player.getAttributeValue(ImunidadeRegistry.MAGIC_RESISTANCE)));
    }

    // LOWEST: depois de qualquer outro ajuste no dano que chega
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof Player player) || !event.getSource().is(MAGIC_DAMAGE)) {
            return;
        }
        if (isImmune(player)) {
            event.setAmount(0.0f);
            return;
        }
        double resistance = resistance(player);
        if (resistance > 0.0) {
            event.setAmount((float) (event.getAmount() * (1.0 - resistance)));
        }
        // Assimilação de Magias: o que sobrou depois do corte vira absorção (MagicAssimilation)
        MagicAssimilation.absorb(event, player);
    }
}
