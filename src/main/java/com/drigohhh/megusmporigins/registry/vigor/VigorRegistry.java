package com.drigohhh.megusmporigins.registry.vigor;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// Cura natural que acompanha a vida máxima (vigor/ProportionalRegen), para qualquer origin com muita vida:
// - o atributo megusmp_origins:proportional_regen, 1 = liga. Vem do power oculto megusmp_origins:vigor/cura_proporcional
public final class VigorRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(Registries.ATTRIBUTE, MeguSMPOrigins.MODID);

    public static final DeferredHolder<Attribute, Attribute> PROPORTIONAL_REGEN = ATTRIBUTES.register(
            "proportional_regen",
            () -> new RangedAttribute("attribute.megusmp_origins.proportional_regen", 0.0, 0.0, 1.0)
    );

    private VigorRegistry() {}

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        modBus.addListener(VigorRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, PROPORTIONAL_REGEN);
    }
}
