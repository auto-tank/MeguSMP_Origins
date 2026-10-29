package com.drigohhh.drismp.registry.dwemer;

import com.drigohhh.drismp.DriSMP;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// Registros do Herdeiro das Forjas Dwemer
public class DwemerRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, DriSMP.MODID);

    // Marcas das passivas: os powers em data/drismp/powers/dwemer dão +1 com neoorigins:attribute_modifier.
    // Por serem sincronizadas, o cliente também sabe quem tem cada passiva (o Instinto do Artífice roda nos dois lados).
    public static final DeferredHolder<Attribute, Attribute> LORD_OF_THE_DEPTHS = marker("lord_of_the_depths");
    public static final DeferredHolder<Attribute, Attribute> ARTIFICER_INSTINCT = marker("artificer_instinct");

    // Biomas editáveis por datapack que contam como caverna para o Senhor das Profundezas (por padrão, os
    // subterrâneos da tag c:is_underground, que já pega os de outros mods)
    public static final TagKey<Biome> CAVE_BIOMES =
            TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "dwemer_cave_biomes"));

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        modBus.addListener(DwemerRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, LORD_OF_THE_DEPTHS);
        event.add(EntityType.PLAYER, ARTIFICER_INSTINCT);
    }

    private static DeferredHolder<Attribute, Attribute> marker(String name) {
        return ATTRIBUTES.register(name,
                () -> new RangedAttribute("attribute.drismp." + name, 0.0, 0.0, 1.0).setSyncable(true));
    }
}
