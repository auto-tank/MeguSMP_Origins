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
//   megusmp_origins:imunidade/anulacao_magica, que é só pôr na lista de powers de uma origin
public final class ImunidadeRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(Registries.ATTRIBUTE, MeguSMPOrigins.MODID);

    public static final DeferredHolder<Attribute, Attribute> MAGIC_IMMUNITY = ATTRIBUTES.register(
            "magic_immunity",
            () -> new RangedAttribute("attribute.megusmp_origins.magic_immunity", 0.0, 0.0, 1.0).setSyncable(true)
    );

    private ImunidadeRegistry() {}

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        modBus.addListener(ImunidadeRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, MAGIC_IMMUNITY);
    }
}
