package com.drigohhh.megusmporigins.registry.fragmentodragao;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.fragmentodragao.ClawGripEntity;
import com.drigohhh.megusmporigins.entity.fragmentodragao.PurpleFireballEntity;
import com.mojang.serialization.Codec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageType;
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

// Registros do Fragmento de Dragão (Me Dá a Mão?: as garras e o agarrão; Hálito Púrpura Flamejante: a bola de fogo e as
// chamas; Coisas que Continuam Aqui: a vida roubada)
public class FragmentoDragaoRegistry {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);
    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(BuiltInRegistries.SOUND_EVENT, MeguSMPOrigins.MODID);

    // Marca da origem: a passiva (fragmento_do_dragao/coisas_que_continuam_aqui) dá +1 com neoorigins:attribute_modifier
    // (sincronizada, para o cliente saber das garras e dos relógios)
    public static final DeferredHolder<Attribute, Attribute> FRAGMENTO_DO_DRAGAO = ATTRIBUTES.register(
            "fragmento_do_dragao",
            () -> new RangedAttribute("attribute.megusmp_origins.fragmento_do_dragao", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // O que os clientes precisam saber (bits do valor base, ver DragonFragment.FLAG_*): as garras para fora, alguém
    // seguro nelas, o fôlego sendo puxado e as chamas saindo
    public static final DeferredHolder<Attribute, Attribute> DRAGON_FLAGS = ATTRIBUTES.register(
            "dragon_fragment_flags",
            () -> new RangedAttribute("attribute.megusmp_origins.dragon_fragment_flags", 0.0, 0.0, 255.0).setSyncable(true)
    );

    // A bola de fogo roxa do Hálito Púrpura Flamejante (canalizado por até 1s)
    public static final Supplier<EntityType<PurpleFireballEntity>> PURPLE_FIREBALL = ENTITIES.register(
            "purple_fireball",
            () -> EntityType.Builder.<PurpleFireballEntity>of(PurpleFireballEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.5f)
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .noSave()
                    .build("purple_fireball")
    );

    // O agarrão das garras: quem foi agarrado vai nele como passageiro, na frente do Fragmento
    public static final Supplier<EntityType<ClawGripEntity>> CLAW_GRIP = ENTITIES.register(
            "claw_grip",
            () -> EntityType.Builder.<ClawGripEntity>of(ClawGripEntity::new, MobCategory.MISC)
                    .sized(0.3f, 0.3f)
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .noSave()
                    .build("claw_grip")
    );

    // gameTime em que as garras se retraíram (a recarga conta a partir dele). Mantido ao morrer.
    public static final Supplier<AttachmentType<Long>> CLAWS_RETRACTED = ATTACHMENTS.register(
            "dragon_claws_retracted",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, at -> at != 0L).copyOnDeath().build()
    );

    // gameTime em que a recarga do Hálito acaba (muda com o que saiu: espirro, bola de fogo ou lança-chamas). Mantido ao
    // morrer.
    public static final Supplier<AttachmentType<Long>> BREATH_COOLDOWN_END = ATTACHMENTS.register(
            "purple_breath_cooldown_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, end -> end != 0L).copyOnDeath().build()
    );

    // gameTime da última vida roubada pela passiva (a recarga de 60s conta a partir dele). Mantido ao morrer.
    public static final Supplier<AttachmentType<Long>> SIPHON_USED = ATTACHMENTS.register(
            "dragon_siphon_used",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, used -> used != 0L).copyOnDeath().build()
    );

    // As chamas roxas (o sopro, a bola de fogo e o espirro): a armadura protege normalmente
    public static final ResourceKey<DamageType> PURPLE_FLAME =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "purple_flame"));
    // A vida roubada pela passiva: 1 coração inteiro, atravessando a armadura
    public static final ResourceKey<DamageType> DRAGON_SIPHON =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "dragon_siphon"));

    // O espirro do Hálito Púrpura Flamejante (arquivo em assets/megusmp_origins/sounds/fragmento_do_dragao/sneeze.ogg)
    public static final DeferredHolder<SoundEvent, SoundEvent> SNEEZE = SOUNDS.register("fragmento_do_dragao.sneeze",
            () -> SoundEvent.createVariableRangeEvent(
                    ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "fragmento_do_dragao.sneeze")));

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
        ATTRIBUTES.register(modBus);
        ATTACHMENTS.register(modBus);
        SOUNDS.register(modBus);
        modBus.addListener(FragmentoDragaoRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, FRAGMENTO_DO_DRAGAO);
        event.add(EntityType.PLAYER, DRAGON_FLAGS);
    }
}
