package com.drigohhh.megusmporigins.registry.monarca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.monarca.GreatSplitEntity;
import com.drigohhh.megusmporigins.entity.monarca.PossessionSpellEntity;
import com.drigohhh.megusmporigins.entity.monarca.SpectralOrbEntity;
import com.drigohhh.megusmporigins.item.monarca.MimicryItem;
import com.drigohhh.megusmporigins.item.monarca.SpectralOrbItem;
import com.drigohhh.megusmporigins.monarca.UtopiaStorage;
import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

// Registros do Monarca Espectral (Posse do Absurdo e Utopia Assombrada; no Evoluído, o Spectral Mist)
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

    // ===== Monarca Espectral Evoluído =====

    // Marca da evolução: o poder escondido monarca/evoluido dá +1
    public static final DeferredHolder<Attribute, Attribute> MONARCA_EVOLVED = ATTRIBUTES.register(
            "monarca_evolved",
            () -> new RangedAttribute("attribute.megusmp_origins.monarca_evolved", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // A Barra de Névoa (ver MistBar): o valor base, sincronizado e salvo com o jogador
    public static final double MAX_MIST = 100.0;
    public static final DeferredHolder<Attribute, Attribute> MIST = ATTRIBUTES.register(
            "mist",
            () -> new RangedAttribute("attribute.megusmp_origins.mist", 0.0, 0.0, MAX_MIST).setSyncable(true)
    );

    // Na forma do Spectral Mist, quantas bestas foram absorvidas: modificador temporário e sincronizado (todos os clientes
    // desenham a armadura por ele, ver SpectralArmorLayer)
    public static final int MAX_ABSORBED = 6;
    public static final DeferredHolder<Attribute, Attribute> SPECTRAL_ARMOR = ATTRIBUTES.register(
            "spectral_armor",
            () -> new RangedAttribute("attribute.megusmp_origins.spectral_armor", 0.0, 0.0, MAX_ABSORBED).setSyncable(true)
    );

    public static final DeferredItem<MimicryItem> MIMICRY = ITEMS.register(
            "mimicry",
            () -> new MimicryItem(new Item.Properties().rarity(Rarity.EPIC).fireResistant())
    );

    // O corte do Great Split: Horizontal (só o desenho)
    public static final Supplier<EntityType<GreatSplitEntity>> GREAT_SPLIT = ENTITIES.register(
            "great_split",
            () -> EntityType.Builder.<GreatSplitEntity>of(GreatSplitEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.5f)
                    .fireImmune()
                    .noSave()
                    .noSummon()
                    .clientTrackingRange(8)
                    .updateInterval(20)
                    .build("great_split")
    );

    // O item que estava no espaço da hotbar em que a Mimicry foi sacada (volta quando ela é guardada)
    public static final Supplier<AttachmentType<ItemStack>> MIMICRY_STASH = ATTACHMENTS.register(
            "mimicry_stash",
            () -> AttachmentType.builder(() -> ItemStack.EMPTY)
                    .serialize(ItemStack.OPTIONAL_CODEC, stack -> !stack.isEmpty())
                    .build()
    );

    // A Mimicry do dono como saiu da bigorna (encantamentos e nome); vazia = a nova
    public static final Supplier<AttachmentType<ItemStack>> MIMICRY_TEMPLATE = ATTACHMENTS.register(
            "mimicry_template",
            () -> AttachmentType.builder(() -> ItemStack.EMPTY)
                    .serialize(ItemStack.OPTIONAL_CODEC, stack -> !stack.isEmpty())
                    .copyOnDeath()
                    .build()
    );

    // gameTime em que a fraqueza de quem perdeu a armadura acaba; morrer a tira
    public static final Supplier<AttachmentType<Long>> MIST_WEAK_END = ATTACHMENTS.register(
            "mist_weak_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).build()
    );

    // O baú da Utopia Assombrada Evoluída: as 6 linhas de orbes e a de controle não cabem nos baús do Minecraft, que vão
    // até 6 linhas (a tela é a UtopiaScreen). O normal continua sendo um baú comum de 4 linhas
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(BuiltInRegistries.MENU, MeguSMPOrigins.MODID);
    public static final int EVOLVED_UTOPIA_ROWS = 7;
    public static final Supplier<MenuType<ChestMenu>> EVOLVED_UTOPIA = MENUS.register(
            "evolved_utopia",
            () -> new MenuType<>(MonarcaRegistry::clientUtopia, FeatureFlags.DEFAULT_FLAGS)
    );

    // O lado do cliente só mostra o que o servidor manda (os cliques são do UtopiaMenu, no servidor)
    private static ChestMenu clientUtopia(int containerId, Inventory inventory) {
        return new ChestMenu(EVOLVED_UTOPIA.get(), containerId, inventory, new SimpleContainer(EVOLVED_UTOPIA_ROWS * 9),
                EVOLVED_UTOPIA_ROWS);
    }

    // Os sons do Spectral Mist (arquivos em assets/megusmp_origins/sounds/monarca/; o volume de 20% fica no sounds.json)
    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(BuiltInRegistries.SOUND_EVENT, MeguSMPOrigins.MODID);
    // A armadura aparecendo, no fim da canalização
    public static final DeferredHolder<SoundEvent, SoundEvent> SPECTRAL_TRANSFORMATION = sound("monarca.spectral_transformation");
    // O Great Split: o aviso no aperto, o passo logo antes do corte e o corte
    public static final DeferredHolder<SoundEvent, SoundEvent> GREAT_SPLIT_GOODBYE = sound("monarca.great_split_goodbye");
    public static final DeferredHolder<SoundEvent, SoundEvent> GREAT_SPLIT_SLIDE = sound("monarca.great_split_slide");
    public static final DeferredHolder<SoundEvent, SoundEvent> GREAT_SPLIT_CUT = sound("monarca.great_split_cut");

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(MeguSMPOrigins.id(name)));
    }

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
        ITEMS.register(modBus);
        DATA_COMPONENTS.register(modBus);
        ATTACHMENTS.register(modBus);
        ATTRIBUTES.register(modBus);
        MENUS.register(modBus);
        SOUNDS.register(modBus);
        modBus.addListener(MonarcaRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, MONARCA);
        event.add(EntityType.PLAYER, MONARCA_EVOLVED);
        event.add(EntityType.PLAYER, MIST);
        event.add(EntityType.PLAYER, SPECTRAL_ARMOR);
    }
}
