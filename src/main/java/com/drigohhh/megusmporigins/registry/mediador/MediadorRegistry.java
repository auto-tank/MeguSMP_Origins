package com.drigohhh.megusmporigins.registry.mediador;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.mojang.serialization.Codec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageType;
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

// Registros do Mediador Fundamental (Medidor de Criticalidade de Higgs, Graviton, Fóton e Glúon)
public class MediadorRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);
    public static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(BuiltInRegistries.MOB_EFFECT, MeguSMPOrigins.MODID);

    // Marca da origem: a passiva Medidor de Criticalidade de Higgs dá +1 com neoorigins:attribute_modifier
    // (sincronizada: o cliente também sabe, para a barra)
    public static final DeferredHolder<Attribute, Attribute> MEDIADOR = ATTRIBUTES.register(
            "mediador_fundamental",
            () -> new RangedAttribute("attribute.megusmp_origins.mediador_fundamental", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // A barra de massa virtual, de 0 a 100 (ver HiggsMeter). O valor base é a barra: fica salvo com o jogador e chega
    // ao cliente pela sincronização de atributos. Zera ao morrer (HiggsMeter.onClone)
    public static final DeferredHolder<Attribute, Attribute> HIGGS = ATTRIBUTES.register(
            "higgs",
            () -> new RangedAttribute("attribute.megusmp_origins.higgs", 0.0, 0.0, 100.0).setSyncable(true)
    );

    // Em que estado a barra está, no valor base (salvo com o jogador, para sair e voltar não acabar com a
    // criticalidade): 0 = normal, 1 = criticalidade, 2 = estabilizando (a barra caindo até 0, sem encher)
    public static final DeferredHolder<Attribute, Attribute> HIGGS_STATE = ATTRIBUTES.register(
            "higgs_state",
            () -> new RangedAttribute("attribute.megusmp_origins.higgs_state", 0.0, 0.0, 2.0).setSyncable(true)
    );

    // gameTime da última vez que a barra encheu (para os 14s sem encher)
    public static final Supplier<AttachmentType<Long>> HIGGS_LAST_GAIN = ATTACHMENTS.register(
            "higgs_last_gain",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).build()
    );

    // O Fóton em andamento (ver Photon), como modificador temporário: todos os clientes sabem, para não desenhar o
    // jogador, e o dele, para fazer a investida
    public static final DeferredHolder<Attribute, Attribute> PHOTON = ATTRIBUTES.register(
            "photon",
            () -> new RangedAttribute("attribute.megusmp_origins.photon", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // Surdo: marca interna, escondida (sem ícone, partículas nem linha no inventário), de 1s depois do Fóton. O
    // cliente dele corta todos os sons enquanto ela durar (PhotonClient)
    public static final DeferredHolder<MobEffect, MobEffect> DEAFENED = EFFECTS.register(
            "deafened",
            () -> new MobEffect(MobEffectCategory.HARMFUL, 0xF2F2F2) {}
    );

    // Puxado pelo Graviton: marca interna, escondida, que o servidor renova em quem está no campo (ver Graviton). O
    // nível é a proximidade (0 na borda, Graviton.PULL_LEVELS no horizonte); o cliente do jogador faz o puxão com ela
    // (GravitonClient)
    public static final DeferredHolder<MobEffect, MobEffect> GRAVITON_PULL = EFFECTS.register(
            "graviton_pull",
            () -> new MobEffect(MobEffectCategory.HARMFUL, 0x5B2A8C) {}
    );

    // gameTime em que as recargas do Fóton e do Glúon terminam (salvo com o jogador e mantido ao morrer)
    public static final Supplier<AttachmentType<Long>> PHOTON_COOLDOWN_END = ATTACHMENTS.register(
            "photon_cooldown_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).copyOnDeath().build()
    );
    public static final Supplier<AttachmentType<Long>> GLUON_COOLDOWN_END = ATTACHMENTS.register(
            "gluon_cooldown_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).copyOnDeath().build()
    );

    // A implosão do Glúon; a da criticalidade ignora a armadura (está em minecraft:bypasses_armor)
    public static final ResourceKey<DamageType> GLUON =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "gluon"));
    public static final ResourceKey<DamageType> GLUON_CRITICAL =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "gluon_critical"));

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        ATTACHMENTS.register(modBus);
        EFFECTS.register(modBus);
        modBus.addListener(MediadorRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, MEDIADOR);
        event.add(EntityType.PLAYER, HIGGS);
        event.add(EntityType.PLAYER, HIGGS_STATE);
        event.add(EntityType.PLAYER, PHOTON);
    }
}
