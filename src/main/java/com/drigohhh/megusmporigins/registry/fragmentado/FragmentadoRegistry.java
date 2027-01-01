package com.drigohhh.megusmporigins.registry.fragmentado;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.fragmentado.FragmentedRemainsEntity;
import com.drigohhh.megusmporigins.fragmentado.DefragmentationEffect;
import com.drigohhh.megusmporigins.item.fragmentado.ArayashikiItem;
import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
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

// Registros do Fragmentado (a base das classes de fantasma). A skill 1 dele é o Poltergeist, a mesma do Phantom
// Fantasia, com os registros em PhantomFantasiaRegistry. No Evoluído: a Arayashiki (Arayashiki), a Muga, o
// Defragmentation e os restos de quem foi fragmentado.
public class FragmentadoRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MeguSMPOrigins.MODID);
    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);
    public static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(BuiltInRegistries.MOB_EFFECT, MeguSMPOrigins.MODID);
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, MeguSMPOrigins.MODID);

    // Marca da forma espectral: a passiva Composição Fantasmagórica (das duas origens) dá +1 com
    // neoorigins:attribute_modifier (como a marca do Abysswalker). Por ser sincronizada, todos os clientes sabem quem
    // a tem (para desenhá-lo translúcido).
    public static final DeferredHolder<Attribute, Attribute> FRAGMENTADO = ATTRIBUTES.register(
            "fragmentado",
            () -> new RangedAttribute("attribute.megusmp_origins.fragmentado", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // Marca da passiva Remendo de Alma (só do Fragmentado): o power data/megusmp_origins/powers/fragmentado/remendo_de_alma.json
    // dá +1. Só o servidor usa (SoulMend).
    public static final DeferredHolder<Attribute, Attribute> SOUL_MEND = ATTRIBUTES.register(
            "soul_mend",
            () -> new RangedAttribute("attribute.megusmp_origins.soul_mend", 0.0, 0.0, 1.0)
    );

    // Marca do Fragmentado Evoluído (tier 1): o power escondido data/megusmp_origins/powers/fragmentado/evoluido.json dá +1.
    // Sincronizada, como a da forma espectral
    public static final DeferredHolder<Attribute, Attribute> FRAGMENTADO_EVOLVED = ATTRIBUTES.register(
            "fragmentado_evolved",
            () -> new RangedAttribute("attribute.megusmp_origins.fragmentado_evolved", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // ===== Evoluído: a Arayashiki =====

    // Muga (無我), a ausência de eu: 0 = ele inteiro, 100 = apagado. O valor base guarda (salvo com o jogador e
    // sincronizado para a barra, MugaBarHud)
    public static final double MAX_MUGA = 100.0;
    public static final DeferredHolder<Attribute, Attribute> MUGA = ATTRIBUTES.register(
            "muga",
            () -> new RangedAttribute("attribute.megusmp_origins.muga", 0.0, 0.0, MAX_MUGA).setSyncable(true)
    );

    // A Arayashiki desembainhada: modificador temporário e sincronizado (o cliente mostra o estado no espaço dela)
    public static final DeferredHolder<Attribute, Attribute> UNSHEATHED = ATTRIBUTES.register(
            "arayashiki_unsheathed",
            () -> new RangedAttribute("attribute.megusmp_origins.arayashiki_unsheathed", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // A espada: a Espada de Netherite com brilho de encantamento (placeholder), só na mão do dono
    public static final DeferredItem<ArayashikiItem> ARAYASHIKI = ITEMS.register(
            "arayashiki",
            () -> new ArayashikiItem(new Item.Properties().rarity(Rarity.EPIC).fireResistant())
    );

    // Na pilha da mão: desembainhada (o cliente sabe pelo item se ela bloqueia ou solta o Erasing)
    public static final Supplier<DataComponentType<Boolean>> UNSHEATHED_BLADE = DATA_COMPONENTS.registerComponentType(
            "arayashiki_unsheathed",
            builder -> builder.persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL)
    );

    // O item que estava no espaço da hotbar em que ela foi sacada (volta quando ela é guardada)
    public static final Supplier<AttachmentType<ItemStack>> STASH = ATTACHMENTS.register(
            "arayashiki_stash",
            () -> AttachmentType.builder(() -> ItemStack.EMPTY)
                    .serialize(ItemStack.OPTIONAL_CODEC, stack -> !stack.isEmpty())
                    .build()
    );

    // A Arayashiki do dono como saiu da bigorna (encantamentos e nome); vazia = a nova
    public static final Supplier<AttachmentType<ItemStack>> TEMPLATE = ATTACHMENTS.register(
            "arayashiki_template",
            () -> AttachmentType.builder(() -> ItemStack.EMPTY)
                    .serialize(ItemStack.OPTIONAL_CODEC, stack -> !stack.isEmpty())
                    .copyOnDeath()
                    .build()
    );

    // gameTime do último Erasing me Erasing you (a recarga conta daí); 0 = nunca
    public static final Supplier<AttachmentType<Long>> ERASING_USED = ATTACHMENTS.register(
            "erasing_used",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).copyOnDeath().build()
    );

    // Defragmentation: o que o Erasing me Erasing you deixa em quem atinge (ver Defragmentation)
    public static final DeferredHolder<MobEffect, MobEffect> DEFRAGMENTATION = EFFECTS.register("defragmentation",
            DefragmentationEffect::new);

    // Os restos de quem foi fragmentado pela Arayashiki: só visual, some sozinho (ver FragmentedRemainsEntity)
    public static final Supplier<EntityType<FragmentedRemainsEntity>> FRAGMENTED_REMAINS = ENTITIES.register(
            "fragmented_remains",
            () -> EntityType.Builder.<FragmentedRemainsEntity>of(FragmentedRemainsEntity::new, MobCategory.MISC)
                    .sized(0.6f, 1.8f)
                    .clientTrackingRange(8)
                    .updateInterval(20)
                    .noSave()
                    .build("fragmented_remains")
    );

    // A Muga chegou a 100 em combate; e quem morre por um golpe da Arayashiki desembainhada
    public static final ResourceKey<DamageType> ERASED =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "erased"));
    // Os cortes do Erasing me Erasing you (atravessam armadura)
    public static final ResourceKey<DamageType> ERASING =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "erasing"));
    public static final ResourceKey<DamageType> FRAGMENTED =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "fragmented"));

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        ITEMS.register(modBus);
        DATA_COMPONENTS.register(modBus);
        ATTACHMENTS.register(modBus);
        EFFECTS.register(modBus);
        ENTITIES.register(modBus);
        modBus.addListener(FragmentadoRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, FRAGMENTADO);
        event.add(EntityType.PLAYER, SOUL_MEND);
        event.add(EntityType.PLAYER, FRAGMENTADO_EVOLVED);
        event.add(EntityType.PLAYER, MUGA);
        event.add(EntityType.PLAYER, UNSHEATHED);
    }
}
