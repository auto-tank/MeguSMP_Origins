package com.drigohhh.megusmporigins.registry.interprete;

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

// Registros do Intérprete dos Ventos (Ascensão, Intermédio e Queda)
public class InterpreteRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);

    // Marca da origem: a passiva Ascensão dá +1 com neoorigins:attribute_modifier. Sincronizado porque o gasto de ar do
    // voo é calculado também no cliente (ver WindFlight), para as bolhas não piscarem.
    public static final DeferredHolder<Attribute, Attribute> WIND_INTERPRETER = ATTRIBUTES.register(
            "wind_interpreter",
            () -> new RangedAttribute("attribute.megusmp_origins.wind_interpreter", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // gameTime do último uso da Queda (a wind charge nos pés), para a recarga de 2 min continuar certa depois de sair do
    // jogo. Mantido ao morrer.
    public static final Supplier<AttachmentType<Long>> CUSHION_USED = ATTACHMENTS.register(
            "wind_cushion_used",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, used -> used != 0L).copyOnDeath().build()
    );

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        ATTACHMENTS.register(modBus);
        modBus.addListener(InterpreteRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, WIND_INTERPRETER);
    }
}
