package com.drigohhh.megusmporigins.registry.phantomfantasia;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.phantomfantasia.PsychosisBodyEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

// Registros do Phantom Fantasia (que usa a forma espectral do Fragmentado como base)
public class PhantomFantasiaRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);

    // Marca da origem: a passiva Composição Fantasmagórica dá +1 (junto com a marca do Fragmentado). Sincronizada.
    public static final DeferredHolder<Attribute, Attribute> PHANTOM_FANTASIA = ATTRIBUTES.register(
            "phantom_fantasia",
            () -> new RangedAttribute("attribute.megusmp_origins.phantom_fantasia", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // A vida do espírito (a barra azul acima dos corações): 20 = 10 corações. O valor base é a vida: fica salvo com o
    // jogador e chega ao cliente pela sincronização de atributos, como a lubrificação do Pinóquio
    public static final double MAX_SPIRIT_HEALTH = 20.0;
    public static final DeferredHolder<Attribute, Attribute> SPIRIT_HEALTH = ATTRIBUTES.register(
            "spirit_health",
            () -> new RangedAttribute("attribute.megusmp_origins.spirit_health", MAX_SPIRIT_HEALTH, 0.0, MAX_SPIRIT_HEALTH).setSyncable(true)
    );

    // 1 = tangível (depois de um golpe com Julgamento): vai como modificador temporário e chega a todos os clientes
    public static final DeferredHolder<Attribute, Attribute> TANGIBLE = ATTRIBUTES.register(
            "tangible",
            () -> new RangedAttribute("attribute.megusmp_origins.tangible", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // Poltergeist (ver Poltergeist e SpiritDuel), todos como modificadores temporários e sincronizados:
    // - em que corpo ele está: 0 = forma fantasmagórica, 1 = num mob, 2 = no corpo de outro jogador;
    public static final int BODY_GHOST = 0;
    public static final int BODY_MOB = 1;
    public static final int BODY_PLAYER = 2;
    public static final DeferredHolder<Attribute, Attribute> BODY = ATTRIBUTES.register(
            "phantom_body",
            () -> new RangedAttribute("attribute.megusmp_origins.phantom_body", 0.0, 0.0, 2.0).setSyncable(true)
    );
    // - na disputa espiritual (o QTE): 1 = o Phantom Fantasia, 2 = o jogador que ele tenta possuir;
    public static final int DUEL_ATTACKER = 1;
    public static final int DUEL_DEFENDER = 2;
    public static final DeferredHolder<Attribute, Attribute> DUEL = ATTRIBUTES.register(
            "spirit_duel",
            () -> new RangedAttribute("attribute.megusmp_origins.spirit_duel", 0.0, 0.0, 2.0).setSyncable(true)
    );
    // - 1 = o jogador que perdeu o corpo para ele (no espectador, sem atravessar blocos)
    public static final DeferredHolder<Attribute, Attribute> HIJACKED = ATTRIBUTES.register(
            "hijacked",
            () -> new RangedAttribute("attribute.megusmp_origins.hijacked", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // Mindless Dungeon (ver MindlessDungeon): 1 = conjurando a psicose. Modificador temporário e sincronizado: todos os
    // clientes por perto desenham os braços erguidos do evocador (MindlessDungeonClient)
    public static final DeferredHolder<Attribute, Attribute> MINDLESS_CAST = ATTRIBUTES.register(
            "mindless_cast",
            () -> new RangedAttribute("attribute.megusmp_origins.mindless_cast", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // Marca do Third Eye Tango (só do Phantom Fantasia: o Fragmentado também tem a marca PHANTOM_FANTASIA, da passiva
    // compartilhada). Só o servidor usa (ThirdEyeTango).
    public static final DeferredHolder<Attribute, Attribute> THIRD_EYE = ATTRIBUTES.register(
            "third_eye",
            () -> new RangedAttribute("attribute.megusmp_origins.third_eye", 0.0, 0.0, 1.0)
    );

    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, MeguSMPOrigins.MODID);

    // O corpo que fica no mundo enquanto o alvo está na psicose: mesmo tamanho de um jogador
    public static final Supplier<EntityType<PsychosisBodyEntity>> PSYCHOSIS_BODY = ENTITIES.register(
            "psychosis_body",
            () -> EntityType.Builder.<PsychosisBodyEntity>of(PsychosisBodyEntity::new, MobCategory.MISC)
                    .sized(0.6f, 1.8f)
                    .eyeHeight(1.62f)
                    .clientTrackingRange(10)
                    .build("psychosis_body")
    );

    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(BuiltInRegistries.SOUND_EVENT, MeguSMPOrigins.MODID);
    // Os arquivos estão em assets/megusmp_origins/sounds.json: a música da disputa (uma para cada origem que usa o Poltergeist),
    // o trombone de quem perde e a ambiência dos backrooms (MindlessDungeonClient)
    public static final DeferredHolder<SoundEvent, SoundEvent> POLTERGEIST_DUEL = sound("phantom_fantasia.poltergeist_duel");
    public static final DeferredHolder<SoundEvent, SoundEvent> FRAGMENTADO_DUEL = sound("fragmentado.poltergeist_duel");
    public static final DeferredHolder<SoundEvent, SoundEvent> POLTERGEIST_FAIL = sound("phantom_fantasia.poltergeist_fail");
    public static final DeferredHolder<SoundEvent, SoundEvent> BACKROOMS_AMBIENT = sound("phantom_fantasia.backrooms_ambient");
    // As risadas que quem está a 75% de insanidade ou mais ouve (Third Eye Tango, ThirdEyeTangoClient)
    public static final DeferredHolder<SoundEvent, SoundEvent> INSANITY_LAUGH = sound("phantom_fantasia.insanity_laugh");

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        ENTITIES.register(modBus);
        SOUNDS.register(modBus);
        modBus.addListener(PhantomFantasiaRegistry::onAttributeModification);
        modBus.addListener(PhantomFantasiaRegistry::onEntityAttributes);
    }

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return SOUNDS.register(name,
                () -> SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, name)));
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, PHANTOM_FANTASIA);
        event.add(EntityType.PLAYER, SPIRIT_HEALTH);
        event.add(EntityType.PLAYER, TANGIBLE);
        event.add(EntityType.PLAYER, BODY);
        event.add(EntityType.PLAYER, DUEL);
        event.add(EntityType.PLAYER, HIJACKED);
        event.add(EntityType.PLAYER, MINDLESS_CAST);
        event.add(EntityType.PLAYER, THIRD_EYE);
    }

    private static void onEntityAttributes(EntityAttributeCreationEvent event) {
        event.put(PSYCHOSIS_BODY.get(), LivingEntity.createLivingAttributes().build());
    }
}
