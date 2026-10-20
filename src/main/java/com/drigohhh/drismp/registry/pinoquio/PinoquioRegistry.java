package com.drigohhh.drismp.registry.pinoquio;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.entity.pinoquio.DroppedHeartEntity;
import com.drigohhh.drismp.entity.pinoquio.PinocchioStatueEntity;
import com.drigohhh.drismp.item.pinoquio.ClockworkHeartItem;
import com.drigohhh.drismp.item.pinoquio.HeartOwner;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

// Registros do Pinóquio (Posso me mexer! Posso falar!)
public class PinoquioRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, DriSMP.MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(DriSMP.MODID);
    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, DriSMP.MODID);
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, DriSMP.MODID);
    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(BuiltInRegistries.SOUND_EVENT, DriSMP.MODID);

    // Marca da passiva: o power dá +1 com neoorigins:attribute_modifier. Sincronizada, o cliente também sabe quem tem.
    public static final DeferredHolder<Attribute, Attribute> CLOCKWORK_BODY = ATTRIBUTES.register(
            "clockwork_body",
            () -> new RangedAttribute("attribute.drismp.clockwork_body", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // Estado do corpo (ver ClockworkBody): 0 normal, 1 petrificado, 2 petrificado podendo virar o coração, 3 forma de
    // coração. Vai como modificador temporário (refeito no login) e chega a todos os clientes pela sincronização normal.
    public static final DeferredHolder<Attribute, Attribute> CLOCKWORK_STATE = ATTRIBUTES.register(
            "clockwork_state",
            () -> new RangedAttribute("attribute.drismp.clockwork_state", 0.0, 0.0, 3.0).setSyncable(true)
    );

    // De quem é o Órgão P e de qual vida: salvo no item e enviado ao cliente (para a descrição)
    public static final Supplier<DataComponentType<HeartOwner>> HEART_OWNER = DATA_COMPONENTS.registerComponentType(
            "heart_owner",
            builder -> builder.persistent(HeartOwner.CODEC).networkSynchronized(HeartOwner.STREAM_CODEC)
    );

    // Órgão P: o coração de corda do Pinóquio. Raridade roxa, como o Cristal de Ygvar.
    public static final DeferredItem<ClockworkHeartItem> CLOCKWORK_HEART = ITEMS.register(
            "clockwork_heart",
            () -> new ClockworkHeartItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC).fireResistant())
    );

    // O Órgão P caído no chão: mesmo tamanho e rastreio do item vanilla
    public static final Supplier<EntityType<DroppedHeartEntity>> DROPPED_HEART = ENTITIES.register(
            "clockwork_heart",
            () -> EntityType.Builder.<DroppedHeartEntity>of(DroppedHeartEntity::new, MobCategory.MISC)
                    .sized(0.25f, 0.25f)
                    .eyeHeight(0.2125f)
                    .fireImmune()
                    .clientTrackingRange(6)
                    .updateInterval(20)
                    .build("clockwork_heart")
    );

    // O corpo que fica para trás na forma de coração: mesmo tamanho de um jogador
    public static final Supplier<EntityType<PinocchioStatueEntity>> STATUE = ENTITIES.register(
            "pinocchio_statue",
            () -> EntityType.Builder.<PinocchioStatueEntity>of(PinocchioStatueEntity::new, MobCategory.MISC)
                    .sized(0.6f, 1.8f)
                    .eyeHeight(1.62f)
                    .fireImmune()
                    .clientTrackingRange(10)
                    .build("pinocchio_statue")
    );

    // Tique-taque do Órgão P longe do corpo (o arquivo de som está em assets/drismp/sounds.json)
    public static final DeferredHolder<SoundEvent, SoundEvent> HEART_TICK = SOUNDS.register(
            "pinoquio.heart_tick",
            () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "pinoquio.heart_tick"))
    );

    // A morte de verdade: o Órgão P caiu no vazio ou o corpo se perdeu (data/drismp/damage_type)
    public static final ResourceKey<DamageType> HEART_LOST =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "heart_lost"));

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        ITEMS.register(modBus);
        DATA_COMPONENTS.register(modBus);
        ENTITIES.register(modBus);
        SOUNDS.register(modBus);
        modBus.addListener(PinoquioRegistry::onAttributeModification);
        modBus.addListener(PinoquioRegistry::onEntityAttributes);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, CLOCKWORK_BODY);
        event.add(EntityType.PLAYER, CLOCKWORK_STATE);
    }

    private static void onEntityAttributes(EntityAttributeCreationEvent event) {
        event.put(STATUE.get(), LivingEntity.createLivingAttributes().build());
    }
}
