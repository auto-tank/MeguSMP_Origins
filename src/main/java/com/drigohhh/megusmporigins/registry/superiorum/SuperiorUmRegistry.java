package com.drigohhh.megusmporigins.registry.superiorum;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.superiorum.BloodCompassEntity;
import com.drigohhh.megusmporigins.entity.superiorum.MoonSlashEntity;
import com.drigohhh.megusmporigins.entity.superiorum.MoonVortexEntity;
import com.drigohhh.megusmporigins.item.superiorum.EnvySwordItem;
import com.drigohhh.megusmporigins.item.superiorum.SunscreenItem;
import com.mojang.serialization.Codec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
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

// Registros do Superior Um: a Espada da Inveja, o Protetor Solar (o item e o efeito), a bússola do Hakkai Satsu, o corte
// do Ouroboros e o vórtice da Lua Crescente do Céu, e o que fica salvo com o jogador (o item guardado e a espada da
// bigorna, como os da Yamato, e o momento de cada skill)
public class SuperiorUmRegistry {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MeguSMPOrigins.MODID);
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);
    public static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(BuiltInRegistries.MOB_EFFECT, MeguSMPOrigins.MODID);

    // Marca da origem (vem do power megusmp_origins:superior_um/marca, um neoorigins:attribute_modifier escondido).
    // Sincronizado: o cliente sabe sozinho quando mostrar o espaço da espada e a bainha na cintura.
    public static final DeferredHolder<Attribute, Attribute> SUPERIOR_UM = ATTRIBUTES.register(
            "superior_um",
            () -> new RangedAttribute("attribute.megusmp_origins.superior_um", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // A Espada da Inveja: só existe como item na mão do dono, desembainhada (ver EnvySword). Na bainha ela fica no espaço
    // exclusivo, que é virtual. À noite o modelo ganha as duas lâminas (propriedade megusmp_origins:night, no cliente).
    public static final DeferredItem<EnvySwordItem> ENVY_SWORD = ITEMS.register(
            "envy_sword",
            () -> new EnvySwordItem(new Item.Properties().rarity(Rarity.EPIC).fireResistant())
    );

    // Protetor Solar: bebível, só a Superior Um consegue craftar (SunscreenCrafting)
    public static final DeferredItem<SunscreenItem> SUNSCREEN = ITEMS.register(
            "sunscreen",
            () -> new SunscreenItem(new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON))
    );

    // O efeito do Protetor Solar: enquanto durar, o sol não queima a Superior Um e as penalidades do dia somem
    // (OmenOfDestruction). Em quem não é Superior Um, não faz nada além do ícone.
    public static final DeferredHolder<MobEffect, MobEffect> SUNSCREEN_EFFECT = EFFECTS.register(
            "sunscreen",
            () -> new MobEffect(MobEffectCategory.BENEFICIAL, 0xFF9A3C) {}
    );

    // A bússola de sangue do Hakkai Satsu, no chão: 8x8 blocos, 30s. Deixa os inimigos dentro dela lentos.
    public static final Supplier<EntityType<BloodCompassEntity>> BLOOD_COMPASS = ENTITIES.register(
            "blood_compass",
            () -> EntityType.Builder.<BloodCompassEntity>of(BloodCompassEntity::new, MobCategory.MISC)
                    .sized(1.0f, 0.1f)
                    .fireImmune()
                    .noSummon()
                    .clientTrackingRange(10)
                    .updateInterval(20)
                    .build("blood_compass")
    );

    // O corte do Ouroboros (só o desenho: o dano é dado pelo Ouroboros, junto com a frente do corte)
    public static final Supplier<EntityType<MoonSlashEntity>> MOON_SLASH = ENTITIES.register(
            "moon_slash",
            () -> EntityType.Builder.<MoonSlashEntity>of(MoonSlashEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.5f)
                    .fireImmune()
                    .noSummon()
                    .clientTrackingRange(8)
                    .updateInterval(20)
                    .build("moon_slash")
    );

    // O vórtice de cortes e luas da Lua Crescente do Céu (só o desenho: os golpes são do CrescentMoonCalamity)
    public static final Supplier<EntityType<MoonVortexEntity>> MOON_VORTEX = ENTITIES.register(
            "moon_vortex",
            () -> EntityType.Builder.<MoonVortexEntity>of(MoonVortexEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.5f)
                    .fireImmune()
                    .noSummon()
                    .clientTrackingRange(8)
                    .updateInterval(20)
                    .build("moon_vortex")
    );

    // O item que estava no espaço da hotbar quando a espada foi sacada: volta para lá quando ela volta para a bainha. Fica
    // salvo com o jogador só para não se perder se o servidor cair com ela na mão (ver EnvySword.onLoggedIn).
    public static final Supplier<AttachmentType<ItemStack>> STASH = ATTACHMENTS.register(
            "envy_sword_stash",
            () -> AttachmentType.builder(() -> ItemStack.EMPTY)
                    .serialize(ItemStack.OPTIONAL_CODEC, stack -> !stack.isEmpty())
                    .build()
    );

    // A espada como ela ficou na bigorna (encantamentos de espada, nome): a que sai da bainha dali em diante. Vazia = a
    // nova. Salva com o jogador e mantida ao morrer, como a da Yamato.
    public static final Supplier<AttachmentType<ItemStack>> TEMPLATE = ATTACHMENTS.register(
            "envy_sword_template",
            () -> AttachmentType.builder(() -> ItemStack.EMPTY)
                    .serialize(ItemStack.OPTIONAL_CODEC, stack -> !stack.isEmpty())
                    .copyOnDeath()
                    .build()
    );

    // gameTime do último uso de cada skill (0 = nunca), para as recargas feitas pelo MeguSMP Origins (ver SkillClocks).
    // Salvos com o jogador e mantidos ao morrer: sair do jogo ou morrer não zera a recarga.
    public static final Supplier<AttachmentType<Long>> HAKKAI_USED = usedAttachment("hakkai_satsu_used");
    public static final Supplier<AttachmentType<Long>> LETHAL_SPEED_USED = usedAttachment("lethal_speed_used");
    public static final Supplier<AttachmentType<Long>> OUROBOROS_USED = usedAttachment("ouroboros_used");
    public static final Supplier<AttachmentType<Long>> CRESCENT_MOON_USED = usedAttachment("crescent_moon_used");

    // gameTime em que o Hakkai Satsu acaba (0 = desligado). Salvo para durar depois de sair e voltar, mas não passa
    // para o corpo novo: morrer encerra a técnica.
    public static final Supplier<AttachmentType<Long>> HAKKAI_END = ATTACHMENTS.register(
            "hakkai_satsu_end",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, end -> end != 0L).build()
    );

    private static Supplier<AttachmentType<Long>> usedAttachment(String name) {
        return ATTACHMENTS.register(name,
                () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, used -> used != 0L).copyOnDeath().build());
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
        ENTITIES.register(modBus);
        ATTRIBUTES.register(modBus);
        ATTACHMENTS.register(modBus);
        EFFECTS.register(modBus);
        modBus.addListener(SuperiorUmRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, SUPERIOR_UM);
    }
}
