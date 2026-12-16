package com.drigohhh.megusmporigins.registry.clowntown;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.clowntown.BigGiftEntity;
import com.drigohhh.megusmporigins.entity.clowntown.SmallGiftEntity;
import com.drigohhh.megusmporigins.entity.clowntown.SoapBubbleEntity;
import com.mojang.serialization.Codec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

// Registros da Clown Town (Delusion's Gift: os presentes, a bolha de sabão e o WASD embaralhado; Casca de Ovo: a pose e
// a recarga)
public class ClownTownRegistry {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);
    public static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(BuiltInRegistries.MOB_EFFECT, MeguSMPOrigins.MODID);

    // Marca da origem: o poder escondido clown_town/marca dá +1 com neoorigins:attribute_modifier (sincronizada, para
    // o relógio da skill)
    public static final DeferredHolder<Attribute, Attribute> CLOWN_TOWN = ATTRIBUTES.register(
            "clown_town",
            () -> new RangedAttribute("attribute.megusmp_origins.clown_town", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // O presente grande (baú duplo natalino) arremessado: cai pesado, explode e solta os pequenos
    public static final Supplier<EntityType<BigGiftEntity>> BIG_GIFT = ENTITIES.register(
            "big_gift",
            () -> EntityType.Builder.<BigGiftEntity>of(BigGiftEntity::new, MobCategory.MISC)
                    .sized(0.8f, 0.8f)
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .noSave()
                    .build("big_gift")
    );

    // Os presentes pequenos (baús natalinos) que pulam do grande e abrem com o efeito sorteado
    public static final Supplier<EntityType<SmallGiftEntity>> SMALL_GIFT = ENTITIES.register(
            "small_gift",
            () -> EntityType.Builder.<SmallGiftEntity>of(SmallGiftEntity::new, MobCategory.MISC)
                    .sized(0.8f, 0.8f)
                    .clientTrackingRange(8)
                    .updateInterval(2)
                    .noSave()
                    .build("small_gift")
    );

    // A bolha de sabão: o alvo vai nela como passageiro (não anda, mas ataca e usa itens)
    public static final Supplier<EntityType<SoapBubbleEntity>> SOAP_BUBBLE = ENTITIES.register(
            "soap_bubble",
            () -> EntityType.Builder.<SoapBubbleEntity>of(SoapBubbleEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.5f)
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .build("soap_bubble")
    );

    // WASD embaralhado: marca escondida (sem ícone, partículas nem linha no inventário). O nível é qual ordem foi
    // sorteada (ScrambledControls); o cliente do jogador troca as teclas de movimento com ela (ClownTownClient)
    public static final DeferredHolder<MobEffect, MobEffect> SCRAMBLED_CONTROLS = EFFECTS.register(
            "scrambled_controls",
            () -> new MobEffect(MobEffectCategory.HARMFUL, 0xE8443A) {}
    );

    // gameTime do último uso do Delusion's Gift (a recarga de 45s conta a partir dele). Mantido ao morrer.
    public static final Supplier<AttachmentType<Long>> GIFT_USED = ATTACHMENTS.register(
            "delusions_gift_used",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, used -> used != 0L).copyOnDeath().build()
    );

    // A pose da Casca de Ovo em andamento (ver Eggshell), como modificador temporário: todos os clientes sabem, para
    // desenhar os braços erguidos e para o dela não deixar atacar nem usar itens
    public static final DeferredHolder<Attribute, Attribute> EGGSHELL_POSE = ATTRIBUTES.register(
            "eggshell_pose",
            () -> new RangedAttribute("attribute.megusmp_origins.eggshell_pose", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // gameTime em que a recarga da Casca de Ovo acaba (15s ou 30s depois do uso, se acertou o counter). Mantido ao
    // morrer.
    public static final Supplier<AttachmentType<Long>> EGGSHELL_COOLDOWN_END = ATTACHMENTS.register(
            "eggshell_cooldown_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, end -> end != 0L).copyOnDeath().build()
    );

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
        ATTRIBUTES.register(modBus);
        ATTACHMENTS.register(modBus);
        EFFECTS.register(modBus);
        modBus.addListener(ClownTownRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, CLOWN_TOWN);
        event.add(EntityType.PLAYER, EGGSHELL_POSE);
    }
}
