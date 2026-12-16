package com.drigohhh.megusmporigins.registry.darkslayer;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.darkslayer.BladeRingEntity;
import com.drigohhh.megusmporigins.entity.darkslayer.IllusoryBladeEntity;
import com.drigohhh.megusmporigins.entity.darkslayer.JudgementCutEntity;
import com.drigohhh.megusmporigins.entity.darkslayer.YamatoPortalEntity;
import com.drigohhh.megusmporigins.item.darkslayer.YamatoItem;
import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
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

// Registros do Dark Slayer: a Yamato, as Lâminas Ilusórias (a arremessada e o anel), o Judgement Cut e o Portal da
// Yamato
public class DarkSlayerRegistry {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MeguSMPOrigins.MODID);
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);
    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, MeguSMPOrigins.MODID);

    // Marca da origem (power megusmp_origins:dark_slayer/marca, neoorigins:attribute_modifier escondido). Sincronizado: o
    // cliente sabe sozinho quando mostrar o espaço da Yamato e a bainha na cintura.
    public static final DeferredHolder<Attribute, Attribute> DARK_SLAYER = ATTRIBUTES.register(
            "dark_slayer",
            () -> new RangedAttribute("attribute.megusmp_origins.dark_slayer", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // A Yamato: só existe como item na mão do dono, desembainhada (ver Yamato). Na bainha ela fica no espaço
    // exclusivo, que é virtual.
    public static final DeferredItem<YamatoItem> YAMATO = ITEMS.register(
            "yamato",
            () -> new YamatoItem(new Item.Properties().rarity(Rarity.EPIC).fireResistant())
    );

    // A Yamato na bainha (o desenho do espaço exclusivo e da cintura): troca o modelo pelo yamato_sheathed
    public static final Supplier<DataComponentType<Boolean>> SHEATHED = DATA_COMPONENTS.registerComponentType(
            "sheathed",
            builder -> builder.persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL)
    );

    // Lâmina Ilusória arremessada: aparece no ombro, voa reta até 24 blocos e crava no alvo (a marca do teleporte)
    public static final Supplier<EntityType<IllusoryBladeEntity>> ILLUSORY_BLADE = ENTITIES.register(
            "illusory_blade",
            () -> EntityType.Builder.<IllusoryBladeEntity>of(IllusoryBladeEntity::new, MobCategory.MISC)
                    .sized(0.3f, 0.3f)
                    .fireImmune()
                    .noSummon()
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .build("illusory_blade")
    );

    // O anel de 9 lâminas girando em volta do Dark Slayer (segurar a tecla da Lâmina Ilusória)
    public static final Supplier<EntityType<BladeRingEntity>> BLADE_RING = ENTITIES.register(
            "blade_ring",
            () -> EntityType.Builder.<BladeRingEntity>of(BladeRingEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.5f)
                    .fireImmune()
                    .noSummon()
                    .clientTrackingRange(8)
                    .updateInterval(2)
                    .build("blade_ring")
    );

    // A distorção de cortes do Judgement Cut, no ponto mirado (só o desenho: o dano é dado na hora, ver JudgementCut)
    public static final Supplier<EntityType<JudgementCutEntity>> JUDGEMENT_CUT = ENTITIES.register(
            "judgement_cut",
            () -> EntityType.Builder.<JudgementCutEntity>of(JudgementCutEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.5f)
                    .fireImmune()
                    .noSummon()
                    .clientTrackingRange(8)
                    .updateInterval(20)
                    .build("judgement_cut")
    );

    // O corte no espaço do Portal da Yamato (e o de chegada, só o desenho, do outro lado)
    public static final Supplier<EntityType<YamatoPortalEntity>> YAMATO_PORTAL = ENTITIES.register(
            "yamato_portal",
            () -> EntityType.Builder.<YamatoPortalEntity>of(YamatoPortalEntity::new, MobCategory.MISC)
                    .sized(1.0f, 2.8f)
                    .fireImmune()
                    .noSummon()
                    .clientTrackingRange(8)
                    .updateInterval(20)
                    .build("yamato_portal")
    );

    // O item que estava no espaço da hotbar quando a Yamato foi sacada: volta para lá quando ela volta para a bainha. Fica
    // salvo com o jogador só para não se perder se o servidor cair com ela na mão (ver Yamato.onLoggedIn).
    public static final Supplier<AttachmentType<ItemStack>> STASH = ATTACHMENTS.register(
            "yamato_stash",
            () -> AttachmentType.builder(() -> ItemStack.EMPTY)
                    .serialize(ItemStack.OPTIONAL_CODEC, stack -> !stack.isEmpty())
                    .build()
    );

    // A Yamato como ela ficou na bigorna (encantamentos de espada, nome): a que sai da bainha dali em diante. Vazia = a
    // nova. Salva com o jogador e mantida ao morrer, como a da Ignidraco.
    public static final Supplier<AttachmentType<ItemStack>> TEMPLATE = ATTACHMENTS.register(
            "yamato_template",
            () -> AttachmentType.builder(() -> ItemStack.EMPTY)
                    .serialize(ItemStack.OPTIONAL_CODEC, stack -> !stack.isEmpty())
                    .copyOnDeath()
                    .build()
    );

    // gameTime do último uso de cada skill (0 = nunca), para as recargas feitas pelo MeguSMP Origins (ver SkillClocks). Salvos
    // com o jogador e mantidos ao morrer: sair do jogo ou morrer não zera a recarga.
    public static final Supplier<AttachmentType<Long>> PORTAL_USED = usedAttachment("yamato_portal_used");
    public static final Supplier<AttachmentType<Long>> JUDGEMENT_CUT_USED = usedAttachment("judgement_cut_used");
    public static final Supplier<AttachmentType<Long>> TRICK_USED = usedAttachment("trickster_used");
    public static final Supplier<AttachmentType<Long>> RING_USED = usedAttachment("blade_ring_used");
    public static final Supplier<AttachmentType<Long>> BLADE_TELEPORT_USED = usedAttachment("blade_teleport_used");

    private static Supplier<AttachmentType<Long>> usedAttachment(String name) {
        return ATTACHMENTS.register(name,
                () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, used -> used != 0L).copyOnDeath().build());
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        ENTITIES.register(modBus);
        ATTRIBUTES.register(modBus);
        ATTACHMENTS.register(modBus);
        DATA_COMPONENTS.register(modBus);
        modBus.addListener(DarkSlayerRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, DARK_SLAYER);
    }
}
