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
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class MagicImmunity {
    public static final TagKey<DamageType> MAGIC_DAMAGE = TagKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "dano_magico"));

    private MagicImmunity() {}

    public static boolean isImmune(Player player) {
        return player.getAttributeValue(ImunidadeRegistry.MAGIC_IMMUNITY) > 0.5;
    }

    // LOWEST: depois de qualquer outro ajuste no dano que chega
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof Player player && event.getSource().is(MAGIC_DAMAGE) && isImmune(player)) {
            event.setAmount(0.0f);
        }
    }
}
