package com.drigohhh.megusmporigins.registry.combat;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// Registros do In-Combat e do combat log (não é uma origem: vale para todos os jogadores)
public class CombatRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);

    // 1 = em combate (ver InCombat): modificador temporário e sincronizado, que o cliente usa para mostrar o letreiro
    public static final DeferredHolder<Attribute, Attribute> IN_COMBAT = ATTRIBUTES.register(
            "in_combat",
            () -> new RangedAttribute("attribute.megusmp_origins.in_combat", 0.0, 0.0, 1.0).setSyncable(true)
    );

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        modBus.addListener(CombatRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, IN_COMBAT);
    }
}
