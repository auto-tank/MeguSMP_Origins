package com.drigohhh.megusmporigins.registry.weaponmaster;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.weaponmaster.ThrownWeaponEntity;
import com.drigohhh.megusmporigins.item.weaponmaster.ArsenalWeaponItem;
import com.drigohhh.megusmporigins.item.weaponmaster.OmegaItem;
import com.drigohhh.megusmporigins.weaponmaster.Arsenal;
import com.drigohhh.megusmporigins.weaponmaster.Vaultbreaker;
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

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Supplier;

// Registros do Weapon Master (Blade Domain, Non-ending Arsenal, Dull Edge / Severing Requiem e A blade's a poor
// companion for a road trip) e da evolução dele (o Magnum Opus: Rendezvous e a Ômega)
public class WeaponMasterRegistry {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MeguSMPOrigins.MODID);
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);

    // Marca da origem: a passiva A blade's a poor companion for a road trip dá +1 com neoorigins:attribute_modifier
    public static final DeferredHolder<Attribute, Attribute> WEAPON_MASTER = ATTRIBUTES.register(
            "weapon_master",
            () -> new RangedAttribute("attribute.megusmp_origins.weapon_master", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // As armas já sacadas no rodízio atual do Blade Domain (um bit por arma, na ordem de Arsenal). Salvo com o jogador
    // e mantido ao morrer.
    public static final Supplier<AttachmentType<Integer>> USED_WEAPONS = ATTACHMENTS.register(
            "blade_domain_used",
            () -> AttachmentType.builder(() -> 0).serialize(Codec.INT).copyOnDeath().build()
    );

    // A bênção da Nereid (a cura e a absorção ao sacá-la) já veio no rodízio atual: só uma por rodada, mesmo que ela
    // volte para o rodízio guardada sem uso (BladeDomain). Salvo e mantido ao morrer, como o rodízio.
    public static final Supplier<AttachmentType<Boolean>> NEREID_BLESSED = ATTACHMENTS.register(
            "blade_domain_nereid_blessed",
            () -> AttachmentType.builder(() -> false).serialize(Codec.BOOL).copyOnDeath().build()
    );

    // As armas do Arsenal como ficaram na bigorna ou na pedra de amolar (encantamentos, custo da próxima bigorna e nome),
    // pelo id de cada uma; as que nunca passaram por lá não estão aqui. Salvo com o jogador e mantido ao morrer.
    public static final Supplier<AttachmentType<Map<String, ItemStack>>> UPGRADED_WEAPONS = ATTACHMENTS.register(
            "arsenal_upgraded_weapons",
            () -> AttachmentType.<Map<String, ItemStack>>builder(() -> Map.of())
                    .serialize(Codec.unboundedMap(Codec.STRING, ItemStack.CODEC), weapons -> !weapons.isEmpty())
                    .copyOnDeath()
                    .build()
    );

    // Dull Edge (ver DullEdge):
    // - o dano guardado no medidor, em pontos de vida (até 10 corações). O valor base é o medidor: fica salvo com o
    //   jogador, se perde ao morrer (DullEdge.onClone) e chega ao cliente (a barra embaixo da mira) pela sincronização
    //   de atributos. O
    //   atributo aceita mais que o medidor cheio por causa da regra do vermelho (DullEdge.redRule);
    public static final double DULL_EDGE_MAX_STORED = 20.0;
    private static final double DULL_EDGE_STORED_LIMIT = 1024.0;
    public static final DeferredHolder<Attribute, Attribute> DULL_EDGE_STORED = ATTRIBUTES.register(
            "dull_edge_stored",
            () -> new RangedAttribute("attribute.megusmp_origins.dull_edge_stored", 0.0, 0.0, DULL_EDGE_STORED_LIMIT).setSyncable(true)
    );
    // - as lâminas girando em volta dele durante a proteção (um bit por arma), como modificador temporário: todos os
    //   clientes por perto as desenham;
    public static final DeferredHolder<Attribute, Attribute> DULL_EDGE_BLADES = ATTRIBUTES.register(
            "dull_edge_blades",
            () -> new RangedAttribute("attribute.megusmp_origins.dull_edge_blades", 0.0, 0.0, Arsenal.ALL).setSyncable(true)
    );
    // - gameTime em que a recarga termina (salvo com o jogador e mantido ao morrer)
    public static final Supplier<AttachmentType<Long>> DULL_EDGE_COOLDOWN_END = ATTACHMENTS.register(
            "dull_edge_cooldown_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).copyOnDeath().build()
    );

    // ===== Weapon Master Evoluído (Magnum Opus: Rendezvous, ver Rendezvous) =====

    // Marca da evolução: +1 com neoorigins:attribute_modifier (weapon_master/evoluido)
    public static final DeferredHolder<Attribute, Attribute> WEAPON_MASTER_EVOLVED = ATTRIBUTES.register(
            "weapon_master_evolved",
            () -> new RangedAttribute("attribute.megusmp_origins.weapon_master_evolved", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // Em que ponto da segunda chance ele está (parado, na forma, no salto, na descida), para todos os clientes
    public static final DeferredHolder<Attribute, Attribute> RENDEZVOUS = ATTRIBUTES.register(
            "rendezvous",
            () -> new RangedAttribute("attribute.megusmp_origins.rendezvous", 0.0, 0.0, 4.0).setSyncable(true)
    );

    // Os golpes da Ômega na barra do Vaultbreaker
    public static final DeferredHolder<Attribute, Attribute> VAULTBREAKER = ATTRIBUTES.register(
            "vaultbreaker",
            () -> new RangedAttribute("attribute.megusmp_origins.vaultbreaker", 0.0, 0.0, Vaultbreaker.MAX_HITS).setSyncable(true)
    );

    // gameTime em que a recarga termina (salvo com o jogador e mantido ao morrer)
    public static final Supplier<AttachmentType<Long>> RENDEZVOUS_COOLDOWN_END = ATTACHMENTS.register(
            "rendezvous_cooldown_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).copyOnDeath().build()
    );

    // O item que estava no espaço da hotbar em que a Ômega surgiu: volta quando ela some
    public static final Supplier<AttachmentType<ItemStack>> OMEGA_STASH = ATTACHMENTS.register(
            "omega_stash",
            () -> AttachmentType.builder(() -> ItemStack.EMPTY)
                    .serialize(ItemStack.OPTIONAL_CODEC, stack -> !stack.isEmpty())
                    .build()
    );

    public static final DeferredItem<OmegaItem> OMEGA = ITEMS.register("omega",
            () -> new OmegaItem(new Item.Properties().rarity(Rarity.EPIC)));

    // As cinco armas: só existem na mão de quem as sacou (ver BladeDomain)
    private static final Map<Arsenal, DeferredItem<ArsenalWeaponItem>> WEAPONS = new EnumMap<>(Arsenal.class);

    static {
        for (Arsenal weapon : Arsenal.values()) {
            WEAPONS.put(weapon, ITEMS.register(weapon.id,
                    () -> new ArsenalWeaponItem(weapon, new Item.Properties().rarity(Rarity.EPIC))));
        }
    }

    // A arma arremessada: voa como um tridente, fica presa no alvo e cai para o dono pegar de volta
    public static final Supplier<EntityType<ThrownWeaponEntity>> THROWN_WEAPON = ENTITIES.register(
            "thrown_weapon",
            () -> EntityType.Builder.<ThrownWeaponEntity>of(ThrownWeaponEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.5f)
                    .fireImmune()
                    .clientTrackingRange(8)
                    // Presa no alvo ela se move com ele: precisa de posição a cada tick no cliente
                    .updateInterval(1)
                    .build("thrown_weapon")
    );

    public static Item weapon(Arsenal weapon) {
        return WEAPONS.get(weapon).get();
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        ENTITIES.register(modBus);
        ATTRIBUTES.register(modBus);
        ATTACHMENTS.register(modBus);
        modBus.addListener(WeaponMasterRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, WEAPON_MASTER);
        event.add(EntityType.PLAYER, DULL_EDGE_STORED);
        event.add(EntityType.PLAYER, DULL_EDGE_BLADES);
        event.add(EntityType.PLAYER, WEAPON_MASTER_EVOLVED);
        event.add(EntityType.PLAYER, RENDEZVOUS);
        event.add(EntityType.PLAYER, VAULTBREAKER);
    }
}
