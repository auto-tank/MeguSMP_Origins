package com.drigohhh.megusmporigins.registry.abysswalker;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.abysswalker.AbyssVeil;
import com.drigohhh.megusmporigins.abysswalker.AnchorPoint;
import com.drigohhh.megusmporigins.abysswalker.ReturnPoint;
import com.drigohhh.megusmporigins.block.abysswalker.RiftAnchorBlock;
import com.drigohhh.megusmporigins.block.abysswalker.RiftAnchorBlockEntity;
import com.drigohhh.megusmporigins.entity.abysswalker.RiftPortalEntity;
import com.drigohhh.megusmporigins.item.abysswalker.VoidKeyItem;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.EffectCure;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

// Registros do Abysswalker (Riftwalk, Abyss Veil, Rift Anchor, The Hollow e Void Key; no Evoluído, o Abyssal Invitation e
// o Hollow Break)
public class AbysswalkerRegistry {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, MeguSMPOrigins.MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MeguSMPOrigins.MODID);
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);

    // Marca de quem é Abysswalker: o power escondido data/megusmp_origins/powers/abysswalker/marca_do_abismo.json dá +1 com
    // neoorigins:attribute_modifier (como as marcas do Sculk Demon). É assim que o MeguSMP Origins sabe a origin do jogador
    // sem depender do código do NeoOrigins (usada para travar o craft da Void Key, ver VoidKeyCrafting).
    public static final DeferredHolder<Attribute, Attribute> ABYSSWALKER = ATTRIBUTES.register(
            "abysswalker",
            () -> new RangedAttribute("attribute.megusmp_origins.abysswalker", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // 1 = Abysswalker Evoluído (o power escondido abysswalker/evoluido): o Abyssal Invitation e o Hollow Break conferem
    public static final DeferredHolder<Attribute, Attribute> ABYSSWALKER_EVOLVED = ATTRIBUTES.register(
            "abysswalker_evolved",
            () -> new RangedAttribute("attribute.megusmp_origins.abysswalker_evolved", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // Combustível do Abyss Veil, em ticks (até 30s). O valor base é a reserva: fica salvo com o jogador e chega ao
    // cliente (barra acima da fome) pela sincronização normal de atributos, como as almas do Sculk Demon.
    public static final int VEIL_FUEL_CAP = AbyssVeil.MAX_FUEL_TICKS;
    public static final DeferredHolder<Attribute, Attribute> VEIL_FUEL = ATTRIBUTES.register(
            "veil_fuel",
            () -> new RangedAttribute("attribute.megusmp_origins.veil_fuel", 0.0, 0.0, VEIL_FUEL_CAP).setSyncable(true)
    );

    // 1 = pode subir na cabeça de um aliado (abysswalker/HeadPerch). Vem do power abysswalker/carona; serve a qualquer
    // origin que ganhe esse power
    public static final DeferredHolder<Attribute, Attribute> HEAD_PERCH = ATTRIBUTES.register(
            "head_perch",
            () -> new RangedAttribute("attribute.megusmp_origins.head_perch", 0.0, 0.0, 1.0)
    );

    public static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(BuiltInRegistries.MOB_EFFECT, MeguSMPOrigins.MODID);

    // Marca de quem está no Abyss Veil: o power fora_do_rascunho_ocultar (NeoOrigins) esconde quem tem este efeito ou
    // o do Fora do Rascunho, e o cliente usa o efeito para pintar o mundo de roxo. Só o AbyssVeil tira: leite não cura.
    public static final DeferredHolder<MobEffect, MobEffect> ABYSS_VEIL = EFFECTS.register(
            "abyss_veil",
            () -> new MobEffect(MobEffectCategory.NEUTRAL, 0x8C3FD9) {
                @Override
                public void fillEffectCures(Set<EffectCure> cures, MobEffectInstance effectInstance) {
                }
            }
    );

    // Quem está preso na arena do Hollow Break (ver EnderLock). Dura o tempo que falta da arena, então o relógio do efeito
    // é o relógio dela. Só o HollowBreak tira: leite não cura.
    public static final DeferredHolder<MobEffect, MobEffect> ENDER_LOCK = EFFECTS.register(
            "ender_lock",
            () -> new MobEffect(MobEffectCategory.HARMFUL, 0x5B1FA8) {
                @Override
                public void fillEffectCures(Set<EffectCure> cures, MobEffectInstance effectInstance) {
                }
            }
    );

    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MeguSMPOrigins.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MeguSMPOrigins.MODID);

    // A fenda aberta pelo Riftwalk: só partículas, desenhadas pelo servidor
    public static final Supplier<EntityType<RiftPortalEntity>> RIFT_PORTAL = ENTITIES.register(
            "rift_portal",
            () -> EntityType.Builder.<RiftPortalEntity>of(RiftPortalEntity::new, MobCategory.MISC)
                    .sized(2.0f, 3.0f)
                    .fireImmune()
                    .clientTrackingRange(8)
                    .updateInterval(20)
                    .build("rift_portal")
    );

    // Para onde o portal do Ponto Zero devolve quem está no The Hollow: a última posição do jogador no Overworld, no
    // Nether ou no End, e a lista das outras dimensões por onde passou desde então (salvas com o jogador e mantidas ao
    // morrer). Chegando a uma das três, só ela fica guardada.
    // O valor padrão nunca é usado: TheHollow checa hasData.
    public static final Supplier<AttachmentType<ReturnPoint>> RETURN_POINT = ATTACHMENTS.register(
            "hollow_return_point",
            () -> AttachmentType.builder(() -> new ReturnPoint(Level.OVERWORLD, Vec3.ZERO, 0, 0, List.of()))
                    .serialize(ReturnPoint.CODEC)
                    .copyOnDeath()
                    .build()
    );

    // Âncora do Rift Anchor: bloco sem item e sem drop, só colocado pela skill
    public static final DeferredBlock<RiftAnchorBlock> RIFT_ANCHOR = BLOCKS.register(
            "rift_anchor",
            () -> new RiftAnchorBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_PURPLE)
                    .strength(0.3f)
                    .sound(SoundType.GLASS)
                    .noOcclusion()
                    .noLootTable()
                    .pushReaction(PushReaction.BLOCK)
                    .isValidSpawn(Blocks::never))
    );

    public static final Supplier<BlockEntityType<RiftAnchorBlockEntity>> RIFT_ANCHOR_ENTITY = BLOCK_ENTITIES.register(
            "rift_anchor",
            () -> BlockEntityType.Builder.of(RiftAnchorBlockEntity::new, RIFT_ANCHOR.get()).build(null)
    );

    // Âncora ativa do Abysswalker (salva com o jogador e mantida ao morrer). Como no RETURN_POINT, o valor padrão
    // nunca é usado: RiftAnchor checa hasData.
    public static final Supplier<AttachmentType<AnchorPoint>> ANCHOR = ATTACHMENTS.register(
            "rift_anchor",
            () -> AttachmentType.builder(() -> new AnchorPoint(Level.OVERWORLD, BlockPos.ZERO, 0))
                    .serialize(AnchorPoint.CODEC)
                    .copyOnDeath()
                    .build()
    );

    // gameTime em que a recarga de cada skill termina. Fica salva com o jogador (no mundo dele), então sobrevive a
    // sair e entrar, a reiniciar o servidor e à morte, e não se mistura entre mundos diferentes no singleplayer.
    public static final Supplier<AttachmentType<Long>> RIFTWALK_COOLDOWN_END = cooldownEnd("riftwalk_cooldown_end");
    public static final Supplier<AttachmentType<Long>> RIFT_ANCHOR_COOLDOWN_END = cooldownEnd("rift_anchor_cooldown_end");
    public static final Supplier<AttachmentType<Long>> ABYSS_VEIL_COOLDOWN_END = cooldownEnd("abyss_veil_cooldown_end");
    public static final Supplier<AttachmentType<Long>> HOLLOW_BREAK_COOLDOWN_END = cooldownEnd("hollow_break_cooldown_end");
    // Este guarda o uso, e não o fim: a recarga é sempre a mesma
    public static final Supplier<AttachmentType<Long>> ABYSSAL_INVITATION_USED = cooldownEnd("abyssal_invitation_used");

    private static Supplier<AttachmentType<Long>> cooldownEnd(String name) {
        return ATTACHMENTS.register(name,
                () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).copyOnDeath().build());
    }

    // Void Key: visual da Chave Sinistra das Provações (vanilla) com brilho de encantada; só o Abysswalker crafta
    // (receita em data/megusmp_origins/recipe/void_key.json; a trava fica em VoidKeyCrafting)
    public static final DeferredItem<VoidKeyItem> VOID_KEY = ITEMS.register(
            "void_key",
            () -> new VoidKeyItem(new Item.Properties().rarity(Rarity.EPIC))
    );

    // A música da arena do Hollow Break (arquivo em assets/megusmp_origins/sounds/abysswalker/; o volume de 25% fica no
    // sounds.json). Quem toca é o cliente de cada um na arena (HollowArenaMusic)
    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(BuiltInRegistries.SOUND_EVENT, MeguSMPOrigins.MODID);
    public static final DeferredHolder<SoundEvent, SoundEvent> HOLLOW_BREAK_MUSIC = SOUNDS.register(
            "abysswalker.hollow_break_music",
            () -> SoundEvent.createVariableRangeEvent(MeguSMPOrigins.id("abysswalker.hollow_break_music")));

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
        ATTACHMENTS.register(modBus);
        BLOCKS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        ITEMS.register(modBus);
        ATTRIBUTES.register(modBus);
        EFFECTS.register(modBus);
        SOUNDS.register(modBus);
        modBus.addListener(AbysswalkerRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, ABYSSWALKER);
        event.add(EntityType.PLAYER, ABYSSWALKER_EVOLVED);
        event.add(EntityType.PLAYER, VEIL_FUEL);
        event.add(EntityType.PLAYER, HEAD_PERCH);
    }
}
