package com.drigohhh.megusmporigins.registry.imunidade;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// Imunidades que servem a qualquer origin (imunidade/MagicImmunity):
// - o atributo megusmp_origins:magic_immunity, 1 = anula o dano mágico das spells. Vem do power
//   megusmp_origins:imunidade/anulacao_magica, que é só pôr na lista de powers de uma origin;
// - o atributo megusmp_origins:magic_resistance, a fração do dano mágico das spells que é cortada (todas as origins: 30%);
// - o atributo megusmp_origins:magic_assimilation, 1 = o dano mágico das spells vira absorção (imunidade/MagicAssimilation)
public final class ImunidadeRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(Registries.ATTRIBUTE, MeguSMPOrigins.MODID);

    public static final DeferredHolder<Attribute, Attribute> MAGIC_IMMUNITY = ATTRIBUTES.register(
            "magic_immunity",
            () -> new RangedAttribute("attribute.megusmp_origins.magic_immunity", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // Quanto do dano mágico das spells é cortado (0.3 = 30%). Vem do power oculto megusmp_origins:imunidade/resistencia_magica,
    // que está em todas as origins (o nerf base das magias); somado se uma origin der mais
    public static final DeferredHolder<Attribute, Attribute> MAGIC_RESISTANCE = ATTRIBUTES.register(
            "magic_resistance",
            () -> new RangedAttribute("attribute.megusmp_origins.magic_resistance", 0.0, 0.0, 1.0)
    );

    // 1 = Assimilação de Magias (power megusmp_origins:aversao_e_zelo/assimilacao_de_magias, o Aversão e Zelo Evoluído): o dano
    // mágico das spells (já com o corte da magic_resistance) é anulado e vira absorção até sair de combate
    // (imunidade/MagicAssimilation)
    public static final DeferredHolder<Attribute, Attribute> MAGIC_ASSIMILATION = ATTRIBUTES.register(
            "magic_assimilation",
            () -> new RangedAttribute("attribute.megusmp_origins.magic_assimilation", 0.0, 0.0, 1.0)
    );

    private ImunidadeRegistry() {}

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        modBus.addListener(ImunidadeRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, MAGIC_IMMUNITY);
        event.add(EntityType.PLAYER, MAGIC_RESISTANCE);
        event.add(EntityType.PLAYER, MAGIC_ASSIMILATION);
    }
}
