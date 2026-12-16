package com.drigohhh.megusmporigins.maskeman;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.registry.maskeman.MaskemanRegistry;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// As máscaras do Maskeman são modos: uma no rosto por vez, ou nenhuma (o modo base), e só valem as passivas da que
// estiver no rosto. Elas não têm duração. Cada máscara é uma habilidade ativa do NeoOrigins que roda
// /megusmp_origins_mask <máscara>: a tecla coloca a máscara (tirando a que estiver no rosto) e, apertada de novo, tira.
// - Depois de tirada, a máscara fica 20s em recarga até poder ser colocada de novo.
// - Ele só troca de máscara (colocar, tirar ou trocar) sem ninguém a 10 blocos: nenhum jogador, nenhum mob não domesticado
//   e nenhum mob com nametag.
// - Algumas condições colocam a máscara sozinhas (sem recarga nem raio) e não deixam tirá-la enquanto durarem: a do
//   Covarde numa tempestade com o céu aberto acima dele ou por 10s depois de levar dano de uma magia elétrica do Iron's
//   Spells; a do Psicopata numa raid ou no Nether. Com as duas ao mesmo tempo, vale a do Covarde. Quando a condição acaba,
//   a máscara fica no rosto, e aí ele pode tirá-la.
// A máscara no rosto é o valor base do atributo megusmp_origins:mask: fica salva com o jogador (ao sair e entrar também) e chega
// aos clientes pela sincronização de atributos. Ela cai ao morrer e ao trocar de origem.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Masks {
    public enum Mask {
        NONE(0, "", "", ""),
        COWARD(1, "coward", "Máscara do Covarde", "O medo toma conta de você: Máscara do Covarde!"),
        PSYCHO(2, "psycho", "Máscara do Psicopata", "A violência toma conta de você: Máscara do Psicopata!");

        final int id;
        final String command;
        final String title;
        final String forcedMessage;

        Mask(int id, String command, String title, String forcedMessage) {
            this.id = id;
            this.command = command;
            this.title = title;
            this.forcedMessage = forcedMessage;
        }

        static Mask byId(int id) {
            for (Mask mask : values()) {
                if (mask.id == id) {
                    return mask;
                }
            }
            return NONE;
        }
    }

    private static final int COOLDOWN_TICKS = 20 * 20;
    private static final double SWAP_RADIUS = 10.0;
    private static final int SHOCK_TICKS = 10 * 20;
    private static final int ORIGIN_SYNC_TICKS = 5 * 20;
    // As magias elétricas do Iron's Spells (pela tag, sem depender do mod: sem ele, a tag fica vazia)
    private static final TagKey<DamageType> LIGHTNING_MAGIC =
            TagKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "lightning_magic"));

    // gameTime em que a recarga de cada máscara de cada jogador termina (só no servidor)
    private static final Map<UUID, Map<Mask, Long>> COOLDOWN_ENDS = new HashMap<>();
    // gameTime até quando o choque de uma magia elétrica ainda força a Máscara do Covarde
    private static final Map<UUID, Long> SHOCKED_UNTIL = new HashMap<>();
    // Contagem de apertos de tecla de habilidade no último uso (ver WindUp): segurar a tecla não fica colocando e
    // tirando a máscara
    private static final Map<UUID, Integer> LAST_PRESS = new HashMap<>();

    private Masks() {}

    // Valem nos dois lados: os atributos são sincronizados
    public static boolean isMaskeman(Player player) {
        return player.getAttributeValue(MaskemanRegistry.MASKEMAN) > 0;
    }

    public static Mask mask(Player player) {
        return Mask.byId((int) player.getAttributeValue(MaskemanRegistry.MASK));
    }

    // Domesticado: tem dono (lobos, gatos, papagaios, cavalos...)
    static boolean isTamed(Mob mob) {
        return mob instanceof OwnableEntity owned && owned.getOwnerUUID() != null;
    }

    // Chamado pelas habilidades no NeoOrigins (que rodam comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("megusmp_origins_mask")
                .requires(source -> source.hasPermission(2));
        for (Mask mask : Mask.values()) {
            if (mask != Mask.NONE) {
                root.then(Commands.literal(mask.command).executes(ctx -> {
                    toggle(ctx.getSource().getPlayerOrException(), mask);
                    return 1;
                }));
            }
        }
        event.getDispatcher().register(root);
    }

    private static void toggle(ServerPlayer player, Mask mask) {
        if (!isMaskeman(player) || !freshPress(player)) {
            return;
        }
        Mask forced = forcedMask(player);
        if (forced != Mask.NONE) {
            player.displayClientMessage(Component.literal("Algo mais forte que você te obriga a usar a " + forced.title + " agora")
                    .withStyle(ChatFormatting.RED), true);
            return;
        }
        if (someoneNearby(player)) {
            player.displayClientMessage(Component.literal("Tem alguém perto demais para você trocar de máscara"), true);
            return;
        }
        if (mask(player) == mask) {
            takeOff(player);
            return;
        }
        long remaining = remainingCooldown(player, mask);
        if (remaining > 0) {
            player.displayClientMessage(Component.literal(mask.title + " em recarga (" + (remaining + 19) / 20 + "s)"), true);
            return;
        }
        if (mask(player) != Mask.NONE) {
            takeOff(player);
        }
        putOn(player, mask, Component.literal("Você colocou a " + mask.title).withStyle(ChatFormatting.GOLD));
    }

    private static void putOn(ServerPlayer player, Mask mask, Component message) {
        setMask(player, mask);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(),
                SoundSource.PLAYERS, 1.0f, 0.8f);
        player.displayClientMessage(message, true);
    }

    // Tirada, a máscara entra em recarga
    private static void takeOff(ServerPlayer player) {
        Mask old = mask(player);
        setMask(player, Mask.NONE);
        COOLDOWN_ENDS.computeIfAbsent(player.getUUID(), id -> new EnumMap<>(Mask.class))
                .put(old, player.level().getGameTime() + COOLDOWN_TICKS);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_GENERIC.value(),
                SoundSource.PLAYERS, 1.0f, 1.2f);
        player.displayClientMessage(Component.literal("Você tirou a " + old.title).withStyle(ChatFormatting.GRAY), true);
    }

    private static void setMask(ServerPlayer player, Mask mask) {
        AttributeInstance instance = player.getAttribute(MaskemanRegistry.MASK);
        if (instance != null) {
            instance.setBaseValue(mask.id);
        }
    }

    private static long remainingCooldown(ServerPlayer player, Mask mask) {
        Map<Mask, Long> ends = COOLDOWN_ENDS.get(player.getUUID());
        Long end = ends == null ? null : ends.get(mask);
        return end == null ? 0 : end - player.level().getGameTime();
    }

    private static boolean freshPress(ServerPlayer player) {
        int presses = SkillKeyPayload.presses(player);
        Integer last = LAST_PRESS.put(player.getUUID(), presses);
        return last == null || presses > last;
    }

    // Outro jogador, ou um mob não domesticado ou com nametag, a 10 blocos
    private static boolean someoneNearby(ServerPlayer player) {
        AABB area = player.getBoundingBox().inflate(SWAP_RADIUS);
        return !player.level().getEntitiesOfClass(LivingEntity.class, area, entity -> entity != player && entity.isAlive()
                && player.distanceToSqr(entity) <= SWAP_RADIUS * SWAP_RADIUS && blocksSwap(entity)).isEmpty();
    }

    private static boolean blocksSwap(LivingEntity entity) {
        if (entity instanceof Player other) {
            return !other.isSpectator();
        }
        return entity instanceof Mob mob && (mob.hasCustomName() || !isTamed(mob));
    }

    // ===== Máscaras forçadas =====

    // A máscara que alguma condição obriga a usar agora (a do Covarde vence a do Psicopata), ou NONE
    private static Mask forcedMask(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        boolean storm = level.isThundering() && level.canSeeSky(BlockPos.containing(player.getEyePosition()));
        Long shocked = SHOCKED_UNTIL.get(player.getUUID());
        if (storm || (shocked != null && shocked > level.getGameTime())) {
            return Mask.COWARD;
        }
        if (level.dimension() == Level.NETHER || level.isRaided(player.blockPosition())) {
            return Mask.PSYCHO;
        }
        return Mask.NONE;
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!isMaskeman(player)) {
            // Trocou de origem: a máscara cai do rosto (logo depois de entrar, espera o NeoOrigins aplicar a marca)
            if (player.tickCount > ORIGIN_SYNC_TICKS && mask(player) != Mask.NONE) {
                setMask(player, Mask.NONE);
            }
            return;
        }
        Mask forced = forcedMask(player);
        if (forced != Mask.NONE && mask(player) != forced) {
            if (mask(player) != Mask.NONE) {
                takeOff(player);
            }
            putOn(player, forced, Component.literal(forced.forcedMessage).withStyle(ChatFormatting.RED));
        }
    }

    // O choque de uma magia elétrica do Iron's Spells
    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && isMaskeman(player) && event.getSource().is(LIGHTNING_MAGIC)) {
            SHOCKED_UNTIL.put(player.getUUID(), player.level().getGameTime() + SHOCK_TICKS);
        }
    }

    // Ao morrer, o corpo novo volta sem máscara (a troca de dimensão mantém)
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (event.isWasDeath() && event.getEntity() instanceof ServerPlayer player) {
            setMask(player, Mask.NONE);
            SHOCKED_UNTIL.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        COOLDOWN_ENDS.remove(id);
        LAST_PRESS.remove(id);
        SHOCKED_UNTIL.remove(id);
    }

    // ===== Modificadores das máscaras (mesmo padrão da Assombração Subterrânea), atualizados só quando mudam =====

    static void setModifier(LivingEntity entity, Holder<Attribute> attribute, ResourceLocation id, double amount,
                            AttributeModifier.Operation operation) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        AttributeModifier current = instance.getModifier(id);
        if (current == null || current.amount() != amount || current.operation() != operation) {
            instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, operation));
        }
    }

    // Com 0 o modificador sai
    static void setOrRemoveModifier(LivingEntity entity, Holder<Attribute> attribute, ResourceLocation id, double amount,
                                    AttributeModifier.Operation operation) {
        if (amount == 0) {
            removeModifier(entity, attribute, id);
        } else {
            setModifier(entity, attribute, id, amount, operation);
        }
    }

    static void removeModifier(LivingEntity entity, Holder<Attribute> attribute, ResourceLocation id) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance != null) {
            instance.removeModifier(id);
        }
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, path);
    }
}
