package com.drigohhh.megusmporigins.registry.particula;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.particula.RepatriationBodyEntity;
import com.drigohhh.megusmporigins.item.particula.AlcatraoItem;
import com.drigohhh.megusmporigins.particula.AlcatraoData;
import com.drigohhh.megusmporigins.particula.TarCoat;
import com.mojang.serialization.Codec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.food.Foods;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

// Registros da Partícula de Deus (Estoque de Piche, Emissário do Piche e O Senhor da Praia dos Mortos)
public class ParticulaRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MeguSMPOrigins.MODID);
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, MeguSMPOrigins.MODID);

    // Marca da origem: a passiva Estoque de Piche dá +1 com neoorigins:attribute_modifier (sincronizada: o cliente
    // também sabe, para a barra)
    public static final DeferredHolder<Attribute, Attribute> PARTICULA = ATTRIBUTES.register(
            "particula_de_deus",
            () -> new RangedAttribute("attribute.megusmp_origins.particula_de_deus", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // A barra de piche, de 0 a 100 (ver TarStock). O valor base é a barra: fica salvo com o jogador e chega ao cliente
    // pela sincronização de atributos. Zera ao morrer (TarStock.onClone)
    public static final DeferredHolder<Attribute, Attribute> TAR = ATTRIBUTES.register(
            "tar",
            () -> new RangedAttribute("attribute.megusmp_origins.tar", 0.0, 0.0, 100.0).setSyncable(true)
    );

    // O Domínio de Piche ativo (ver TarDomain): quanto da barra foi gasto nele (1 a 100), como modificador temporário.
    // Todos os clientes por perto sabem, para desenhar o chão pichado em volta dele
    public static final DeferredHolder<Attribute, Attribute> TAR_DOMAIN = ATTRIBUTES.register(
            "tar_domain",
            () -> new RangedAttribute("attribute.megusmp_origins.tar_domain", 0.0, 0.0, 100.0).setSyncable(true)
    );

    // Como o Domínio de Piche está afetando uma criatura (qualquer uma), como modificador temporário: 1 = atolada no
    // piche, 2 = afundada (Domínio a 100%), 3 = mob de piche (preto e aliado). Chega a todos os clientes por perto
    public static final DeferredHolder<Attribute, Attribute> TAR_STATE = ATTRIBUTES.register(
            "tar_state",
            () -> new RangedAttribute("attribute.megusmp_origins.tar_state", 0.0, 0.0, 3.0).setSyncable(true)
    );

    // O piche numa arma (ver TarCoat): salvo no item e enviado ao cliente (o item escurecido e o tempo na descrição)
    public static final Supplier<DataComponentType<TarCoat>> TAR_COAT = DATA_COMPONENTS.registerComponentType(
            "tar_coat",
            builder -> builder.persistent(TarCoat.CODEC).networkSynchronized(TarCoat.STREAM_CODEC)
    );

    // gameTime em que a recarga do Domínio de Piche termina (salvo com o jogador e mantido ao morrer)
    public static final Supplier<AttachmentType<Long>> TAR_DOMAIN_COOLDOWN_END = ATTACHMENTS.register(
            "tar_domain_cooldown_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).copyOnDeath().build()
    );

    // O Senhor da Praia dos Mortos (ver TarDrain): o Alcatrão (come-se como a maçã dourada), os dados dele (dono e
    // quando seca) e o gameTime em que a recarga termina (salvo com o jogador e mantido ao morrer)
    public static final Supplier<DataComponentType<AlcatraoData>> ALCATRAO_DATA = DATA_COMPONENTS.registerComponentType(
            "alcatrao",
            builder -> builder.persistent(AlcatraoData.CODEC).networkSynchronized(AlcatraoData.STREAM_CODEC)
    );
    public static final DeferredItem<AlcatraoItem> ALCATRAO = ITEMS.register(
            "alcatrao",
            () -> new AlcatraoItem(new Item.Properties().food(Foods.GOLDEN_APPLE).stacksTo(1).rarity(Rarity.RARE))
    );
    public static final Supplier<AttachmentType<Long>> ALCATRAO_COOLDOWN_END = ATTACHMENTS.register(
            "alcatrao_cooldown_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).copyOnDeath().build()
    );

    // Repatriação (ver Repatriation): o corpo que fica no mundo e a réplica na praia dos mortos (o mesmo tamanho de um
    // jogador) e o gameTime em que a recarga termina (salvo com o jogador e mantido ao morrer)
    public static final Supplier<EntityType<RepatriationBodyEntity>> REPATRIATION_BODY = ENTITIES.register(
            "repatriation_body",
            () -> EntityType.Builder.<RepatriationBodyEntity>of(RepatriationBodyEntity::new, MobCategory.MISC)
                    .sized(0.6f, 1.8f)
                    .eyeHeight(1.62f)
                    .fireImmune()
                    .clientTrackingRange(10)
                    .build("repatriation_body")
    );
    public static final Supplier<AttachmentType<Long>> REPATRIATION_COOLDOWN_END = ATTACHMENTS.register(
            "repatriation_cooldown_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).copyOnDeath().build()
    );

    // A explosão de um mob de piche ao morrer
    public static final ResourceKey<DamageType> TAR_BURST =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "tar_burst"));

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        DATA_COMPONENTS.register(modBus);
        ATTACHMENTS.register(modBus);
        ITEMS.register(modBus);
        ENTITIES.register(modBus);
        modBus.addListener(ParticulaRegistry::onAttributeModification);
        modBus.addListener(ParticulaRegistry::onEntityAttributes);
    }

    private static void onEntityAttributes(EntityAttributeCreationEvent event) {
        event.put(REPATRIATION_BODY.get(), LivingEntity.createLivingAttributes().build());
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, PARTICULA);
        event.add(EntityType.PLAYER, TAR);
        event.add(EntityType.PLAYER, TAR_DOMAIN);
        // Qualquer criatura pode ser atolada ou virar mob de piche
        for (EntityType<? extends LivingEntity> type : event.getTypes()) {
            event.add(type, TAR_STATE);
        }
    }
}
