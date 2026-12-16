package com.drigohhh.megusmporigins.registry.icarus;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.mojang.serialization.Codec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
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

// Registros da Réplica de Ícarus
public class IcarusRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);

    // Asas de metal: 1 = tem as asas (dobradas), dado pelo power megusmp_origins:replica_icarus/asas_de_metal; 2 = abertas, com
    // o Alcançar os céus? ativo (modificador temporário, não fica salvo). Por ser sincronizado, todos os clientes sabem
    // como desenhar as asas de cada jogador, sem pacote próprio.
    public static final DeferredHolder<Attribute, Attribute> METAL_WINGS = ATTRIBUTES.register(
            "metal_wings",
            () -> new RangedAttribute("attribute.megusmp_origins.metal_wings", 0.0, 0.0, 2.0).setSyncable(true)
    );

    public static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(BuiltInRegistries.MOB_EFFECT, MeguSMPOrigins.MODID);

    // Molhado: marca interna, escondida (sem ícone, partículas nem linha no inventário), que o MeguSMP Origins põe na Réplica
    // enquanto ela está na água ou na chuva (IcarusWater). O power A água foi seu único erro de cálculo usa
    // neoorigins:has_effect nela no lugar do neoorigins:in_rain, que falha em vários blocos (ver IcarusWater).
    public static final DeferredHolder<MobEffect, MobEffect> WET = EFFECTS.register(
            "wet",
            () -> new MobEffect(MobEffectCategory.NEUTRAL, 0x3F76E4) {}
    );

    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);

    // Os relógios das skills (SkillClocks), salvos com o jogador para a recarga e o relógio continuarem certos depois de
    // sair do jogo. A recarga das duas é do MeguSMP Origins (cooldown_ticks 0 no JSON):
    // - gameTime do último uso do Alcançar os céus? e do O conhecimento é o seu sol. Mantidos ao morrer;
    public static final Supplier<AttachmentType<Long>> FLIGHT_USED = ATTACHMENTS.register(
            "icarus_flight_used",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, used -> used != 0L).copyOnDeath().build()
    );
    public static final Supplier<AttachmentType<Long>> KNOWLEDGE_USED = ATTACHMENTS.register(
            "icarus_knowledge_used",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, used -> used != 0L).copyOnDeath().build()
    );
    // - gameTime em que a Cegueira do O conhecimento é o seu sol acaba. Morrer a apaga, junto com o efeito.
    public static final Supplier<AttachmentType<Long>> KNOWLEDGE_PRICE_END = ATTACHMENTS.register(
            "icarus_knowledge_price_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, end -> end != 0L).build()
    );

    // O bater de asas (IcarusFlap): gameTime em que as 3 cargas estarão cheias (0 ou já passado = cheias). Mantido ao
    // morrer.
    public static final Supplier<AttachmentType<Long>> FLAPS_FULL_AT = ATTACHMENTS.register(
            "icarus_flaps_full_at",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, end -> end != 0L).copyOnDeath().build()
    );

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        EFFECTS.register(modBus);
        ATTACHMENTS.register(modBus);
        modBus.addListener(IcarusRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, METAL_WINGS);
    }
}
