package com.drigohhh.drismp.registry.fantasma;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.fantasma.PossessedRemains;
import com.mojang.serialization.Codec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.List;
import java.util.function.Supplier;

// Registros do Fantasma (a base das duas classes que vão sair dele)
public class FantasmaRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, DriSMP.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, DriSMP.MODID);

    // Marca de quem é Fantasma: o power data/drismp/powers/fantasma/forma_espectral.json dá +1 com
    // neoorigins:attribute_modifier (como a marca do Abysswalker). Por ser sincronizada, todos os clientes sabem quem
    // é Fantasma (para desenhá-lo translúcido).
    public static final DeferredHolder<Attribute, Attribute> FANTASMA = ATTRIBUTES.register(
            "fantasma",
            () -> new RangedAttribute("attribute.drismp.fantasma", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // 1 = está num corpo possuído, 0 = forma espectral. O valor base fica salvo com o jogador e chega a todos os
    // clientes pela sincronização normal de atributos, sem pacote próprio.
    public static final DeferredHolder<Attribute, Attribute> POSSESSED = ATTRIBUTES.register(
            "possessed",
            () -> new RangedAttribute("attribute.drismp.possessed", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // Ticks que ainda faltam para o corpo possuído explodir. Fica salvo com o jogador (só conta enquanto ele está
    // online) e não passa para o jogador renascido: morrer acaba com a possessão.
    public static final Supplier<AttachmentType<Integer>> POSSESSION_TICKS_LEFT = ATTACHMENTS.register(
            "possession_ticks_left",
            () -> AttachmentType.builder(() -> 0).serialize(Codec.INT).build()
    );

    // Os drops do mob possuído, guardados até o corpo explodir. Como o POSSESSION_TICKS_LEFT, não passa para o
    // jogador renascido (ao morrer, os drops caem onde ele morreu). O valor padrão nunca é usado: BodyPossession
    // checa hasData.
    public static final Supplier<AttachmentType<PossessedRemains>> POSSESSED_REMAINS = ATTACHMENTS.register(
            "possessed_remains",
            () -> AttachmentType.builder(() -> new PossessedRemains(List.of(), 0))
                    .serialize(PossessedRemains.CODEC)
                    .build()
    );

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        ATTACHMENTS.register(modBus);
        modBus.addListener(FantasmaRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, FANTASMA);
        event.add(EntityType.PLAYER, POSSESSED);
    }
}
