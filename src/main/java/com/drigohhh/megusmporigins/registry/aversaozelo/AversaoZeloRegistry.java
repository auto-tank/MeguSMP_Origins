package com.drigohhh.megusmporigins.registry.aversaozelo;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.aversaozelo.ChainEntity;
import com.drigohhh.megusmporigins.entity.aversaozelo.ParasiteShardEntity;
import com.mojang.serialization.Codec;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

// Registros da Aversão e Zelo (as duas correntes, os corações armazenados, a sede de sangue e a Proteção de Corrente)
public class AversaoZeloRegistry {
    public static final DeferredRegister<Attribute> ATTRIBUTES =
            DeferredRegister.create(BuiltInRegistries.ATTRIBUTE, MeguSMPOrigins.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, MeguSMPOrigins.MODID);
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, MeguSMPOrigins.MODID);

    // Marca da origem: a passiva Proteção de Corrente dá +1 com neoorigins:attribute_modifier
    public static final DeferredHolder<Attribute, Attribute> AVERSAO_ZELO = ATTRIBUTES.register(
            "aversao_e_zelo",
            () -> new RangedAttribute("attribute.megusmp_origins.aversao_e_zelo", 0.0, 0.0, 1.0).setSyncable(true)
    );

    // Os corações roubados pela Aversão, em pontos de vida (2 = 1 coração), no valor base do atributo: sincronizado com
    // o cliente para a barra acima da fome e salvo com o jogador. Zera ao morrer (ver StoredHearts.onClone).
    public static final DeferredHolder<Attribute, Attribute> STORED_HEARTS = ATTRIBUTES.register(
            "stored_hearts",
            () -> new RangedAttribute("attribute.megusmp_origins.stored_hearts", 0.0, 0.0, 2048.0).setSyncable(true)
    );

    // O que o cliente precisa saber das correntes, em bits no valor base (ver AversionZeal.FLAG_*): carregando a Aversão
    // ou o Zelo (a barra de carga embaixo da mira), o Zelo em você, a Proteção de Corrente (as correntes enroladas no corpo)
    // e a sede de sangue (a barra pulsando). Refeito pelo servidor a cada tick.
    public static final DeferredHolder<Attribute, Attribute> CHAIN_FLAGS = ATTRIBUTES.register(
            "chain_flags",
            () -> new RangedAttribute("attribute.megusmp_origins.chain_flags", 0.0, 0.0, 255.0).setSyncable(true)
    );

    // A corrente arremessada (as duas usam a mesma entidade): voa, prende no alvo e volta para o braço
    public static final Supplier<EntityType<ChainEntity>> CHAIN = ENTITIES.register(
            "chain",
            () -> EntityType.Builder.<ChainEntity>of(ChainEntity::new, MobCategory.MISC)
                    .sized(0.25f, 0.25f)
                    .noSave()
                    .noSummon()
                    .fireImmune()
                    .clientTrackingRange(8)
                    // Presa no alvo ela anda junto com ele: posição a cada tick no cliente
                    .updateInterval(1)
                    .build("chain")
    );

    // Ticks jogados desde a última vez que a Aversão drenou alguém: passando de 1 dia de Minecraft ela tem sede de
    // sangue. Salvo com o jogador e mantido ao morrer (só drenar alguém zera).
    public static final Supplier<AttachmentType<Long>> THIRST_TICKS = ATTACHMENTS.register(
            "aversion_thirst_ticks",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, ticks -> ticks != 0L).copyOnDeath().build()
    );

    // gameTime em que a recarga de cada corrente começou (quando ela soltou o alvo ou voltou sem acertar), e o do
    // última Proteção de Corrente. Salvos para os relógios continuarem certos depois de sair do jogo; mantidos ao morrer.
    public static final Supplier<AttachmentType<Long>> AVERSION_COOLDOWN_FROM = ATTACHMENTS.register(
            "aversion_cooldown_from",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, used -> used != 0L).copyOnDeath().build()
    );
    public static final Supplier<AttachmentType<Long>> ZEAL_COOLDOWN_FROM = ATTACHMENTS.register(
            "zeal_cooldown_from",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, used -> used != 0L).copyOnDeath().build()
    );
    public static final Supplier<AttachmentType<Long>> GUARD_USED = ATTACHMENTS.register(
            "chain_guard_used",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG, used -> used != 0L).copyOnDeath().build()
    );

    // O receptor do Zelo: false = quem a corrente prender, true = você mesmo. Trocado pela 3ª skill, salvo e mantido ao
    // morrer.
    public static final Supplier<AttachmentType<Boolean>> ZEAL_ON_SELF = ATTACHMENTS.register(
            "zeal_on_self",
            () -> AttachmentType.builder(() -> false).serialize(Codec.BOOL, self -> self).copyOnDeath().build()
    );

    // O dreno da Aversão (1 coração por segundo, atravessa armadura e o tempo de invulnerabilidade, sem empurrão) e a
    // sede de sangue (a própria Aversão atacando o dono; nunca mata, ver StoredHearts)
    // ===== Evoluído (Apatia): o Parasitismo =====

    // O estado da parasitação de um jogador, para os clientes (ver Parasitism): 0 nada, 1 a 3 as fases da infecção
    // direta (a incubação conta como 0), 4 a variante. Modificador temporário (refeito no login) e sincronizado
    public static final DeferredHolder<Attribute, Attribute> PARASITE_STATE = ATTRIBUTES.register(
            "parasite_state",
            () -> new RangedAttribute("attribute.megusmp_origins.parasite_state", 0.0, 0.0, 4.0).setSyncable(true)
    );

    // O pedaço da Apatia que persegue o alvo do Parasitismo
    public static final Supplier<EntityType<ParasiteShardEntity>> PARASITE_SHARD = ENTITIES.register(
            "parasite_shard",
            () -> EntityType.Builder.<ParasiteShardEntity>of(ParasiteShardEntity::new, MobCategory.MISC)
                    .sized(0.35f, 0.35f)
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .build("parasite_shard")
    );

    // A parasitação de quem foi infectado (hospedeiro, variante, fase, próximas trocas...), salva com o jogador. Some na
    // morte (o corpo novo vem limpo)
    public static final Supplier<AttachmentType<CompoundTag>> PARASITE_DATA = ATTACHMENTS.register(
            "parasite",
            () -> AttachmentType.<CompoundTag>builder(() -> new CompoundTag())
                    .serialize(CompoundTag.CODEC, tag -> !tag.isEmpty()).build()
    );

    // Quem o hospedeiro infectou diretamente (até 3 ao mesmo tempo), salvo com ele
    public static final Supplier<AttachmentType<List<UUID>>> PARASITE_HOSTED = ATTACHMENTS.register(
            "parasite_hosted",
            () -> AttachmentType.<List<UUID>>builder(() -> List.of())
                    .serialize(UUIDUtil.CODEC.listOf(), list -> !list.isEmpty()).copyOnDeath().build()
    );

    // gameTime do último Parasitismo (a recarga conta daí); 0 = nunca
    public static final Supplier<AttachmentType<Long>> PARASITISM_USED = ATTACHMENTS.register(
            "parasitism_used",
            () -> AttachmentType.builder(() -> 0L).serialize(Codec.LONG).copyOnDeath().build()
    );

    // O dano da Fase 3 (1,5 coração que atravessa a armadura)
    public static final ResourceKey<DamageType> PARASITE =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "parasite"));

    public static final ResourceKey<DamageType> AVERSION_DRAIN =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "aversion_drain"));
    public static final ResourceKey<DamageType> AVERSION_THIRST =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "aversion_thirst"));

    public static void register(IEventBus modBus) {
        ATTRIBUTES.register(modBus);
        ATTACHMENTS.register(modBus);
        ENTITIES.register(modBus);
        modBus.addListener(AversaoZeloRegistry::onAttributeModification);
    }

    private static void onAttributeModification(EntityAttributeModificationEvent event) {
        event.add(EntityType.PLAYER, AVERSAO_ZELO);
        event.add(EntityType.PLAYER, STORED_HEARTS);
        event.add(EntityType.PLAYER, CHAIN_FLAGS);
        event.add(EntityType.PLAYER, PARASITE_STATE);
    }
}
