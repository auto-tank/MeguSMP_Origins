package com.drigohhh.megusmporigins.registry.monarca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.monarca.PossessionSpellEntity;
import com.drigohhh.megusmporigins.entity.monarca.SpectralOrbEntity;
import com.drigohhh.megusmporigins.item.monarca.SpectralOrbItem;
import com.drigohhh.megusmporigins.monarca.UtopiaStorage;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

// Registros do Monarca Espectral (Posse do Absurdo e Utopia Assombrada)
public class MonarcaRegistry {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, MeguSMPOrigins.MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MeguSMPOrigins.MODID);
    public static final DeferredRegister.DataComponents DATA_COMPONENTS = DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);

    public static final Supplier<EntityType<PossessionSpellEntity>> POSSESSION_SPELL = ENTITIES.register(
            "possession_spell",
            () -> EntityType.Builder.<PossessionSpellEntity>of(PossessionSpellEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.5f)
                    .fireImmune()
                    .clientTrackingRange(8)
                    .updateInterval(2)
                    .build("possession_spell")
    );

    // O Orbe Espectral caído no chão (mesmo tamanho do item vanilla)
    public static final Supplier<EntityType<SpectralOrbEntity>> DROPPED_ORB = ENTITIES.register(
            "spectral_orb",
            () -> EntityType.Builder.<SpectralOrbEntity>of(SpectralOrbEntity::new, MobCategory.MISC)
                    .sized(0.25f, 0.25f)
                    .eyeHeight(0.2125f)
                    .fireImmune()
                    .clientTrackingRange(6)
                    .updateInterval(20)
                    .build("spectral_orb")
    );

    public static final DeferredItem<SpectralOrbItem> SPECTRAL_ORB = ITEMS.register(
            "spectral_orb",
            () -> new SpectralOrbItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC).fireResistant())
    );

    // Marca do orbe cuja besta está em campo (contorno branco no baú da Utopia). Só vai pela rede, não é salva:
    // o menu da Utopia recalcula a marca a cada tick a partir dos espectros vivos.
    public static final Supplier<DataComponentType<Boolean>> IN_FIELD = DATA_COMPONENTS.registerComponentType(
            "in_field",
            builder -> builder.networkSynchronized(ByteBufCodecs.BOOL)
    );

    // Orbes guardados na Utopia Assombrada de cada jogador (salvos com o jogador e mantidos ao morrer)
    public static final Supplier<AttachmentType<UtopiaStorage>> UTOPIA = ATTACHMENTS.register(
            "haunted_utopia",
            () -> AttachmentType.serializable(UtopiaStorage::new).copyOnDeath().build()
    );

    // Mobs hostis que a Posse do Absurdo não captura (chefes etc.), editável por datapack
    public static final TagKey<EntityType<?>> UNCAPTURABLE =
            TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "uncapturable"));

    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);

    // Marca da origem: o poder escondido monarca/marca dá +1 com neoorigins:attribute_modifier (o relógio da Posse do
    // Absurdo só aparece para quem tem)
    public static final DeferredHolder<Attribute, Attribute> MONARCA = ATTRIBUTES.register(
            "monarca_espectral",
            () -> new RangedAttribute("attribute.megusmp_origins.monarca_espectral", 0.0, 0.0, 1.0).setSyncable(true)
    );

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
        ITEMS.register(modBus);
        DATA_COMPONENTS.register(modBus);
        ATTACHMENTS.register(modBus);
        ATTRIBUTES.register(modBus);
        modBus.addListener(MonarcaRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, MONARCA);
    }
}
