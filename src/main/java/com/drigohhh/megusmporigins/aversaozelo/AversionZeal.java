package com.drigohhh.megusmporigins.aversaozelo;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.aversaozelo.ChainEntity;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.registry.aversaozelo.AversaoZeloRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Aversão e Zelo: as teclas do NeoOrigins só rodam /megusmp_origins_aversion (skill 1), /megusmp_origins_zeal (skill 2) e
// /megusmp_origins_zeal_target (skill 3). A recarga das correntes é do MeguSMP Origins (cooldown_ticks 0 no JSON), com os relógios acima
// da fome (SkillClock.AVERSION e ZEAL: ligados enquanto a corrente está presa, depois a recarga).
// - Aperto rápido: a corrente sai na hora com o alcance mínimo. Segurando a tecla ela carrega (a barra embaixo da mira):
//   em CHARGE_TICKS chega ao alcance máximo e voa duas vezes mais rápido, e sai quando a tecla é solta.
// - Com a Aversão presa, a tecla de novo traz o alvo até você; o clique de ataque o arremessa (AversionFlingPayload).
// - Com o Zelo preso, a tecla de novo solta (para de gastar os corações guardados).
// - A 3ª skill troca o receptor do Zelo: quem a corrente prender ou você mesmo (a corrente se enrola em você na hora).
// A corrente em si (voo, dreno, cura) é a ChainEntity; os corações e a sede de sangue, StoredHearts; a passiva, ChainGuard.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class AversionZeal {
    // Bits de megusmp_origins:chain_flags (o que o cliente precisa saber)
    public static final int FLAG_CHARGING_AVERSION = 1;
    public static final int FLAG_CHARGING_ZEAL = 2;
    public static final int FLAG_ZEAL_SELF = 4;
    public static final int FLAG_GUARD = 8;
    public static final int FLAG_THIRSTY = 16;

    // Segurando a tecla por 1,5s a corrente chega ao alcance e à velocidade máximos
    public static final int CHARGE_TICKS = 30;
    public static final double AVERSION_MIN_RANGE = 12.0;
    public static final double AVERSION_MAX_RANGE = 24.0;
    private static final double AVERSION_MIN_SPEED = 1.6;
    private static final double AVERSION_MAX_SPEED = 3.2;
    private static final int AVERSION_COOLDOWN = 20 * 20;
    public static final double ZEAL_MIN_RANGE = 6.0;
    public static final double ZEAL_MAX_RANGE = 12.0;
    private static final double ZEAL_MIN_SPEED = 1.2;
    private static final double ZEAL_MAX_SPEED = 2.4;
    private static final int ZEAL_COOLDOWN = 12 * 20;
    private static final double EMPTY = 1.0E-3;

    private record Charge(byte kind, long startTick) {}

    // Só no servidor: quem está carregando uma corrente e as correntes de cada um (até soltarem o alvo)
    private static final Map<UUID, Charge> CHARGING = new HashMap<>();
    private static final Map<UUID, ChainEntity> AVERSION = new HashMap<>();
    private static final Map<UUID, ChainEntity> ZEAL = new HashMap<>();
    // A contagem de apertos no último uso da troca de receptor (segurar a tecla não repete; ver SkillKeyPayload)
    private static final Map<UUID, Integer> LAST_TARGET_PRESS = new HashMap<>();

    private AversionZeal() {}

    // Vale nos dois lados: o atributo é sincronizado
    public static boolean isAversaoZelo(Player player) {
        return player.getAttributeValue(AversaoZeloRegistry.AVERSAO_ZELO) > 0;
    }

    public static int flags(Player player) {
        return (int) player.getAttributeBaseValue(AversaoZeloRegistry.CHAIN_FLAGS);
    }

    public static boolean hasFlag(Player player, int flag) {
        return (flags(player) & flag) != 0;
    }

    // ===== As teclas =====

    // Chamados pelos poderes no NeoOrigins (que roda comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_aversion")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    pressAversion(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
        event.getDispatcher().register(Commands.literal("megusmp_origins_zeal")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    pressZeal(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
        event.getDispatcher().register(Commands.literal("megusmp_origins_zeal_target")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    pressZealTarget(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void pressAversion(ServerPlayer player) {
        if (!isAversaoZelo(player) || player.isSpectator() || !SkillClocks.freshPress(player, SkillClock.AVERSION)) {
            return;
        }
        ChainEntity chain = active(AVERSION, player);
        if (chain != null) {
            // Presa: traz o alvo; ainda voando, a tecla não faz nada
            if (chain.isLatched()) {
                chain.pullTarget(player);
            }
            return;
        }
        if (CHARGING.containsKey(player.getUUID()) || ChainGuard.isGuarding(player)
                || SkillClocks.refuseIfCooling(player, player.getData(AversaoZeloRegistry.AVERSION_COOLDOWN_FROM),
                AVERSION_COOLDOWN, "Aversão")) {
            return;
        }
        chargeOrThrow(player, ChainEntity.AVERSION);
    }

    private static void pressZeal(ServerPlayer player) {
        if (!isAversaoZelo(player) || player.isSpectator() || !SkillClocks.freshPress(player, SkillClock.ZEAL)) {
            return;
        }
        ChainEntity chain = active(ZEAL, player);
        if (chain != null) {
            // Presa: para de gastar os corações
            if (chain.isLatched()) {
                chain.releaseByOwner(player);
            }
            return;
        }
        if (CHARGING.containsKey(player.getUUID()) || ChainGuard.isGuarding(player)
                || SkillClocks.refuseIfCooling(player, player.getData(AversaoZeloRegistry.ZEAL_COOLDOWN_FROM),
                ZEAL_COOLDOWN, "Zelo")) {
            return;
        }
        if (StoredHearts.stored(player) <= EMPTY) {
            player.displayClientMessage(Component.literal("Nenhum coração guardado: a Aversão precisa drenar alguém antes")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (player.getData(AversaoZeloRegistry.ZEAL_ON_SELF)) {
            swingArm(player, false);
            ZEAL.put(player.getUUID(), ChainEntity.latchOnSelf(player));
            return;
        }
        chargeOrThrow(player, ChainEntity.ZEAL);
    }

    private static void pressZealTarget(ServerPlayer player) {
        if (!isAversaoZelo(player) || player.isSpectator()) {
            return;
        }
        int presses = SkillKeyPayload.presses(player);
        Integer last = LAST_TARGET_PRESS.put(player.getUUID(), presses);
        if (last != null && presses <= last) {
            return;
        }
        boolean self = !player.getData(AversaoZeloRegistry.ZEAL_ON_SELF);
        player.setData(AversaoZeloRegistry.ZEAL_ON_SELF, self);
        player.displayClientMessage(Component.literal(self
                ? "Zelo: agora cura você mesmo" : "Zelo: agora cura quem a corrente prender")
                .withStyle(ChatFormatting.GOLD), true);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_STEP,
                SoundSource.PLAYERS, 0.8f, self ? 1.4f : 1.0f);
    }

    // Tecla ainda segura: carrega até soltar; já solta (aperto rápido): sai na hora com o alcance mínimo
    private static void chargeOrThrow(ServerPlayer player, byte kind) {
        if (SkillKeyPayload.isHeld(player)) {
            CHARGING.put(player.getUUID(), new Charge(kind, player.level().getGameTime()));
        } else {
            throwChain(player, kind, 0.0);
        }
    }

    private static void throwChain(ServerPlayer player, byte kind, double charge) {
        boolean aversion = kind == ChainEntity.AVERSION;
        double range = Mth.lerp(charge, aversion ? AVERSION_MIN_RANGE : ZEAL_MIN_RANGE, aversion ? AVERSION_MAX_RANGE : ZEAL_MAX_RANGE);
        double speed = Mth.lerp(charge, aversion ? AVERSION_MIN_SPEED : ZEAL_MIN_SPEED, aversion ? AVERSION_MAX_SPEED : ZEAL_MAX_SPEED);
        swingArm(player, aversion);
        (aversion ? AVERSION : ZEAL).put(player.getUUID(), ChainEntity.launch(player, kind, range, speed));
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_PLACE,
                SoundSource.PLAYERS, 1.0f, aversion ? 0.6f : 1.2f);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_THROW.value(),
                SoundSource.PLAYERS, 0.6f, (float) (aversion ? 0.7 + 0.3 * charge : 1.1 + 0.3 * charge));
    }

    // A Aversão sai do braço direito e o Zelo, do esquerdo (seja qual for a mão principal)
    private static void swingArm(ServerPlayer player, boolean right) {
        boolean mainIsRight = player.getMainArm() == HumanoidArm.RIGHT;
        player.swing(right == mainIsRight ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND, true);
    }

    // O clique de ataque com a Aversão presa (AversionFlingPayload)
    public static void fling(ServerPlayer player) {
        ChainEntity chain = active(AVERSION, player);
        if (chain != null && chain.isLatched()) {
            chain.flingTarget(player);
        }
    }

    // ===== Quem as correntes prendem =====

    // A Aversão prende qualquer jogador, inclusive os aliados do FTB Teams; só atravessa quem não pode levar dano seu
    // (PvP desligado, criativo, espectador, invulnerável). Das criaturas, atravessa as dos aliados (pets, invocações,
    // espectros) e os suportes de armadura
    public static boolean canAversionLatch(ServerPlayer owner, LivingEntity target) {
        if (target instanceof Player other) {
            return other != owner && other.isAlive() && !other.isSpectator() && !other.isInvulnerable()
                    && !other.getAbilities().invulnerable && owner.canHarmPlayer(other);
        }
        return MediadorAllies.isHarmableFoe(owner, target);
    }

    // O Zelo prende em qualquer jogador ou criatura que não seja um monstro hostil
    public static boolean canZealLatch(ServerPlayer owner, LivingEntity target) {
        return target.isAlive() && !target.isSpectator() && !(target instanceof ArmorStand) && !(target instanceof Enemy);
    }

    // ===== Estado =====

    @Nullable
    private static ChainEntity active(Map<UUID, ChainEntity> chains, ServerPlayer player) {
        ChainEntity chain = chains.get(player.getUUID());
        if (chain != null && chain.isRemoved()) {
            chains.remove(player.getUUID());
            return null;
        }
        return chain;
    }

    // Carregando, voando ou presa (para a Proteção de Corrente)
    public static boolean isUsingSkill(ServerPlayer player) {
        return CHARGING.containsKey(player.getUUID()) || active(AVERSION, player) != null || active(ZEAL, player) != null;
    }

    // A Proteção de Corrente: as correntes largam tudo (a carga se perde sem recarga; as correntes soltas entram em recarga)
    public static void interruptAll(ServerPlayer player) {
        CHARGING.remove(player.getUUID());
        for (Map<UUID, ChainEntity> chains : List.of(AVERSION, ZEAL)) {
            ChainEntity chain = active(chains, player);
            if (chain != null) {
                chain.releaseByOwner(player);
            }
        }
    }

    // A corrente soltou o alvo (ou voltou sem acertar, ou sumiu): a recarga começa agora
    public static void chainReleased(@Nullable ServerPlayer owner, UUID ownerId, byte kind, ChainEntity chain) {
        Map<UUID, ChainEntity> chains = kind == ChainEntity.AVERSION ? AVERSION : ZEAL;
        if (chains.get(ownerId) == chain) {
            chains.remove(ownerId);
        }
        if (owner != null) {
            owner.setData(kind == ChainEntity.AVERSION ? AversaoZeloRegistry.AVERSION_COOLDOWN_FROM
                    : AversaoZeloRegistry.ZEAL_COOLDOWN_FROM, owner.level().getGameTime());
        }
    }

    public static void chainGone(UUID ownerId, byte kind, ChainEntity chain) {
        Map<UUID, ChainEntity> chains = kind == ChainEntity.AVERSION ? AVERSION : ZEAL;
        if (chains.get(ownerId) == chain) {
            chains.remove(ownerId);
        }
    }

    // ===== A cada tick =====

    // As cargas saem quando a tecla é solta
    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (CHARGING.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        for (Map.Entry<UUID, Charge> entry : List.copyOf(CHARGING.entrySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || !player.isAlive() || !isAversaoZelo(player) || ChainGuard.isGuarding(player)) {
                CHARGING.remove(entry.getKey());
                continue;
            }
            if (!SkillKeyPayload.isHeld(player)) {
                CHARGING.remove(entry.getKey());
                Charge charge = entry.getValue();
                long held = player.level().getGameTime() - charge.startTick();
                throwChain(player, charge.kind(), Math.clamp((double) held / CHARGE_TICKS, 0.0, 1.0));
            }
        }
    }

    // O que o cliente precisa saber e os relógios das duas correntes
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean origin = isAversaoZelo(player);
        setFlags(player, origin ? computeFlags(player) : 0);
        long now = player.level().getGameTime();
        syncClock(player, SkillClock.AVERSION, origin, active(AVERSION, player),
                player.getData(AversaoZeloRegistry.AVERSION_COOLDOWN_FROM), AVERSION_COOLDOWN, now);
        syncClock(player, SkillClock.ZEAL, origin, active(ZEAL, player),
                player.getData(AversaoZeloRegistry.ZEAL_COOLDOWN_FROM), ZEAL_COOLDOWN, now);
    }

    private static int computeFlags(ServerPlayer player) {
        int flags = 0;
        Charge charge = CHARGING.get(player.getUUID());
        if (charge != null) {
            flags |= charge.kind() == ChainEntity.AVERSION ? FLAG_CHARGING_AVERSION : FLAG_CHARGING_ZEAL;
        }
        if (player.getData(AversaoZeloRegistry.ZEAL_ON_SELF)) {
            flags |= FLAG_ZEAL_SELF;
        }
        if (ChainGuard.isGuarding(player)) {
            flags |= FLAG_GUARD;
        }
        if (StoredHearts.isThirsty(player)) {
            flags |= FLAG_THIRSTY;
        }
        return flags;
    }

    private static void setFlags(ServerPlayer player, int flags) {
        AttributeInstance instance = player.getAttribute(AversaoZeloRegistry.CHAIN_FLAGS);
        if (instance != null && instance.getBaseValue() != flags) {
            instance.setBaseValue(flags);
        }
    }

    // Ligado enquanto a corrente está presa no alvo (até 5s), depois a recarga
    private static void syncClock(ServerPlayer player, SkillClock clock, boolean show, @Nullable ChainEntity chain,
                                  long cooldownFrom, int cooldownTicks, long now) {
        long activeEnd = chain != null && chain.isLatched() ? chain.latchedAt() + ChainEntity.LATCH_TICKS : 0L;
        if (activeEnd != 0L && activeEnd <= now) {
            activeEnd = now + 1;
        }
        SkillClocks.sync(player, clock, show, activeEnd, ChainEntity.LATCH_TICKS, 0L, 0,
                chain != null || cooldownFrom == 0L ? 0L : cooldownFrom + cooldownTicks, cooldownTicks);
    }

    // ===== Mortes e saídas =====

    // HIGHEST: antes do PlayerRevive cancelar a morte (cair pelo dreno também conta como abate)
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (event.getSource().is(AversaoZeloRegistry.AVERSION_DRAIN)
                && event.getSource().getEntity() instanceof ServerPlayer owner) {
            ChainEntity chain = active(AVERSION, owner);
            if (chain != null && chain.target() == victim) {
                chain.markKilledByDrain();
            }
        }
        if (victim instanceof ServerPlayer player) {
            CHARGING.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        CHARGING.remove(player.getUUID());
        LAST_TARGET_PRESS.remove(player.getUUID());
        // A recarga é salva depois deste evento
        for (Map<UUID, ChainEntity> chains : List.of(AVERSION, ZEAL)) {
            ChainEntity chain = active(chains, player);
            if (chain != null) {
                chain.releaseByOwner(player);
                chain.discard();
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        CHARGING.clear();
        AVERSION.clear();
        ZEAL.clear();
        LAST_TARGET_PRESS.clear();
    }
}
