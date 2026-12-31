package com.drigohhh.megusmporigins.registry.pinoquio;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.pinoquio.DroppedHeartEntity;
import com.drigohhh.megusmporigins.entity.pinoquio.PinocchioStatueEntity;
import com.drigohhh.megusmporigins.item.pinoquio.ClockworkHeartItem;
import com.drigohhh.megusmporigins.item.pinoquio.HeartOwner;
import com.drigohhh.megusmporigins.pinoquio.OxidationEffect;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import com.mojang.serialization.Codec;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

// Registros do Pinóquio (Posso me mexer! Posso falar!)
public class PinoquioRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MeguSMPOrigins.MODID);
    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(BuiltInRegistries.SOUND_EVENT, MeguSMPOrigins.MODID);
    public static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(BuiltInRegistries.MOB_EFFECT, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);

    // ===== Evoluído (tier 1) =====

    // Marca do Pinóquio Evoluído: a passiva "Sou um menino de verdade?" dá +1 (sincronizada, o cliente desenha a Barra
    // de Dor e o nado lento)
    public static final DeferredHolder<Attribute, Attribute> PINOCCHIO_EVOLVED = ATTRIBUTES.register(
            "pinocchio_evolved",
            () -> new RangedAttribute("attribute.megusmp_origins.pinocchio_evolved", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // Barra de Dor (ver PainBar): 0 a 100. O valor base guarda, como a lubrificação: fica salvo com o jogador, passa para
    // o corpo novo e chega ao cliente pela sincronização de atributos (barra em PainBarHud)
    public static final double MAX_PAIN = 100.0;
    public static final DeferredHolder<Attribute, Attribute> PAIN = ATTRIBUTES.register(
            "pain",
            () -> new RangedAttribute("attribute.megusmp_origins.pain", 0.0, 0.0, MAX_PAIN).setSyncable(true)
    );

    // Forma Verdadeira (ver TrueForm): 0 normal, 1 no windup, 2 na forma. Modificador temporário, sincronizado (os
    // clientes fazem o corpo tremer no windup)
    public static final DeferredHolder<Attribute, Attribute> TRUE_FORM = ATTRIBUTES.register(
            "true_form",
            () -> new RangedAttribute("attribute.megusmp_origins.true_form", 0.0, 0.0, 2.0).setSyncable(true)
    );

    // gameTime em que a última Forma Verdadeira acabou (a recarga conta daí); 0 = nunca. Salvo com o jogador e passa
    // para o corpo novo
    public static final Supplier<AttachmentType<Long>> TRUE_FORM_ENDED = ATTACHMENTS.register(
            "true_form_ended",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).copyOnDeath().build()
    );

    // Marca da passiva "Minha boneca de lata bateu o nariz no chão": o power dá +1 (sincronizada)
    public static final DeferredHolder<Attribute, Attribute> RUSTING_BODY = ATTRIBUTES.register(
            "rusting_body",
            () -> new RangedAttribute("attribute.megusmp_origins.rusting_body", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // Lubrificação do corpo de lata: 100 = limpo, 0 = enferrujado. O valor base é a lubrificação: fica salvo com o jogador
    // (e passa para o corpo novo ao morrer) e chega ao cliente pela sincronização de atributos, como as almas do Sculk
    // Demon; a barra no lugar da fome é RustBarHud
    public static final double MAX_LUBRICATION = 100.0;
    public static final DeferredHolder<Attribute, Attribute> LUBRICATION = ATTRIBUTES.register(
            "lubrication",
            () -> new RangedAttribute("attribute.megusmp_origins.lubrication", MAX_LUBRICATION, 0.0, MAX_LUBRICATION).setSyncable(true)
    );

    // Oxidação: o veneno do corpo de metal, que toda poção dá no Pinóquio (ícone: o lingote de ferro vanilla)
    public static final DeferredHolder<MobEffect, MobEffect> OXIDATION = EFFECTS.register("oxidation", () -> new OxidationEffect());

    // Marca da passiva: o power dá +1 com neoorigins:attribute_modifier. Sincronizada, o cliente também sabe quem tem.
    public static final DeferredHolder<Attribute, Attribute> CLOCKWORK_BODY = ATTRIBUTES.register(
            "clockwork_body",
            () -> new RangedAttribute("attribute.megusmp_origins.clockwork_body", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // Estado do corpo (ver ClockworkBody): 0 normal, 1 petrificado, 2 petrificado podendo virar o coração, 3 forma de
    // coração. Vai como modificador temporário (refeito no login) e chega a todos os clientes pela sincronização normal.
    public static final DeferredHolder<Attribute, Attribute> CLOCKWORK_STATE = ATTRIBUTES.register(
            "clockwork_state",
            () -> new RangedAttribute("attribute.megusmp_origins.clockwork_state", 0.0, 0.0, 3.0).setSyncable(true)
    );

    // Dar Corda: quantas voltas a corda solta tem (0 = corda parada). Vai como modificador temporário e, por ser
    // sincronizado, todos os clientes por perto tocam o motor do coração enquanto ele for maior que 0 (ver WindUpClient)
    public static final DeferredHolder<Attribute, Attribute> WIND_UP = ATTRIBUTES.register(
            "wind_up",
            () -> new RangedAttribute("attribute.megusmp_origins.wind_up", 0.0, 0.0, 5.0).setSyncable(true)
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

    // Os arquivos de cada som estão em assets/megusmp_origins/sounds.json
    // Órgão P longe do corpo: o pulsar em loop e as vozes (três arquivos, sorteados) a cada 20s
    public static final DeferredHolder<SoundEvent, SoundEvent> HEART_PULSE = sound("pinoquio.heart_pulse");
    public static final DeferredHolder<SoundEvent, SoundEvent> HEART_VOICE = sound("pinoquio.heart_voice");
    // O coração criando pernas (o estouro ao virar o coração) e o relógio em loop no corpo petrificado
    public static final DeferredHolder<SoundEvent, SoundEvent> HEART_LEGS = sound("pinoquio.heart_legs");
    public static final DeferredHolder<SoundEvent, SoundEvent> PETRIFIED_CLOCK = sound("pinoquio.petrified_clock");
    // Dar Corda: puxar a corda (dois arquivos, sorteados a cada puxada), soltar ou renovar os buffs e a corda travando
    // (enquanto os buffs duram, quem toca é o coração batendo, WIND_UP_HEARTBEAT)
    public static final DeferredHolder<SoundEvent, SoundEvent> WIND_UP_PULL = sound("pinoquio.wind_up_pull");
    public static final DeferredHolder<SoundEvent, SoundEvent> WIND_UP_BUFF = sound("pinoquio.wind_up_buff");
    public static final DeferredHolder<SoundEvent, SoundEvent> WIND_UP_JAM = sound("pinoquio.wind_up_jam");
    // O coração batendo em loop enquanto os buffs do Dar Corda duram (WindUpClient)
    public static final DeferredHolder<SoundEvent, SoundEvent> WIND_UP_HEARTBEAT = sound("pinoquio.wind_up_heartbeat");

    // A morte de verdade: o Órgão P caiu no vazio ou o corpo se perdeu (data/megusmp_origins/damage_type)
    public static final ResourceKey<DamageType> HEART_LOST =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "heart_lost"));

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        ITEMS.register(modBus);
        DATA_COMPONENTS.register(modBus);
        ENTITIES.register(modBus);
        SOUNDS.register(modBus);
        EFFECTS.register(modBus);
        ATTACHMENTS.register(modBus);
        modBus.addListener(PinoquioRegistry::onAttributeModification);
        modBus.addListener(PinoquioRegistry::onEntityAttributes);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, CLOCKWORK_BODY);
        event.add(EntityType.PLAYER, CLOCKWORK_STATE);
        event.add(EntityType.PLAYER, WIND_UP);
        event.add(EntityType.PLAYER, RUSTING_BODY);
        event.add(EntityType.PLAYER, LUBRICATION);
        event.add(EntityType.PLAYER, PINOCCHIO_EVOLVED);
        event.add(EntityType.PLAYER, PAIN);
        event.add(EntityType.PLAYER, TRUE_FORM);
    }

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return SOUNDS.register(name,
                () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, name)));
    }

    private static void onEntityAttributes(EntityAttributeCreationEvent event) {
        event.put(STATUE.get(), LivingEntity.createLivingAttributes().build());
    }
}
