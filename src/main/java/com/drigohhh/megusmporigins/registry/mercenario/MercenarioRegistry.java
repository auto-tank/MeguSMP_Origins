package com.drigohhh.megusmporigins.registry.mercenario;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.mercenario.LedgerData;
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

import java.util.function.Supplier;

// Registros do Mercenário (ver Mercenary, Focus, Resilience e Ledger)
public class MercenarioRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);

    // 1 = é o Mercenário (o Caçador dá o valor com neoorigins:attribute_modifier). Sincronizado
    public static final DeferredHolder<Attribute, Attribute> MERCENARY = ATTRIBUTES.register(
            "mercenary",
            () -> new RangedAttribute("attribute.megusmp_origins.mercenary", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // A carga rápida de arco, besta e tridente agora (modificador temporário): 0 nenhuma, 1 a do Caçador (+25%), 2 a do
    // Foco (+50%). Sincronizado: o cliente acelera a puxada junto com o servidor (Mercenary.onUseTick)
    public static final DeferredHolder<Attribute, Attribute> QUICK_DRAW = ATTRIBUTES.register(
            "quick_draw",
            () -> new RangedAttribute("attribute.megusmp_origins.quick_draw", 0.0, 0.0, 2.0).setSyncable(true)
    );

    // O último uso do Foco (a recarga é do MeguSMP Origins). Passa para o corpo novo ao morrer
    public static final Supplier<AttachmentType<Long>> FOCUS_USED = ATTACHMENTS.register(
            "merc_focus_used",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).copyOnDeath().build()
    );

    // O Livro de Contas: o modo, o tempo jogado, a cobrança, quem pagou e as vidas já cobradas. Passa pela morte
    public static final Supplier<AttachmentType<LedgerData>> LEDGER = ATTACHMENTS.register(
            "merc_ledger",
            () -> AttachmentType.builder(LedgerData::new).serialize(LedgerData.CODEC).copyOnDeath().build()
    );

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        ATTACHMENTS.register(modBus);
        modBus.addListener(MercenarioRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, MERCENARY);
        event.add(EntityType.PLAYER, QUICK_DRAW);
    }
}
