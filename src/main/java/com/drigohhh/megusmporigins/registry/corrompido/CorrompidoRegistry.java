package com.drigohhh.megusmporigins.registry.corrompido;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.corrompido.CorruptionEffect;
import com.mojang.serialization.Codec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

// Registros da raça dos Corrompidos (a terceira origem da camada escondida megusmp_origins:race, ver Corrupted)
public class CorrompidoRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(BuiltInRegistries.MOB_EFFECT, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);

    // Os tempos da Barra de Corrupção, em segundos jogados desde o último cristal: aos 2h30 ele já pode comer sem o
    // alerta, às 3h a barra zera (o aviso e o 1º degrau) e às 3h30 vem o 2º degrau (injogável)
    public static final int EARLY_LIMIT_SECONDS = 2 * 3600 + 30 * 60;
    public static final int WARNING_SECONDS = 3 * 3600;
    public static final int FINAL_SECONDS = 3 * 3600 + 30 * 60;

    // 1 = é Corrompido (o power Corpo Corrompido dá o valor com neoorigins:attribute_modifier). Sincronizado: todos os
    // clientes pintam o nome e desenham o visual dele
    public static final DeferredHolder<Attribute, Attribute> CORRUPTED = ATTRIBUTES.register(
            "corrupted",
            () -> new RangedAttribute("attribute.megusmp_origins.corrupted", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // Segundos jogados desde o último cristal (o valor base guarda, como a lubrificação do Pinóquio). Sincronizado: o
    // dono desenha a barra e os outros veem o visual piorar
    public static final DeferredHolder<Attribute, Attribute> CORRUPTION = ATTRIBUTES.register(
            "corruption",
            () -> new RangedAttribute("attribute.megusmp_origins.corruption", 0.0, 0.0, FINAL_SECONDS).setSyncable(true)
    );

    // Corrupção: o que o Anjo sente perto de um Corrompido (ícone: o da Escuridão vanilla, ver CorruptedClient)
    public static final DeferredHolder<MobEffect, MobEffect> CORRUPTION_EFFECT = EFFECTS.register("corruption",
            CorruptionEffect::new);

    // O dano da Corrupção nos níveis II e III (data/megusmp_origins/damage_type/corruption.json): atravessa armadura e
    // não empurra. Não mata (Corrupted.capCorruptionDamage), mas tem mensagem de morte para garantir
    public static final ResourceKey<DamageType> CORRUPTION_DAMAGE =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "corruption"));

    // Os cristais do corpo que estão esperando para voltar ao inventário: os da morte (voltam no corpo novo) e os que
    // não couberam ao tentar soltar. Passa para o corpo novo ao morrer
    public static final Supplier<AttachmentType<Integer>> PENDING_CRYSTALS = ATTACHMENTS.register(
            "corrupted_pending_crystals",
            () -> AttachmentType.builder(() -> 0).serialize(Codec.INT).copyOnDeath().build()
    );

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        EFFECTS.register(modBus);
        ATTACHMENTS.register(modBus);
        modBus.addListener(CorrompidoRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, CORRUPTED);
        event.add(EntityType.PLAYER, CORRUPTION);
    }
}
