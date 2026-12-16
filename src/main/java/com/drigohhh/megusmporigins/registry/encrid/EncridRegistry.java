package com.drigohhh.megusmporigins.registry.encrid;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.mojang.serialization.Codec;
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
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

// Registros da Encrid (Ecolocalização Sísmica, Filho das Profundezas e Olhos de Quartzo)
public class EncridRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);

    // Marca da origem: a passiva Filho das Profundezas dá +1 com neoorigins:attribute_modifier. Vale para o Filho das
    // Profundezas (DepthsChild), a noite dos Olhos de Quartzo (QuartzEyes) e o relógio da Ecolocalização Sísmica.
    public static final DeferredHolder<Attribute, Attribute> ENCRID = ATTRIBUTES.register(
            "encrid",
            () -> new RangedAttribute("attribute.megusmp_origins.encrid", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // gameTime em que a recarga de 20s da Ecolocalização Sísmica começa: o fim do pulso (o previsto, ao usar, ou a hora
    // em que ele foi interrompido). Salvo para a recarga (e o relógio) continuar certa depois de sair do jogo. Mantido ao
    // morrer.
    public static final Supplier<AttachmentType<Long>> ECHO_COOLDOWN_FROM = ATTACHMENTS.register(
            "seismic_echo_cooldown_from",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, used -> used != 0L).copyOnDeath().build()
    );

    // Comidas das cavernas do Filho das Profundezas (+40% de fome e saturação e Resistência I), editáveis por datapack
    public static final TagKey<Item> CAVE_FOODS =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "encrid_cave_foods"));

    // Blocos frágeis que a Ecolocalização Sísmica estilhaça perto dela (teias e espeleotemas pontudos), editáveis por
    // datapack
    public static final TagKey<Block> SHATTERABLE =
            TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "encrid_shatterable"));

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        ATTACHMENTS.register(modBus);
        modBus.addListener(EncridRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, ENCRID);
    }
}
