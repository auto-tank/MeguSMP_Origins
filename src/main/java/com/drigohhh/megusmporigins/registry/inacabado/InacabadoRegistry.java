package com.drigohhh.megusmporigins.registry.inacabado;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.mojang.serialization.Codec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.EffectCure;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.Set;
import java.util.function.Supplier;

public class InacabadoRegistry {
    public static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(BuiltInRegistries.MOB_EFFECT, MeguSMPOrigins.MODID);
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);

    // Fora do Rascunho: marca quem está fora (os powers prevent_entity_render do NeoOrigins escondem quem tem o
    // efeito) e dá +60% de velocidade. Só o OutOfDraft tira: leite e totem não curam.
    public static final DeferredHolder<MobEffect, MobEffect> OUT_OF_DRAFT = EFFECTS.register(
            "out_of_draft",
            () -> new MobEffect(MobEffectCategory.NEUTRAL, 0xBFBFBF) {
                @Override
                public void fillEffectCures(Set<EffectCure> cures, MobEffectInstance effectInstance) {
                }
            }.addAttributeModifier(Attributes.MOVEMENT_SPEED,
                    ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "effect.out_of_draft"),
                    0.6, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL)
    );

    // Marca da origem: o poder escondido inacabado/marca dá +1 com neoorigins:attribute_modifier (os relógios das skills
    // só aparecem para quem tem)
    public static final DeferredHolder<Attribute, Attribute> INACABADO = ATTRIBUTES.register(
            "inacabado",
            () -> new RangedAttribute("attribute.megusmp_origins.inacabado", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // Marca do Inacabado Evoluído (inacabado/evoluido): o Coração do Paradoxo e as marcas do Fora do Rascunho
    public static final DeferredHolder<Attribute, Attribute> INACABADO_EVOLVED = ATTRIBUTES.register(
            "inacabado_evolved",
            () -> new RangedAttribute("attribute.megusmp_origins.inacabado_evolved", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // gameTime do último Traço de Retorno (a recarga de 30s é do MeguSMP Origins, ReturnTrace). Salvo com o jogador e mantido ao
    // morrer.
    public static final Supplier<AttachmentType<Long>> RETURN_TRACE_USED = ATTACHMENTS.register(
            "return_trace_used",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, used -> used != 0L).copyOnDeath().build()
    );

    // gameTime do último Coração do Paradoxo (a recarga de 150s, ParadoxHeart). Salvo com o jogador e mantido ao morrer.
    public static final Supplier<AttachmentType<Long>> PARADOX_HEART_USED = ATTACHMENTS.register(
            "paradox_heart_used",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, used -> used != 0L).copyOnDeath().build()
    );

    public static void register(IEventBus modBus) {
        EFFECTS.register(modBus);
        ATTRIBUTES.register(modBus);
        ATTACHMENTS.register(modBus);
        modBus.addListener(InacabadoRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, INACABADO);
        event.add(EntityType.PLAYER, INACABADO_EVOLVED);
    }
}
