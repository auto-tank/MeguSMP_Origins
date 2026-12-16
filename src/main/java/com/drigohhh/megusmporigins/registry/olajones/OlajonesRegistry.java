package com.drigohhh.megusmporigins.registry.olajones;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// Registros do Olajones Ratão (o resto da origem é JSON do NeoOrigins; só o Raio Encolhedor tem Java)
public class OlajonesRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);

    // Marca da origem: o poder olajones/raio_encolhedor dá +1 com neoorigins:attribute_modifier
    public static final DeferredHolder<Attribute, Attribute> OLAJONES = ATTRIBUTES.register(
            "olajones",
            () -> new RangedAttribute("attribute.megusmp_origins.olajones", 0.0, 0.0, 1.0).setSyncable(true)
    );

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        modBus.addListener(OlajonesRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, OLAJONES);
    }
}
