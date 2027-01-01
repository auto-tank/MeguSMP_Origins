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

// Registros do Intérprete dos Ventos (Ascensão, Intermédio e Queda; no Evoluído, Intervenção e We all float down here)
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

    // Marca da Intervenção (a passiva do Evoluído): o power megusmp_origins:interprete_dos_ventos/intervencao dá +1
    public static final DeferredHolder<Attribute, Attribute> WIND_INTERVENTION = ATTRIBUTES.register(
            "wind_intervention",
            () -> new RangedAttribute("attribute.megusmp_origins.wind_intervention", 0.0, 0.0, 1.0)
    );

    // gameTime em que a barreira da Intervenção subiu (a barreira e a recarga contam daí). Mantido ao morrer.
    public static final Supplier<AttachmentType<Long>> INTERVENTION_USED = ATTACHMENTS.register(
            "wind_intervention_used",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, used -> used != 0L).copyOnDeath().build()
    );

    // gameTime do último uso do We all float down here. Mantido ao morrer.
    public static final Supplier<AttachmentType<Long>> FLOAT_DOWN_USED = ATTACHMENTS.register(
            "float_down_used",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, used -> used != 0L).copyOnDeath().build()
    );

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        ATTACHMENTS.register(modBus);
        modBus.addListener(InterpreteRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, WIND_INTERPRETER);
        event.add(EntityType.PLAYER, WIND_INTERVENTION);
    }
}
