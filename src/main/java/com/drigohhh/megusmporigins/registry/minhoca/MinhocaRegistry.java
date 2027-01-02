package com.drigohhh.megusmporigins.registry.minhoca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.block.minhoca.CatalystBlock;
import com.drigohhh.megusmporigins.block.minhoca.CatalystBlockEntity;
import com.drigohhh.megusmporigins.entity.minhoca.InfernalWormEntity;
import com.drigohhh.megusmporigins.item.minhoca.CatalystItem;
import com.drigohhh.megusmporigins.minhoca.CatalystTier;
import com.drigohhh.megusmporigins.minhoca.WormStage;
import com.mojang.serialization.Codec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

// Registros da Minhoca Cósmica (Adaptar..., o Instinto de cada forma, Quanto maiores forem... e os catalisadores)
public class MinhocaRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, MeguSMPOrigins.MODID);
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MeguSMPOrigins.MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MeguSMPOrigins.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(BuiltInRegistries.SOUND_EVENT, MeguSMPOrigins.MODID);

    // ===== Atributos (todos sincronizados: é por eles que os clientes sabem de tudo) =====

    // Marca de quem é Minhoca Cósmica (power escondido minhoca_cosmica/marca)
    public static final DeferredHolder<Attribute, Attribute> COSMIC_WORM = flag("cosmic_worm", 1.0);
    // A forma atual (a ordem de WormForm). Modificador temporário: a forma salva é o attachment FORM
    public static final DeferredHolder<Attribute, Attribute> WORM_FORM = flag("worm_form", 16.0);
    // Quantos segmentos a cauda já ganhou (WormStage)
    public static final DeferredHolder<Attribute, Attribute> WORM_TAIL = flag("worm_tail", WormStage.MAX);
    // O quanto a forma está "no lugar dela", de 0 a 1: na Cósmica, o ímpeto da corrida; na Infernal, 1 no calor; na
    // Espacial, 1 no domínio de um catalisador ou na tempestade
    public static final DeferredHolder<Attribute, Attribute> WORM_POWER = flag("worm_power", 1.0);
    // 1 = debaixo da terra (forma Deserta)
    public static final DeferredHolder<Attribute, Attribute> WORM_BURROWED = flag("worm_burrowed", 1.0);
    // 1 = o nome em cima da cabeça some (client/WormClient)
    public static final DeferredHolder<Attribute, Attribute> WORM_NAMELESS = flag("worm_nameless", 1.0);

    private static DeferredHolder<Attribute, Attribute> flag(String name, double max) {
        return ATTRIBUTES.register(name,
                () -> new RangedAttribute("attribute.megusmp_origins." + name, 0.0, 0.0, max).setSyncable(true));
    }

    // ===== Salvos com o jogador =====

    // A forma em que ele está. Não passa pela morte: ele renasce na Cósmica, a forma com que nasceu
    public static final Supplier<AttachmentType<Integer>> FORM = ATTACHMENTS.register("worm_form",
            () -> AttachmentType.builder(() -> 0).serialize(Codec.INT).build());
    // gameTime em que dá para trocar de forma de novo (a recarga que todas dividem)
    public static final Supplier<AttachmentType<Long>> ADAPT_COOLDOWN_END = ATTACHMENTS.register("worm_adapt_cooldown_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).copyOnDeath().build());
    // O toque escolhido na forma Deserta (DesertTouch): 0 = nenhum ainda
    public static final Supplier<AttachmentType<Integer>> TOUCH = ATTACHMENTS.register("worm_touch",
            () -> AttachmentType.builder(() -> 0).serialize(Codec.INT).copyOnDeath().build());
    // Já ganhou o catalisador com que toda Minhoca Cósmica nasce
    public static final Supplier<AttachmentType<Boolean>> GOT_CATALYST = ATTACHMENTS.register("worm_got_catalyst",
            () -> AttachmentType.builder(() -> false).serialize(Codec.BOOL).copyOnDeath().build());

    // ===== Catalisadores =====

    public static final DeferredBlock<CatalystBlock> CATALYST = catalyst("catalisador_espacial", CatalystTier.NORMAL);
    public static final DeferredBlock<CatalystBlock> IMPROVED_CATALYST = catalyst("catalisador_melhorado", CatalystTier.IMPROVED);
    public static final DeferredBlock<CatalystBlock> COMPLETE_CATALYST = catalyst("catalisador_completo", CatalystTier.COMPLETE);

    public static final DeferredItem<CatalystItem> CATALYST_ITEM = catalystItem(CATALYST, Rarity.UNCOMMON);
    public static final DeferredItem<CatalystItem> IMPROVED_CATALYST_ITEM = catalystItem(IMPROVED_CATALYST, Rarity.RARE);
    public static final DeferredItem<CatalystItem> COMPLETE_CATALYST_ITEM = catalystItem(COMPLETE_CATALYST, Rarity.EPIC);

    public static final Supplier<BlockEntityType<CatalystBlockEntity>> CATALYST_ENTITY = BLOCK_ENTITIES.register(
            "catalisador_espacial",
            () -> BlockEntityType.Builder.of(CatalystBlockEntity::new, CATALYST.get(), IMPROVED_CATALYST.get(),
                    COMPLETE_CATALYST.get()).build(null));

    // Nada o destrói além de um jogador: a resistência é a da rocha-mãe (explosões), fogo e líquidos não passam por ele e
    // pistão não o empurra. Na mão, quebra em uns 4s
    private static DeferredBlock<CatalystBlock> catalyst(String name, CatalystTier tier) {
        return BLOCKS.register(name, () -> new CatalystBlock(tier, BlockBehaviour.Properties.of()
                .mapColor(MapColor.COLOR_PURPLE)
                .strength(2.5f, 3_600_000.0f)
                .sound(SoundType.AMETHYST)
                .lightLevel(state -> state.getValue(CatalystBlock.ACTIVE) ? 10 : 3)
                .noOcclusion()
                .forceSolidOn()
                .noLootTable()
                .pushReaction(PushReaction.BLOCK)
                .isValidSpawn(Blocks::never)));
    }

    private static DeferredItem<CatalystItem> catalystItem(DeferredBlock<CatalystBlock> block, Rarity rarity) {
        return ITEMS.register(block.getId().getPath(),
                () -> new CatalystItem(block.get(), new Item.Properties().stacksTo(16).fireResistant().rarity(rarity)));
    }

    // Por onde a forma Deserta passa (data/megusmp_origins/tags/block/minhoca_escavavel.json): terra, areia, pedra e o
    // resto que o mundo gera, mas nada que alguém constrói
    public static final TagKey<Block> DIGGABLE = TagKey.create(Registries.BLOCK, MeguSMPOrigins.id("minhoca_escavavel"));

    // ===== As minhocas da forma Infernal =====

    public static final Supplier<EntityType<InfernalWormEntity>> SMALL_WORM = ENTITIES.register("infernal_small_worm",
            () -> EntityType.Builder.<InfernalWormEntity>of(InfernalWormEntity::new, MobCategory.MISC)
                    .sized(0.6f, 0.6f).eyeHeight(0.35f).noSave().clientTrackingRange(8).updateInterval(2)
                    .build("infernal_small_worm"));
    public static final Supplier<EntityType<InfernalWormEntity>> MEDIUM_WORM = ENTITIES.register("infernal_medium_worm",
            () -> EntityType.Builder.<InfernalWormEntity>of(InfernalWormEntity::new, MobCategory.MISC)
                    .sized(0.95f, 0.95f).eyeHeight(0.55f).noSave().fireImmune().clientTrackingRange(8).updateInterval(2)
                    .build("infernal_medium_worm"));

    // ===== Sons (assets/megusmp_origins/sounds.json; os áudios são do jogador da ficha) =====

    public static final DeferredHolder<SoundEvent, SoundEvent> TRAMPLE = sound("trample");
    public static final DeferredHolder<SoundEvent, SoundEvent> REDUCTION_READY = sound("reduction_ready");
    public static final DeferredHolder<SoundEvent, SoundEvent> REDUCTION_HIT = sound("reduction_hit");
    public static final DeferredHolder<SoundEvent, SoundEvent> COSMIC_DEATH = sound("cosmic_death");
    public static final DeferredHolder<SoundEvent, SoundEvent> AQUATIC_SENSE = sound("aquatic_sense");
    public static final DeferredHolder<SoundEvent, SoundEvent> AQUATIC_HURT = sound("aquatic_hurt");
    public static final DeferredHolder<SoundEvent, SoundEvent> DESERT_SENSE = sound("desert_sense");
    public static final DeferredHolder<SoundEvent, SoundEvent> DESERT_DEATH = sound("desert_death");
    public static final DeferredHolder<SoundEvent, SoundEvent> BIG_HURT = sound("big_hurt");
    public static final DeferredHolder<SoundEvent, SoundEvent> BIG_DEATH = sound("big_death");
    public static final DeferredHolder<SoundEvent, SoundEvent> MEDIUM_HURT = sound("medium_hurt");
    public static final DeferredHolder<SoundEvent, SoundEvent> MEDIUM_DEATH = sound("medium_death");
    public static final DeferredHolder<SoundEvent, SoundEvent> SMALL_HURT = sound("small_hurt");
    public static final DeferredHolder<SoundEvent, SoundEvent> SMALL_DEATH = sound("small_death");
    public static final DeferredHolder<SoundEvent, SoundEvent> CATALYST_PLACE = sound("catalyst_place");
    public static final DeferredHolder<SoundEvent, SoundEvent> CATALYST_BREAK = sound("catalyst_break");
    public static final DeferredHolder<SoundEvent, SoundEvent> LIGHTNING = sound("lightning");
    public static final DeferredHolder<SoundEvent, SoundEvent> STORM_BEGIN = sound("storm_begin");
    public static final DeferredHolder<SoundEvent, SoundEvent> STORM_END = sound("storm_end");
    public static final DeferredHolder<SoundEvent, SoundEvent> SPATIAL_DEATH = sound("spatial_death");

    private static DeferredHolder<SoundEvent, SoundEvent> sound(String name) {
        return SOUNDS.register("minhoca_cosmica." + name,
                () -> SoundEvent.createVariableRangeEvent(MeguSMPOrigins.id("minhoca_cosmica." + name)));
    }

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        ATTACHMENTS.register(modBus);
        ENTITIES.register(modBus);
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        SOUNDS.register(modBus);
        modBus.addListener(MinhocaRegistry::onAttributeModification);
        modBus.addListener(MinhocaRegistry::onAttributeCreation);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, COSMIC_WORM);
        event.add(EntityType.PLAYER, WORM_FORM);
        event.add(EntityType.PLAYER, WORM_TAIL);
        event.add(EntityType.PLAYER, WORM_POWER);
        event.add(EntityType.PLAYER, WORM_BURROWED);
        event.add(EntityType.PLAYER, WORM_NAMELESS);
    }

    private static void onAttributeCreation(EntityAttributeCreationEvent event) {
        event.put(SMALL_WORM.get(), InfernalWormEntity.createAttributes().build());
        event.put(MEDIUM_WORM.get(), InfernalWormEntity.createAttributes().build());
    }
}
