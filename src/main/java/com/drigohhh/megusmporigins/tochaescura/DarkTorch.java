package com.drigohhh.megusmporigins.tochaescura;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.network.TrackerListPayload;
import com.drigohhh.megusmporigins.registry.tochaescura.TochaEscuraRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// Prova da Tocha (tecla 1 da Tocha Escura e sua Fome; /megusmp_origins_torch_proof), inspirada no Black Sabbath. Só no
// escuro (ShadowBody.canActivate): todo jogador a até RADIUS blocos que também esteja no escuro recebe a Tocha Escura
// acesa, o teste. Quem tem a origem nunca recebe, nem quem já está com uma tocha. Sem ninguém, não gasta a recarga.
// - A tocha não é um item de verdade: fica num espaço travado ao lado da hotbar (DarkTorchClient), que só existe
//   enquanto ele tiver a tocha. Ela não some com a distância, não sai ao relogar e só sai ao morrer.
// - Apaga (vira a Marca da Tocha Escura) se ele levar meio coração de dano ou mais, encostar na água, ficar na chuva,
//   ficar no frio (bioma onde neva, ou congelando na neve fofa) ou atacar quem a acendeu.
// - Quem acendeu não consegue ferir quem está com a tocha acesa: só observa.
// - A Marca dura MARK_TICKS (10 min), e é ela que libera o Comando da Tocha (ShadowCommand). Enquanto o marcado é o
//   receptáculo (o pacto ou a sombra), ela não acaba: os 10 min contam de novo a partir do fim.
// - Quem acendeu vê a lista de quem está com a tocha e dos marcados no canto da tela (TrackerListPayload).
// - Recarga de 60s, salva com o jogador. O relógio (SkillClock.TORCH_PROOF) mostra a recarga.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class DarkTorch {
    public static final int NONE = 0;
    public static final int LIT = 1;
    public static final int MARKED = 2;

    private static final double RADIUS = 24.0;
    private static final int COOLDOWN_TICKS = 60 * 20;
    public static final int MARK_TICKS = 10 * 60 * 20;
    private static final float EXTINGUISH_DAMAGE = 1.0f;
    private static final int CHECK_TICKS = 5;
    private static final int TRACKER_INTERVAL = 10;
    private static final int LIT_COLOR = 0xFFFFA040;
    private static final int MARKED_COLOR = 0xFFB07FE0;
    private static final int VESSEL_COLOR = 0xFFE6CCFF;

    private DarkTorch() {}

    // ===== API (vale nos dois lados: o atributo é sincronizado) =====

    public static int state(Player player) {
        return player.getAttributes().hasAttribute(TochaEscuraRegistry.TORCH_STATE)
                ? (int) Math.round(player.getAttributeValue(TochaEscuraRegistry.TORCH_STATE)) : NONE;
    }

    public static UUID owner(Player player) {
        return player.getData(TochaEscuraRegistry.TORCH_OWNER);
    }

    // Um marcado por este usuário (a tocha dele apagou)
    public static boolean isMarkedBy(Player victim, Player owner) {
        return state(victim) == MARKED && owner(victim).equals(owner.getUUID());
    }

    private static boolean isLitBy(Player victim, @Nullable Entity owner) {
        return owner != null && state(victim) == LIT && owner(victim).equals(owner.getUUID());
    }

    private static void setState(ServerPlayer player, int state) {
        AttributeInstance instance = player.getAttribute(TochaEscuraRegistry.TORCH_STATE);
        if (instance != null) {
            instance.setBaseValue(state);
        }
    }

    // ===== A Prova da Tocha =====

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_torch_proof")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void use(ServerPlayer player) {
        if (!ShadowBody.isDarkTorch(player) || !SkillClocks.freshPress(player, SkillClock.TORCH_PROOF)
                || player.isSpectator() || player.isDeadOrDying() || ShadowCommand.isHidden(player)) {
            return;
        }
        if (SkillClocks.refuseIfCooling(player, player.getData(TochaEscuraRegistry.PROOF_USED), COOLDOWN_TICKS,
                "Prova da Tocha") || !ShadowBody.canActivate(player)) {
            return;
        }
        List<ServerPlayer> tested = new ArrayList<>();
        for (ServerPlayer other : player.serverLevel().players()) {
            if (other != player && other.isAlive() && !other.isSpectator() && !other.isCreative()
                    && !ShadowBody.isDarkTorch(other) && state(other) == NONE
                    && other.distanceToSqr(player) <= RADIUS * RADIUS && ShadowBody.isDark(other)) {
                light(other, player);
                tested.add(other);
            }
        }
        if (tested.isEmpty()) {
            player.displayClientMessage(Component.literal("Ninguém no escuro por perto").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        player.setData(TochaEscuraRegistry.PROOF_USED, player.level().getGameTime());
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMBIENT_CAVE.value(),
                SoundSource.PLAYERS, 1.0f, 0.7f);
        player.displayClientMessage(Component.literal(tested.size() == 1 ? "1 jogador sob o teste da tocha"
                : tested.size() + " jogadores sob o teste da tocha").withStyle(ChatFormatting.DARK_PURPLE), true);
    }

    private static void light(ServerPlayer victim, ServerPlayer owner) {
        victim.setData(TochaEscuraRegistry.TORCH_OWNER, owner.getUUID());
        victim.setData(TochaEscuraRegistry.MARK_UNTIL, 0L);
        setState(victim, LIT);
        ServerLevel level = victim.serverLevel();
        level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.FLINTANDSTEEL_USE,
                SoundSource.PLAYERS, 1.0f, 0.6f);
        level.sendParticles(ParticleTypes.FLAME, victim.getX(), victim.getY() + victim.getBbHeight() + 0.2, victim.getZ(),
                12, 0.2, 0.2, 0.2, 0.01);
        victim.displayClientMessage(Component.literal("Uma Tocha Escura acendeu em você").withStyle(ChatFormatting.GOLD), true);
        victim.sendSystemMessage(Component.literal("Não deixe a Tocha Escura se apagar: levar dano, encostar na água, "
                + "ficar na chuva, ficar no frio ou atacar " + owner.getGameProfile().getName() + " a apagam.")
                .withStyle(ChatFormatting.GOLD));
    }

    // A tocha apagou: vira a Marca
    private static void extinguish(ServerPlayer victim) {
        if (state(victim) != LIT) {
            return;
        }
        setState(victim, MARKED);
        victim.setData(TochaEscuraRegistry.MARK_UNTIL, victim.level().getGameTime() + MARK_TICKS);
        ServerLevel level = victim.serverLevel();
        level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.FIRE_EXTINGUISH,
                SoundSource.PLAYERS, 0.8f, 0.8f);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, victim.getX(), victim.getY() + victim.getBbHeight() + 0.2,
                victim.getZ(), 10, 0.2, 0.2, 0.2, 0.01);
        victim.displayClientMessage(Component.literal("Sua Tocha Escura se apagou").withStyle(ChatFormatting.DARK_GRAY), true);
        ServerPlayer owner = victim.server.getPlayerList().getPlayer(owner(victim));
        if (owner != null) {
            owner.displayClientMessage(Component.literal("A tocha de " + victim.getGameProfile().getName() + " se apagou")
                    .withStyle(ChatFormatting.DARK_PURPLE), true);
        }
    }

    private static void clear(ServerPlayer victim) {
        setState(victim, NONE);
        victim.setData(TochaEscuraRegistry.TORCH_OWNER, TochaEscuraRegistry.NO_OWNER);
        victim.setData(TochaEscuraRegistry.MARK_UNTIL, 0L);
    }

    // ===== O que apaga a tocha =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % CHECK_TICKS != 0) {
            return;
        }
        int state = state(player);
        if (state == LIT && !player.isSpectator() && !player.isCreative() && player.isAlive()
                && (player.isInWaterOrRain() || isCold(player))) {
            extinguish(player);
        } else if (state == MARKED && player.tickCount % 20 == 0) {
            long now = player.level().getGameTime();
            if (ShadowCommand.isVessel(player)) {
                player.setData(TochaEscuraRegistry.MARK_UNTIL, now + MARK_TICKS);
            } else if (now >= player.getData(TochaEscuraRegistry.MARK_UNTIL)) {
                clear(player);
                player.displayClientMessage(Component.literal("A Marca da Tocha Escura sumiu").withStyle(ChatFormatting.GRAY), true);
            }
        }
    }

    // Um bioma onde neva (na altura dele) ou congelando na neve fofa
    private static boolean isCold(ServerPlayer player) {
        BlockPos pos = player.blockPosition();
        return player.getTicksFrozen() > 0 || player.level().getBiome(pos).value().coldEnoughToSnow(pos);
    }

    // Meio coração ou mais de dano (de qualquer fonte, contando o que só tirou absorção)
    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer victim && state(victim) == LIT
                && event.getNewDamage() + event.getReduction(DamageContainer.Reduction.ABSORPTION) >= EXTINGUISH_DAMAGE) {
            extinguish(victim);
        }
    }

    // Quem acendeu não fere quem está com a tocha acesa (golpe, flecha, magia...); quem está com a tocha e acerta quem a
    // acendeu (até de longe), apaga a própria tocha
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        Entity attacker = event.getSource().getEntity();
        if (event.getEntity() instanceof ServerPlayer victim && isLitBy(victim, attacker)) {
            event.setCanceled(true);
        } else if (event.getEntity() instanceof ServerPlayer owner && attacker instanceof ServerPlayer victim
                && isLitBy(victim, owner)) {
            extinguish(victim);
        }
    }

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer attacker) || !(event.getTarget() instanceof ServerPlayer target)) {
            return;
        }
        if (isLitBy(target, attacker)) {
            event.setCanceled(true);
            attacker.displayClientMessage(Component.literal("Quem está sob o teste você só observa")
                    .withStyle(ChatFormatting.GRAY), true);
        } else if (isLitBy(attacker, target)) {
            extinguish(attacker);
        }
    }

    // A tocha e a Marca não passam para o corpo novo (o valor base dos atributos passa sozinho desde o 1.21)
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (event.isWasDeath() && event.getEntity() instanceof ServerPlayer player && state(player) != NONE) {
            clear(player);
        }
    }

    // ===== A lista de quem acendeu =====

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % TRACKER_INTERVAL != 0) {
            return;
        }
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        for (ServerPlayer owner : players) {
            List<TrackerListPayload.Entry> entries = new ArrayList<>();
            if (ShadowBody.isDarkTorch(owner)) {
                long now = owner.level().getGameTime();
                for (ServerPlayer victim : players) {
                    int state = state(victim);
                    if (state == NONE || !owner(victim).equals(owner.getUUID())) {
                        continue;
                    }
                    if (state == LIT) {
                        entries.add(TrackerListPayload.entry(owner, victim, "sob o teste", LIT_COLOR));
                    } else if (ShadowCommand.isVesselOf(victim, owner)) {
                        entries.add(TrackerListPayload.entry(owner, victim, "receptáculo", VESSEL_COLOR));
                    } else {
                        long minutes = Math.max(1L, (victim.getData(TochaEscuraRegistry.MARK_UNTIL) - now + 1199L) / 1200L);
                        entries.add(TrackerListPayload.entry(owner, victim, "marcado " + minutes + "min", MARKED_COLOR));
                    }
                }
            }
            TrackerListPayload.send(owner, TrackerListPayload.DARK_TORCH, entries, "");
        }
    }

    // ===== O relógio =====

    public static void syncClock(ServerPlayer player) {
        long used = player.getData(TochaEscuraRegistry.PROOF_USED);
        SkillClocks.sync(player, SkillClock.TORCH_PROOF, ShadowBody.isDarkTorch(player), 0L, 0, 0L, 0,
                used == 0L ? 0L : used + COOLDOWN_TICKS, COOLDOWN_TICKS);
    }
}
