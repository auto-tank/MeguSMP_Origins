package com.drigohhh.megusmporigins.registry.windweaver;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.mojang.serialization.Codec;
import net.minecraft.core.registries.BuiltInRegistries;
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

// Registros do Windweaver (a Haunted Sibilant Breeze se registra sozinha via @EventBusSubscriber)
public class WindweaverRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);

    // Marca da origem: o poder windweaver/haunted_sibilant_breeze dá +1 com neoorigins:attribute_modifier (o relógio da
    // skill só aparece para quem tem)
    public static final DeferredHolder<Attribute, Attribute> WINDWEAVER = ATTRIBUTES.register(
            "windweaver",
            () -> new RangedAttribute("attribute.megusmp_origins.windweaver", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // gameTime do último uso da Haunted Sibilant Breeze (a recarga de 30s é do MeguSMP Origins). Salvo com o jogador e mantido ao
    // morrer.
    public static final Supplier<AttachmentType<Long>> BREEZE_USED = ATTACHMENTS.register(
            "haunted_breeze_used",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, used -> used != 0L).copyOnDeath().build()
    );

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        ATTACHMENTS.register(modBus);
        modBus.addListener(WindweaverRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, WINDWEAVER);
    }
}
