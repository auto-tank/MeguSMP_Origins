package com.drigohhh.megusmporigins.registry.resenha;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.mojang.serialization.Codec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.EffectCure;
import net.neoforged.neoforge.common.EffectCures;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

// Registros do Doce Milagroso (data/megusmp_origins/powers/resenha/doce_milagroso.json)
public class MiracleCandyRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(BuiltInRegistries.MOB_EFFECT, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);

    // Marca de quem tem o Doce Milagroso. O power dá +1 com neoorigins:attribute_modifier. Sincronizado: o cliente
    // também sabe, para o tooltip e o aviso de recarga.
    public static final DeferredHolder<Attribute, Attribute> SWEET_TOOTH = ATTRIBUTES.register(
            "sweet_tooth",
            () -> new RangedAttribute("attribute.megusmp_origins.sweet_tooth", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // O efeito em si: enquanto ele dura, o Megalodon respira na terra (Megalodon.tickBreath). Ícone: o açúcar vanilla.
    // Leite não tira (só o totem, como o vanilla), para não perder os doces acumulados.
    public static final DeferredHolder<MobEffect, MobEffect> MIRACLE_CANDY = EFFECTS.register(
            "miracle_candy",
            () -> new MobEffect(MobEffectCategory.BENEFICIAL, 0xFF8FC8) {
                @Override
                public void fillEffectCures(Set<EffectCure> cures, MobEffectInstance effectInstance) {
                    cures.add(EffectCures.PROTECTED_BY_TOTEM);
                }
            }
    );

    // Doce → gameTime em que foi comido pela última vez: a recarga do item é do vanilla e some ao sair do jogo ou
    // morrer, então ela volta a partir daqui (ver MiracleCandy.restoreCooldowns). Mantido ao morrer.
    public static final Supplier<AttachmentType<Map<ResourceLocation, Long>>> SWEETS_EATEN = ATTACHMENTS.register(
            "sweets_eaten",
            () -> AttachmentType.<Map<ResourceLocation, Long>>builder(Map::of)
                    .serialize(Codec.unboundedMap(ResourceLocation.CODEC, Codec.LONG), eaten -> !eaten.isEmpty())
                    .copyOnDeath()
                    .build()
    );

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        EFFECTS.register(modBus);
        ATTACHMENTS.register(modBus);
        modBus.addListener(MiracleCandyRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, SWEET_TOOTH);
    }
}
