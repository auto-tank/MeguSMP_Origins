package com.drigohhh.megusmporigins.registry.elderdragon;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.elderdragon.ThrownIgnidracoEntity;
import com.drigohhh.megusmporigins.item.elderdragon.IgnidracoItem;
import com.mojang.serialization.Codec;
import net.minecraft.core.registries.BuiltInRegistries;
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

// Registros do Chooser of the Elder Dragon (Burning Requiem, Ancient Knowledge e a lança Ignidraco)
public class ElderDragonRegistry {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MeguSMPOrigins.MODID);
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);

    // Marca da origem: a passiva Ancient Knowledge dá +1 com neoorigins:attribute_modifier
    public static final DeferredHolder<Attribute, Attribute> ELDER_DRAGON = ATTRIBUTES.register(
            "elder_dragon",
            () -> new RangedAttribute("attribute.megusmp_origins.elder_dragon", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // Burning Requiem ativa: 1 enquanto a transformação dura (modificador temporário). Por ser sincronizado, todos os
    // clientes sabem quando desenhar a cauda, os chifres e as escamas (ver DragonFormLayer), sem pacote próprio.
    public static final DeferredHolder<Attribute, Attribute> DRAGON_FORM = ATTRIBUTES.register(
            "dragon_form",
            () -> new RangedAttribute("attribute.megusmp_origins.dragon_form", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // A lança: só existe na mão do dono (ver Ignidraco); fora dela, ela fica no espaço exclusivo, que é virtual
    public static final DeferredItem<IgnidracoItem> IGNIDRACO = ITEMS.register(
            "ignidraco",
            () -> new IgnidracoItem(new Item.Properties().rarity(Rarity.EPIC).fireResistant())
    );

    // A lança arremessada: voa como um tridente, crava no alvo ou no bloco e volta para o dono (como a Lealdade)
    public static final Supplier<EntityType<ThrownIgnidracoEntity>> THROWN_IGNIDRACO = ENTITIES.register(
            "thrown_ignidraco",
            () -> EntityType.Builder.<ThrownIgnidracoEntity>of(ThrownIgnidracoEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.5f)
                    .fireImmune()
                    .clientTrackingRange(8)
                    // Cravada no alvo ela anda junto com ele, e o dono é puxado até ela: posição a cada tick no cliente
                    .updateInterval(1)
                    .build("thrown_ignidraco")
    );

    // A lança de cada dono como ficou na bigorna (encantamentos, custo de trabalho anterior e nome). Vazia = a lança
    // nova, sem nada. Salva com o jogador e mantida ao morrer.
    public static final Supplier<AttachmentType<ItemStack>> SPEAR = ATTACHMENTS.register(
            "ignidraco_spear",
            () -> AttachmentType.builder(() -> ItemStack.EMPTY)
                    .serialize(ItemStack.OPTIONAL_CODEC, stack -> !stack.isEmpty())
                    .copyOnDeath()
                    .build()
    );

    // O item que estava na mão quando a lança foi sacada: volta para o mesmo espaço quando ela sai da mão. Fica salvo
    // com o jogador só para não se perder se o servidor cair com a lança na mão (ver Ignidraco.onLoggedIn).
    public static final Supplier<AttachmentType<ItemStack>> STASH = ATTACHMENTS.register(
            "ignidraco_stash",
            () -> AttachmentType.builder(() -> ItemStack.EMPTY)
                    .serialize(ItemStack.OPTIONAL_CODEC, stack -> !stack.isEmpty())
                    .build()
    );

    // gameTime em que a Burning Requiem acaba (0 = desligada). Salvo com o jogador: sair do jogo no meio não pula a
    // fraqueza do fim (ver BurningRequiem.onPlayerTick).
    public static final Supplier<AttachmentType<Long>> FORM_END = ATTACHMENTS.register(
            "burning_requiem_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, end -> end != 0L).build()
    );

    // O relógio da Burning Requiem (SkillClocks), salvo com o jogador para continuar certo depois de sair do
    // jogo:
    // - gameTime do último uso: a recarga de 5 min conta a partir dele (ver BurningRequiem.start). Mantido ao morrer;
    public static final Supplier<AttachmentType<Long>> FORM_USED = ATTACHMENTS.register(
            "burning_requiem_used",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, used -> used != 0L).copyOnDeath().build()
    );
    // - gameTime em que o preço (Fraqueza, Lentidão e Fome) acaba. Morrer o apaga, junto com os efeitos.
    public static final Supplier<AttachmentType<Long>> PRICE_END = ATTACHMENTS.register(
            "burning_requiem_price_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, end -> end != 0L).build()
    );

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        ENTITIES.register(modBus);
        ATTRIBUTES.register(modBus);
        ATTACHMENTS.register(modBus);
        modBus.addListener(ElderDragonRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, ELDER_DRAGON);
        event.add(EntityType.PLAYER, DRAGON_FORM);
    }
}
