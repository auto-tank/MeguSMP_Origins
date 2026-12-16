package com.drigohhh.megusmporigins.registry.oraculo;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.item.oraculo.CaduceusHatchetItem;
import com.drigohhh.megusmporigins.item.oraculo.CaduceusItem;
import com.drigohhh.megusmporigins.item.oraculo.CaduceusRapierItem;
import com.drigohhh.megusmporigins.item.oraculo.CaduceusScytheItem;
import com.drigohhh.megusmporigins.item.oraculo.CaduceusShieldItem;
import com.drigohhh.megusmporigins.oraculo.BleedingEffect;
import com.drigohhh.megusmporigins.oraculo.CaduceusWeapon;
import com.mojang.serialization.Codec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.Map;
import java.util.function.Supplier;

// Registros do Oráculo do Indicador (Shin: a barra dourada, o estado e o cansaço; Caduceus: o cabo e as quatro armas;
// Execução: os stacks e o Sangramento)
public class OraculoRegistry {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MeguSMPOrigins.MODID);
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);
    public static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(BuiltInRegistries.MOB_EFFECT, MeguSMPOrigins.MODID);

    // Marca da origem: o poder escondido oraculo_do_indicador/marca dá +1 com neoorigins:attribute_modifier
    // (sincronizada: o cliente também sabe, para a barra)
    public static final DeferredHolder<Attribute, Attribute> ORACULO = ATTRIBUTES.register(
            "oraculo_do_indicador",
            () -> new RangedAttribute("attribute.megusmp_origins.oraculo_do_indicador", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // ===== Shin =====

    // A barra do Shin, de 0 a 100 (ver Shin). O valor base é a barra: fica salvo com o jogador e chega ao cliente pela
    // sincronização de atributos. Zera ao morrer (Shin.onClone)
    public static final DeferredHolder<Attribute, Attribute> SHIN = ATTRIBUTES.register(
            "shin",
            () -> new RangedAttribute("attribute.megusmp_origins.shin", 0.0, 0.0, 100.0).setSyncable(true)
    );

    // Em que estado o Shin está, no valor base (salvo com o jogador, para sair e voltar não desligar o Shin):
    // 0 = desligado, 1 = ligado, 2 = cansado (o minuto em que a barra não enche)
    public static final DeferredHolder<Attribute, Attribute> SHIN_STATE = ATTRIBUTES.register(
            "shin_state",
            () -> new RangedAttribute("attribute.megusmp_origins.shin_state", 0.0, 0.0, 2.0).setSyncable(true)
    );

    // gameTime do último golpe dado ou recebido (a queda da barra desligada pausa por 5s a partir dele)
    public static final Supplier<AttachmentType<Long>> SHIN_LAST_HIT = ATTACHMENTS.register(
            "shin_last_hit",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, hit -> hit != 0L).build()
    );

    // Há quantos ticks o Shin está ligado (o consumo acelera com ele). Conta ticks jogados, e não o gameTime, para
    // sair do jogo com ele ligado não fazer a barra despencar na volta
    public static final Supplier<AttachmentType<Integer>> SHIN_ACTIVE_TICKS = ATTACHMENTS.register(
            "shin_active_ticks",
            () -> AttachmentType.builder(() -> 0).serialize(Codec.INT, ticks -> ticks != 0).build()
    );

    // Dano dado e recebido (em pontos de vida) desde que o Shin ligou: decide o nível dele (Shin.tier)
    public static final Supplier<AttachmentType<Double>> SHIN_DAMAGE_TRADED = ATTACHMENTS.register(
            "shin_damage_taken",
            () -> AttachmentType.builder(() -> 0.0).serialize(Codec.DOUBLE, damage -> damage != 0.0).build()
    );

    // gameTime em que o cansaço do Shin acaba (o minuto sem encher a barra). Mantido ao morrer
    public static final Supplier<AttachmentType<Long>> SHIN_TIRED_END = ATTACHMENTS.register(
            "shin_tired_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, end -> end != 0L).copyOnDeath().build()
    );

    // ===== Caduceus =====

    // O cabo dourado (ver Caduceus) e as quatro armas em que ele se molda
    public static final DeferredItem<Item> CADUCEUS = ITEMS.register("caduceus",
            () -> new CaduceusItem(new Item.Properties()));
    public static final DeferredItem<Item> CADUCEUS_SHIELD = ITEMS.register(CaduceusWeapon.SHIELD.id,
            () -> new CaduceusShieldItem(new Item.Properties()));
    public static final DeferredItem<Item> CADUCEUS_HATCHET = ITEMS.register(CaduceusWeapon.HATCHET.id,
            () -> new CaduceusHatchetItem(new Item.Properties()));
    public static final DeferredItem<Item> CADUCEUS_RAPIER = ITEMS.register(CaduceusWeapon.RAPIER.id,
            () -> new CaduceusRapierItem(new Item.Properties()));
    public static final DeferredItem<Item> CADUCEUS_SCYTHE = ITEMS.register(CaduceusWeapon.SCYTHE.id,
            () -> new CaduceusScytheItem(new Item.Properties()));

    // gameTime da última troca de arma (a recarga de 5s conta a partir dela). Mantido ao morrer
    public static final Supplier<AttachmentType<Long>> CADUCEUS_SWAP_USED = ATTACHMENTS.register(
            "caduceus_swap_used",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, used -> used != 0L).copyOnDeath().build()
    );

    // gameTime da última vez que a arma causou dano (ou foi trocada): 1 minuto sem isso e ela volta a ser o Caduceus
    public static final Supplier<AttachmentType<Long>> CADUCEUS_LAST_USE = ATTACHMENTS.register(
            "caduceus_last_use",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, used -> used != 0L).build()
    );

    // As armas do Caduceus como ficaram na bigorna ou na pedra de amolar (encantamentos, custo da próxima bigorna e nome),
    // pelo id de cada uma; as que nunca passaram por lá não estão aqui. Mantido ao morrer
    public static final Supplier<AttachmentType<Map<String, ItemStack>>> CADUCEUS_UPGRADED = ATTACHMENTS.register(
            "caduceus_upgraded",
            () -> AttachmentType.<Map<String, ItemStack>>builder(() -> Map.of())
                    .serialize(Codec.unboundedMap(Codec.STRING, ItemStack.CODEC), weapons -> !weapons.isEmpty())
                    .copyOnDeath()
                    .build()
    );

    // ===== Execução =====

    // Os stacks da Execução, de 0 a 5 (ver Execution), no valor base: o cliente desenha os pontinhos embaixo da mira
    // com eles. Zeram ao morrer (Execution.onClone)
    public static final DeferredHolder<Attribute, Attribute> EXECUTION = ATTRIBUTES.register(
            "execution",
            () -> new RangedAttribute("attribute.megusmp_origins.execution", 0.0, 0.0, 5.0).setSyncable(true)
    );

    // gameTime do último golpe que contou para a Execução (10s sem acertar e os stacks zeram)
    public static final Supplier<AttachmentType<Long>> EXECUTION_LAST_HIT = ATTACHMENTS.register(
            "execution_last_hit",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, hit -> hit != 0L).build()
    );

    // Sangramento: 2 de dano por segundo, atravessando a armadura (ver BleedingEffect)
    public static final DeferredHolder<MobEffect, MobEffect> BLEEDING = EFFECTS.register("bleeding", BleedingEffect::new);

    public static final ResourceKey<DamageType> BLEEDING_DAMAGE =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "bleeding"));

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        ATTRIBUTES.register(modBus);
        ATTACHMENTS.register(modBus);
        EFFECTS.register(modBus);
        modBus.addListener(OraculoRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, ORACULO);
        event.add(EntityType.PLAYER, SHIN);
        event.add(EntityType.PLAYER, SHIN_STATE);
        event.add(EntityType.PLAYER, EXECUTION);
    }
}
