package com.drigohhh.megusmporigins.registry.tochaescura;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.mojang.serialization.Codec;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.UUID;
import java.util.function.Supplier;

// Registros da Tocha Escura e sua Fome (ver DarkTorch, ShadowCommand e ShadowBody)
public class TochaEscuraRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MeguSMPOrigins.MODID);

    // Sem dono: quem nunca recebeu a tocha
    public static final UUID NO_OWNER = new UUID(0L, 0L);

    // 1 = é a Tocha Escura (o Corpo da Sombra dá o valor com neoorigins:attribute_modifier). Sincronizado
    public static final DeferredHolder<Attribute, Attribute> DARK_TORCH = ATTRIBUTES.register(
            "dark_torch",
            () -> new RangedAttribute("attribute.megusmp_origins.dark_torch", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // A tocha de quem a recebeu: 0 nenhuma, 1 acesa (sob o teste), 2 apagada (a Marca). O valor base guarda (passa pelo
    // relog, some ao morrer) e sincroniza: o cliente dele desenha o espaço da tocha ao lado da hotbar
    public static final DeferredHolder<Attribute, Attribute> TORCH_STATE = ATTRIBUTES.register(
            "torch_state",
            () -> new RangedAttribute("attribute.megusmp_origins.torch_state", 0.0, 0.0, 2.0).setSyncable(true)
    );

    // A sombra do usuário (modificador temporário): 0 normal, 1 o pacto (a sombra preta translúcida do lado de fora),
    // 2 escondido na sombra do marcado (não é desenhado). Sincronizado: todos os clientes desenham de acordo
    public static final DeferredHolder<Attribute, Attribute> SHADOW_STATE = ATTRIBUTES.register(
            "shadow_state",
            () -> new RangedAttribute("attribute.megusmp_origins.shadow_state", 0.0, 0.0, 2.0).setSyncable(true)
    );

    // Quem acendeu a tocha deste jogador
    public static final Supplier<AttachmentType<UUID>> TORCH_OWNER = ATTACHMENTS.register(
            "dark_torch_owner",
            () -> AttachmentType.builder(() -> NO_OWNER).serialize(UUIDUtil.CODEC).build()
    );

    // Até quando (gameTime) vai a Marca deste jogador
    public static final Supplier<AttachmentType<Long>> MARK_UNTIL = ATTACHMENTS.register(
            "dark_torch_mark_until",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).build()
    );

    // O último uso da Prova da Tocha (a recarga é do MeguSMP Origins). Passa para o corpo novo ao morrer
    public static final Supplier<AttachmentType<Long>> PROOF_USED = ATTACHMENTS.register(
            "dark_torch_proof_used",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).copyOnDeath().build()
    );

    // O fim da recarga do Comando da Tocha (começa quando o pacto acaba). Passa para o corpo novo ao morrer
    public static final Supplier<AttachmentType<Long>> COMMAND_COOLDOWN_END = ATTACHMENTS.register(
            "dark_torch_command_cooldown_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).copyOnDeath().build()
    );

    // A tocha no espaço ao lado da hotbar: acesa e apagada (só para desenhar; ninguém as segura)
    public static final DeferredItem<Item> TOCHA_ESCURA = ITEMS.registerSimpleItem("tocha_escura",
            new Item.Properties().stacksTo(1).component(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true));
    public static final DeferredItem<Item> MARCA_DA_TOCHA_ESCURA = ITEMS.registerSimpleItem("marca_da_tocha_escura",
            new Item.Properties().stacksTo(1).component(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true));

    // O dano do pacto (a metade do dano do usuário que vai para o marcado) e o da drenagem: atravessa armadura e não
    // empurra (data/megusmp_origins/damage_type/shadow_pact.json)
    public static final ResourceKey<DamageType> SHADOW_PACT =
            ResourceKey.create(Registries.DAMAGE_TYPE, MeguSMPOrigins.id("shadow_pact"));

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        ATTACHMENTS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener(TochaEscuraRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, DARK_TORCH);
        event.add(EntityType.PLAYER, TORCH_STATE);
        event.add(EntityType.PLAYER, SHADOW_STATE);
    }
}
