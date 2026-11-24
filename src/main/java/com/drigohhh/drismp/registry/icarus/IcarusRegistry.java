package com.drigohhh.drismp.registry.icarus;

import com.drigohhh.drismp.DriSMP;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// Registros da Réplica de Ícarus
public class IcarusRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, DriSMP.MODID);

    // Asas de metal: 1 = tem as asas (dobradas), dado pelo power drismp:replica_icarus/asas_de_metal; 2 = abertas, com
    // o Alcançar os céus? ativo (modificador temporário, não fica salvo). Por ser sincronizado, todos os clientes sabem
    // como desenhar as asas de cada jogador, sem pacote próprio.
    public static final DeferredHolder<Attribute, Attribute> METAL_WINGS = ATTRIBUTES.register(
            "metal_wings",
            () -> new RangedAttribute("attribute.drismp.metal_wings", 0.0, 0.0, 2.0).setSyncable(true)
    );

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        modBus.addListener(IcarusRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, METAL_WINGS);
    }
}
