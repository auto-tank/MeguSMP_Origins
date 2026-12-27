package com.drigohhh.megusmporigins.registry.megalodon;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.megalodon.SeaSeatEntity;
import com.mojang.serialization.Codec;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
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

// Registros do Megalodon
public class MegalodonRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<ParticleType<?>> PARTICLES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, MeguSMPOrigins.MODID);

    // Um lugar nos ombros ou na cabeça do Megalodon (megalodon/SeaPassengers): invisível, segue o corpo dele e leva quem
    // está sentado ali. Nunca é salvo com o mundo
    public static final Supplier<EntityType<SeaSeatEntity>> SEA_SEAT = ENTITIES.register(
            "sea_seat",
            () -> EntityType.Builder.<SeaSeatEntity>of(SeaSeatEntity::new, MobCategory.MISC)
                    .sized(0.2f, 0.1f)
                    .clientTrackingRange(10)
                    .updateInterval(1)
                    .noSave()
                    .build("sea_seat")
    );

    // 1 = é o Megalodon (o power marca dá o valor com neoorigins:attribute_modifier). Sincronizado: o cliente também
    // controla o ar dele (Megalodon.tickBreath)
    public static final DeferredHolder<Attribute, Attribute> MEGALODON = ATTRIBUTES.register("megalodon",
            () -> new RangedAttribute("attribute.megusmp_origins.megalodon", 0.0, 0.0, 1.0).setSyncable(true));
    // Disparando os Ecos Abissais: as duas mãos para a frente (MegalodonClient). Modificador temporário, sincronizado
    public static final DeferredHolder<Attribute, Attribute> ECHO_CASTING = ATTRIBUTES.register("echo_casting",
            () -> new RangedAttribute("attribute.megusmp_origins.echo_casting", 0.0, 0.0, 1.0).setSyncable(true));

    // Os anéis do feixe dos Ecos Abissais: o sonic boom do Warden recolorido de azul oceânico
    // (textures/particle/abyssal_echo_0..15)
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> ABYSSAL_ECHO =
            PARTICLES.register("abyssal_echo", () -> new SimpleParticleType(true));

    // O fim da recarga dos Ecos Abissais (gameTime), salvo com o jogador
    public static final Supplier<AttachmentType<Long>> ECHO_COOLDOWN_END = ATTACHMENTS.register("abyssal_echoes_cooldown_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, end -> end != 0L).copyOnDeath().build());

    // O dano do feixe: ignora armadura e encantamentos de proteção (tags em data/minecraft/tags/damage_type)
    public static final ResourceKey<DamageType> ABYSSAL_ECHO_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "abyssal_echo"));

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        PARTICLES.register(modBus);
        ATTACHMENTS.register(modBus);
        ENTITIES.register(modBus);
        modBus.addListener(MegalodonRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, MEGALODON);
        event.add(EntityType.PLAYER, ECHO_CASTING);
    }
}
