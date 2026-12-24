package com.drigohhh.megusmporigins.registry.ygvar;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.mojang.serialization.Codec;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

// O espaço do Cristal de Ygvar (ygvar/YgvarSlot):
// - o atributo megusmp_origins:ygvar_slot, que liga o espaço; vem do power oculto megusmp_origins:ygvar/espaco_do_cristal,
//   que está em todas as origins (então só quem tem origin tem o espaço). Sincronizado: o cliente desenha o espaço por ele;
// - quantos cristais estão no espaço (salvo com o jogador; na morte cai no chão ou no corpo do Corpse, ver YgvarSlot).
public final class YgvarRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(Registries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);

    public static final DeferredHolder<Attribute, Attribute> YGVAR_SLOT = ATTRIBUTES.register(
            "ygvar_slot",
            () -> new RangedAttribute("attribute.megusmp_origins.ygvar_slot", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // Sem copyOnDeath: na morte o YgvarSlot derruba os cristais (ou copia, com keepInventory)
    public static final Supplier<AttachmentType<Integer>> SLOT_COUNT = ATTACHMENTS.register(
            "ygvar_slot_count",
            () -> AttachmentType.builder(() -> 0).serialize(Codec.INT).build()
    );

    private YgvarRegistry() {}

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        ATTACHMENTS.register(modBus);
        modBus.addListener(YgvarRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, YGVAR_SLOT);
    }
}
