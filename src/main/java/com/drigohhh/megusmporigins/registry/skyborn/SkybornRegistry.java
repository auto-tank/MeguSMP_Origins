package com.drigohhh.megusmporigins.registry.skyborn;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.block.skyborn.WhiteFireBlock;
import com.drigohhh.megusmporigins.entity.skyborn.SkyLanceEntity;
import com.drigohhh.megusmporigins.entity.skyborn.StormCloudEntity;
import com.drigohhh.megusmporigins.entity.skyborn.SunOrbEntity;
import com.drigohhh.megusmporigins.entity.skyborn.UltimatumBubbleEntity;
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
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

// Registros da Skyborn (Anjos do Caelum): o fogo branco, a chama branca, o sol, a lança, a bolha do Ultimato, as marcas
// e as recargas
public class SkybornRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MeguSMPOrigins.MODID);
    public static final DeferredRegister<ParticleType<?>> PARTICLES =
            DeferredRegister.create(Registries.PARTICLE_TYPE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);

    // Marca da origem: o poder escondido skyborn/marca dá +1 com neoorigins:attribute_modifier
    public static final DeferredHolder<Attribute, Attribute> SKYBORN = attribute("skyborn");
    // A pose das skills (SkybornClient): 1 = os braços erguidos (o Segundo Sol), 2 = a mão para frente (o windup do
    // Lamento das Nuvens). Valor base, sincronizado
    public static final DeferredHolder<Attribute, Attribute> SUN_CASTING = ATTRIBUTES.register("sun_casting",
            () -> new RangedAttribute("attribute.megusmp_origins.sun_casting", 0.0, 0.0, 2.0).setSyncable(true));
    // Atordoado (Stun): o cliente segura os comandos de quem está. Modificador temporário, sincronizado
    public static final DeferredHolder<Attribute, Attribute> STUNNED = attribute("stunned");
    // Usando uma skill: as asas brilham em dourado (SkybornClient). Valor base, sincronizado (Skyborn.setGlow)
    public static final DeferredHolder<Attribute, Attribute> WINGS_GLOW = attribute("wings_glow");

    // O fogo branco: não se espalha e se apaga sozinho (WhiteFireBlock); quem queima nele segue WhiteFire
    public static final DeferredBlock<WhiteFireBlock> WHITE_FIRE = BLOCKS.register(
            "white_fire",
            () -> new WhiteFireBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.SNOW)
                    .replaceable()
                    .noCollission()
                    .instabreak()
                    .lightLevel(state -> 15)
                    .sound(SoundType.WOOL)
                    .pushReaction(PushReaction.DESTROY)
                    .noLootTable())
    );

    // A chama branca (o FlameParticle vanilla com a textura particle/white_flame)
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> WHITE_FLAME =
            PARTICLES.register("white_flame", () -> new SimpleParticleType(false));
    // As penas de luz que caem das asas quando a Skyborn voa (LightFeatherParticle, textura particle/light_feather)
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> LIGHT_FEATHER =
            PARTICLES.register("light_feather", () -> new SimpleParticleType(false));

    public static final Supplier<EntityType<SunOrbEntity>> SUN_ORB = ENTITIES.register(
            "sun_orb",
            () -> EntityType.Builder.<SunOrbEntity>of(SunOrbEntity::new, MobCategory.MISC)
                    .sized(1.0f, 1.0f)
                    .fireImmune()
                    .clientTrackingRange(10)
                    .updateInterval(1)
                    .build("sun_orb")
    );

    public static final Supplier<EntityType<SkyLanceEntity>> SKY_LANCE = ENTITIES.register(
            "sky_lance",
            () -> EntityType.Builder.<SkyLanceEntity>of(SkyLanceEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.5f)
                    .fireImmune()
                    .clientTrackingRange(10)
                    .updateInterval(1)
                    .build("sky_lance")
    );

    public static final Supplier<EntityType<UltimatumBubbleEntity>> ULTIMATUM_BUBBLE = ENTITIES.register(
            "ultimatum_bubble",
            () -> EntityType.Builder.<UltimatumBubbleEntity>of(UltimatumBubbleEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.5f)
                    .fireImmune()
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .build("ultimatum_bubble")
    );

    public static final Supplier<EntityType<StormCloudEntity>> STORM_CLOUD = ENTITIES.register(
            "storm_cloud",
            () -> EntityType.Builder.<StormCloudEntity>of(StormCloudEntity::new, MobCategory.MISC)
                    .sized(1.0f, 1.0f)
                    .fireImmune()
                    .clientTrackingRange(16)
                    .updateInterval(20)
                    .build("storm_cloud")
    );

    // O fim de cada recarga (gameTime), salvo com o jogador e mantido ao morrer
    public static final Supplier<AttachmentType<Long>> SUN_COOLDOWN_END = cooldown("second_sun_cooldown_end");
    public static final Supplier<AttachmentType<Long>> LANCE_COOLDOWN_END = cooldown("dream_lance_cooldown_end");
    public static final Supplier<AttachmentType<Long>> LAMENT_COOLDOWN_END = cooldown("cloud_lament_cooldown_end");
    public static final Supplier<AttachmentType<Long>> ULTIMATUM_COOLDOWN_END = cooldown("ultimatum_cooldown_end");

    // As lanças do Ultimato (atravessam armadura e encantamentos, sem invencibilidade entre elas) e o impacto do whiplash
    public static final ResourceKey<DamageType> SKY_LANCE_DAMAGE =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "sky_lance"));
    public static final ResourceKey<DamageType> WHIPLASH_DAMAGE =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "whiplash"));

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        BLOCKS.register(modBus);
        PARTICLES.register(modBus);
        ENTITIES.register(modBus);
        ATTACHMENTS.register(modBus);
        modBus.addListener(SkybornRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, SKYBORN);
        event.add(EntityType.PLAYER, SUN_CASTING);
        event.add(EntityType.PLAYER, STUNNED);
        event.add(EntityType.PLAYER, WINGS_GLOW);
    }

    private static DeferredHolder<Attribute, Attribute> attribute(String name) {
        return ATTRIBUTES.register(name,
                () -> new RangedAttribute("attribute.megusmp_origins." + name, 0.0, 0.0, 1.0).setSyncable(true));
    }

    private static Supplier<AttachmentType<Long>> cooldown(String name) {
        return ATTACHMENTS.register(name,
                () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, end -> end != 0L).copyOnDeath().build());
    }
}
