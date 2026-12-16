package com.drigohhh.megusmporigins.registry.sculkdemon;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// Registros do Sculk Demon
public class SculkDemonRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);

    // Marcas das passivas: os powers em data/megusmp_origins/powers/sculk_demon dão +1 com neoorigins:attribute_modifier.
    // Por serem sincronizadas, o cliente também sabe quem tem cada passiva.
    public static final DeferredHolder<Attribute, Attribute> KEEN_HEARING = marker("keen_hearing");
    public static final DeferredHolder<Attribute, Attribute> CORRUPTED_HEART = marker("corrupted_heart");
    public static final DeferredHolder<Attribute, Attribute> OLD_SEAL = marker("old_seal");

    // Almas guardadas no Coração Corrompido. O valor base é a contagem: fica salvo com o jogador e chega ao cliente
    // (contador do HUD) pela sincronização normal de atributos, sem pacote próprio.
    public static final int SOUL_CAP = 105;
    public static final DeferredHolder<Attribute, Attribute> SOULS = ATTRIBUTES.register(
            "souls",
            () -> new RangedAttribute("attribute.megusmp_origins.souls", 0.0, 0.0, SOUL_CAP).setSyncable(true)
    );

    // Assombração Subterrânea: 1 = submerso, 2 = submerso sobre sculk. Vai como modificador temporário (não fica salvo)
    // e, por ser sincronizado, todos os clientes sabem quem esconder e o próprio jogador ajusta pose e névoa.
    public static final DeferredHolder<Attribute, Attribute> BURROWED = ATTRIBUTES.register(
            "burrowed",
            () -> new RangedAttribute("attribute.megusmp_origins.burrowed", 0.0, 0.0, 2.0).setSyncable(true)
    );

    // Blocos editáveis por datapack: o que cura (sculk) e o que sela (ametista) num raio de 16 blocos
    public static final TagKey<Block> SCULK_HEAL_BLOCKS = blockTag("sculk_heal_blocks");
    public static final TagKey<Block> AMETHYST_BLOCKS = blockTag("amethyst_blocks");
    // Itens que, num golpe, aplicam Corta-Cura no Sculk Demon
    public static final TagKey<Item> AMETHYST_WEAPONS =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "amethyst_weapons"));

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        modBus.addListener(SculkDemonRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, KEEN_HEARING);
        event.add(EntityType.PLAYER, CORRUPTED_HEART);
        event.add(EntityType.PLAYER, OLD_SEAL);
        event.add(EntityType.PLAYER, SOULS);
        event.add(EntityType.PLAYER, BURROWED);
    }

    private static DeferredHolder<Attribute, Attribute> marker(String name) {
        return ATTRIBUTES.register(name,
                () -> new RangedAttribute("attribute.megusmp_origins." + name, 0.0, 0.0, 1.0).setSyncable(true));
    }

    private static TagKey<Block> blockTag(String name) {
        return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, name));
    }
}
