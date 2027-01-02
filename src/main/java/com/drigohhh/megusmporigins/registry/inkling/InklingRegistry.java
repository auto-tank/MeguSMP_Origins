package com.drigohhh.megusmporigins.registry.inkling;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.block.inkling.HardInkBlock;
import com.drigohhh.megusmporigins.block.inkling.InkWallBlock;
import com.drigohhh.megusmporigins.block.inkling.InkWallCoverBlock;
import com.drigohhh.megusmporigins.block.inkling.InkWallCoverBlockEntity;
import com.drigohhh.megusmporigins.entity.inkling.InkBallEntity;
import com.drigohhh.megusmporigins.entity.inkling.InkBeastEntity;
import com.drigohhh.megusmporigins.entity.inkling.InkSoldierEntity;
import com.drigohhh.megusmporigins.entity.inkling.InkWaveEntity;
import com.mojang.serialization.Codec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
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
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

// Registros dos Inklings (Escurecer: a área de tinta e as cinco opções dela; Fusão à Tinta; Corpo de Tinta)
public class InklingRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, MeguSMPOrigins.MODID);
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MeguSMPOrigins.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MeguSMPOrigins.MODID);

    // ===== Atributos (sincronizados) =====

    // Marca de quem é Inkling (power escondido inklings/marca)
    public static final DeferredHolder<Attribute, Attribute> INKLING = flag("inkling", 1.0);
    // A Fusão à Tinta (InkFusion): 1 = quem manda no corpo, 2 = quem está dentro da sombra dele
    public static final DeferredHolder<Attribute, Attribute> INK_FUSION = flag("ink_fusion", 2.0);

    private static DeferredHolder<Attribute, Attribute> flag(String name, double max) {
        return ATTRIBUTES.register(name,
                () -> new RangedAttribute("attribute.megusmp_origins." + name, 0.0, 0.0, max).setSyncable(true));
    }

    // ===== Salvos com o jogador (gameTimes: também em StoredTimes) =====

    public static final Supplier<AttachmentType<Long>> TSUNAMI_COOLDOWN_END = time("ink_tsunami_cooldown_end");
    public static final Supplier<AttachmentType<Long>> FUSION_COOLDOWN_END = time("ink_fusion_cooldown_end");
    // Até quando ele leva 5x o dano, depois de cair fundido
    public static final Supplier<AttachmentType<Long>> WEAK_END = time("ink_weak_end");

    private static Supplier<AttachmentType<Long>> time(String name) {
        return ATTACHMENTS.register(name,
                () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).copyOnDeath().build());
    }

    // ===== Blocos (nenhum tem item: só a skill os põe, e eles mesmos se desfazem) =====

    // A parede da zona fechada: nada a quebra além dos socos contados pelo InkWalls
    public static final DeferredBlock<InkWallBlock> INK_WALL =
            BLOCKS.register("parede_de_tinta", () -> new InkWallBlock(wall()));
    // A mesma parede, por cima de uma planta: lembra qual era, para devolver
    public static final DeferredBlock<InkWallCoverBlock> INK_WALL_COVER =
            BLOCKS.register("parede_de_tinta_sobreposta", () -> new InkWallCoverBlock(wall()));
    // A tinta que endurece por cima da lava
    public static final DeferredBlock<HardInkBlock> HARD_INK =
            BLOCKS.register("tinta_endurecida", () -> new HardInkBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLACK).strength(-1.0f, 3_600_000.0f).sound(SoundType.SLIME_BLOCK)
                    .noLootTable().pushReaction(PushReaction.BLOCK).isValidSpawn((state, level, pos, type) -> false)));

    public static final Supplier<BlockEntityType<InkWallCoverBlockEntity>> INK_WALL_COVER_ENTITY =
            BLOCK_ENTITIES.register("parede_de_tinta_sobreposta",
                    () -> BlockEntityType.Builder.of(InkWallCoverBlockEntity::new, INK_WALL_COVER.get()).build(null));

    private static BlockBehaviour.Properties wall() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(-1.0f, 3_600_000.0f)
                .sound(SoundType.SLIME_BLOCK).noLootTable().noOcclusion().dynamicShape()
                .pushReaction(PushReaction.BLOCK)
                .isValidSpawn((state, level, pos, type) -> false)
                .isRedstoneConductor((state, level, pos) -> false)
                .isSuffocating((state, level, pos) -> false)
                .isViewBlocking((state, level, pos) -> false);
    }

    // ===== Entidades (nenhuma é salva com o mundo) =====

    public static final Supplier<EntityType<InkWaveEntity>> INK_WAVE = ENTITIES.register("ink_wave",
            () -> EntityType.Builder.<InkWaveEntity>of(InkWaveEntity::new, MobCategory.MISC)
                    .sized(1.0f, 1.0f).noSave().fireImmune().clientTrackingRange(10).updateInterval(1)
                    .build("ink_wave"));
    public static final Supplier<EntityType<InkSoldierEntity>> INK_SOLDIER = ENTITIES.register("ink_soldier",
            () -> EntityType.Builder.<InkSoldierEntity>of(InkSoldierEntity::new, MobCategory.MISC)
                    .sized(0.6f, 1.8f).eyeHeight(1.62f).noSave().clientTrackingRange(8).updateInterval(2)
                    .build("ink_soldier"));
    public static final Supplier<EntityType<InkBeastEntity>> INK_SNOWMAN = beast("ink_snowman", 0.7f, 1.9f, 1.7f);
    public static final Supplier<EntityType<InkBeastEntity>> INK_GHAST = beast("ink_ghast", 1.8f, 1.8f, 1.0f);
    public static final Supplier<EntityType<InkBeastEntity>> INK_DRAGON = beast("ink_dragon", 2.4f, 1.1f, 0.7f);
    public static final Supplier<EntityType<InkBallEntity>> INK_BALL = ENTITIES.register("ink_ball",
            () -> EntityType.Builder.<InkBallEntity>of(InkBallEntity::new, MobCategory.MISC)
                    .sized(0.35f, 0.35f).noSave().clientTrackingRange(6).updateInterval(2).build("ink_ball"));

    private static Supplier<EntityType<InkBeastEntity>> beast(String name, float width, float height, float eyes) {
        return ENTITIES.register(name, () -> EntityType.Builder.<InkBeastEntity>of(InkBeastEntity::new, MobCategory.MISC)
                .sized(width, height).eyeHeight(eyes).noSave().clientTrackingRange(8).updateInterval(2).build(name));
    }

    // data/megusmp_origins/damage_type/ink_tsunami.json
    public static final ResourceKey<DamageType> TSUNAMI_DAMAGE =
            ResourceKey.create(Registries.DAMAGE_TYPE, MeguSMPOrigins.id("ink_tsunami"));

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        ATTACHMENTS.register(modBus);
        ENTITIES.register(modBus);
        BLOCKS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        modBus.addListener(InklingRegistry::onAttributeModification);
        modBus.addListener(InklingRegistry::onAttributeCreation);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, INKLING);
        event.add(EntityType.PLAYER, INK_FUSION);
    }

    private static void onAttributeCreation(EntityAttributeCreationEvent event) {
        event.put(INK_SOLDIER.get(), InkSoldierEntity.createAttributes().build());
        event.put(INK_SNOWMAN.get(), InkBeastEntity.createAttributes().build());
        event.put(INK_GHAST.get(), InkBeastEntity.createAttributes().build());
        event.put(INK_DRAGON.get(), InkBeastEntity.createAttributes().build());
    }
}
