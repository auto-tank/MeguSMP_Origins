package com.drigohhh.megusmporigins.icarus;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.icarus.IcarusRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.PrivateGlow;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// O conhecimento é o seu sol: o poder do NeoOrigins só roda /megusmp_origins_icarus_knowledge. A recarga de 3 min (contada a
// partir do uso) é do MeguSMP Origins, com o relógio da luneta acima da fome (SkillClock.ICARUS_KNOWLEDGE: a visão, depois a
// Cegueira e o que sobrar da recarga; como as duas somam os 3 min, ele some junto com a Cegueira). Por 2min30s toda criatura viva a até 32 blocos da Réplica de Ícarus fica com contorno
// dourado, visível só para ela, inclusive através de paredes (mesmo método da Audição Aguçada do Sculk Demon: pacotes
// vanilla só para ela, ver util/PrivateGlow). Ao acabar, o preço: 30s de Cegueira, com a névoa a ~4 blocos
// (client/IcarusBlackoutClient), como os olhos atrofiados do Sculk Demon.
// - Não conta suportes de armadura, espectadores nem ela mesma.
// - Morrer ou sair do jogo encerra a visão sem a cegueira. O fim da Cegueira fica salvo com o jogador
//   (KNOWLEDGE_PRICE_END) só para o relógio; tomar leite acaba o relógio dela na hora.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class IcarusKnowledge {
    public static final int SIGHT_TICKS = (2 * 60 + 30) * 20;
    public static final int BLACKOUT_TICKS = 30 * 20;
    private static final int COOLDOWN_TICKS = 3 * 60 * 20;
    // A fase da recarga no relógio, depois da visão e da Cegueira inteiras (hoje nenhuma: as duas somam os 3 min)
    private static final int COOLDOWN_PHASE_TICKS = Math.max(0, COOLDOWN_TICKS - SIGHT_TICKS - BLACKOUT_TICKS);
    private static final double RANGE = 32.0;
    // De quanto em quanto tempo procura quem entrou ou saiu do raio
    private static final int SCAN_INTERVAL = 5;
    // O servidor ressincroniza as flags reais quando a entidade volta ao alcance de visão: reenvia de tempos em tempos
    private static final int RESEND_INTERVAL = 10;

    // Time que só existe no cliente de cada Réplica (nunca entra no placar do servidor)
    private static final PlayerTeam SIGHT_TEAM = PrivateGlow.createTeam("megusmp_origins_icarus_sight", ChatFormatting.GOLD);

    private static final Map<UUID, Sight> ACTIVE = new HashMap<>();
    private static final Set<UUID> TEAM_SENT = new HashSet<>();

    private IcarusKnowledge() {}

    private static final class Sight {
        long endsAt;
        // Quem está brilhando, pelo id da entidade
        final Map<Integer, Seen> seen = new HashMap<>();
    }

    private static final class Seen {
        final LivingEntity entity;
        byte realFlags;
        boolean inTeam;

        Seen(LivingEntity entity) {
            this.entity = entity;
        }
    }

    // Chamado pelo poder no NeoOrigins (que roda comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_icarus_knowledge")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    start(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void start(ServerPlayer player) {
        if (!SkillClocks.freshPress(player, SkillClock.ICARUS_KNOWLEDGE)
                || SkillClocks.refuseIfCooling(player, player.getData(IcarusRegistry.KNOWLEDGE_USED), COOLDOWN_TICKS,
                "O conhecimento é o seu sol")) {
            return;
        }
        long now = player.level().getGameTime();
        Sight sight = ACTIVE.computeIfAbsent(player.getUUID(), id -> new Sight());
        sight.endsAt = now + SIGHT_TICKS;
        player.setData(IcarusRegistry.KNOWLEDGE_USED, now);
        player.setData(IcarusRegistry.KNOWLEDGE_PRICE_END, 0L);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.0f, 1.4f);
        scan(player, sight);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (Iterator<Map.Entry<UUID, Sight>> it = ACTIVE.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Sight> entry = it.next();
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                it.remove();
                continue;
            }
            Sight sight = entry.getValue();
            long now = player.level().getGameTime();
            if (now >= sight.endsAt) {
                clear(player, sight);
                it.remove();
                blackout(player);
                continue;
            }
            if (now % SCAN_INTERVAL == 0) {
                scan(player, sight);
            }
            for (Seen seen : sight.seen.values()) {
                refresh(player, seen, now);
            }
        }
    }

    // O preço do conhecimento: escuridão, enxergando só uns 4 blocos (a névoa curta fica no cliente)
    private static void blackout(ServerPlayer player) {
        player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, BLACKOUT_TICKS, 0, false, false, true));
        player.setData(IcarusRegistry.KNOWLEDGE_PRICE_END, player.level().getGameTime() + BLACKOUT_TICKS);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.0f, 0.8f);
    }

    private static void scan(ServerPlayer player, Sight sight) {
        Set<Integer> inRange = new HashSet<>();
        for (LivingEntity entity : player.level().getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(RANGE), e -> isVisible(player, e))) {
            inRange.add(entity.getId());
            if (!sight.seen.containsKey(entity.getId())) {
                Seen seen = new Seen(entity);
                sight.seen.put(entity.getId(), seen);
                startGlow(player, seen);
            }
        }
        for (Iterator<Seen> it = sight.seen.values().iterator(); it.hasNext(); ) {
            Seen seen = it.next();
            if (!inRange.contains(seen.entity.getId())) {
                stopGlow(player, seen);
                it.remove();
            }
        }
    }

    private static boolean isVisible(ServerPlayer player, LivingEntity entity) {
        return entity != player && entity.isAlive() && !entity.isSpectator() && !(entity instanceof ArmorStand)
                && entity.distanceToSqr(player) <= RANGE * RANGE;
    }

    private static void startGlow(ServerPlayer player, Seen seen) {
        seen.realFlags = PrivateGlow.realFlags(seen.entity);
        PrivateGlow.sendFlags(player, seen.entity, (byte) (seen.realFlags | PrivateGlow.GLOWING_FLAG));
        // Quem já tem time no servidor (ex.: o do NameHide) mantém o time e brilha na cor dele
        if (seen.entity.getTeam() == null) {
            if (TEAM_SENT.add(player.getUUID())) {
                player.connection.send(ClientboundSetPlayerTeamPacket.createAddOrModifyPacket(SIGHT_TEAM, true));
            }
            player.connection.send(ClientboundSetPlayerTeamPacket.createPlayerPacket(
                    SIGHT_TEAM, seen.entity.getScoreboardName(), ClientboundSetPlayerTeamPacket.Action.ADD));
            seen.inTeam = true;
        }
    }

    // Quando as flags reais mudam (agachar, correr, pegar fogo) o servidor as reenvia sem o brilho: liga de novo
    private static void refresh(ServerPlayer player, Seen seen, long now) {
        byte real = PrivateGlow.realFlags(seen.entity);
        if (real != seen.realFlags || now % RESEND_INTERVAL == 0) {
            seen.realFlags = real;
            PrivateGlow.sendFlags(player, seen.entity, (byte) (real | PrivateGlow.GLOWING_FLAG));
        }
    }

    private static void stopGlow(ServerPlayer player, Seen seen) {
        boolean gone = seen.entity.isRemoved() || seen.entity.level() != player.level();
        if (!gone) {
            PrivateGlow.sendFlags(player, seen.entity, PrivateGlow.realFlags(seen.entity));
        }
        if (seen.inTeam) {
            player.connection.send(ClientboundSetPlayerTeamPacket.createPlayerPacket(
                    SIGHT_TEAM, seen.entity.getScoreboardName(), ClientboundSetPlayerTeamPacket.Action.REMOVE));
        }
    }

    private static void clear(ServerPlayer player, Sight sight) {
        for (Seen seen : sight.seen.values()) {
            stopGlow(player, seen);
        }
        sight.seen.clear();
    }

    // O relógio da luneta: a visão, a Cegueira (até ela acabar ou sair com leite) e o que sobrar da recarga
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        long priceEnd = player.getData(IcarusRegistry.KNOWLEDGE_PRICE_END);
        if (priceEnd != 0L && (priceEnd <= player.level().getGameTime() || !player.hasEffect(MobEffects.BLINDNESS))) {
            priceEnd = 0L;
            player.setData(IcarusRegistry.KNOWLEDGE_PRICE_END, 0L);
        }
        Sight sight = ACTIVE.get(player.getUUID());
        long used = player.getData(IcarusRegistry.KNOWLEDGE_USED);
        SkillClocks.sync(player, SkillClock.ICARUS_KNOWLEDGE, player.getAttributeValue(IcarusRegistry.METAL_WINGS) >= 1,
                sight == null ? 0L : sight.endsAt, SIGHT_TICKS, priceEnd, BLACKOUT_TICKS,
                used == 0L ? 0L : used + COOLDOWN_TICKS, COOLDOWN_PHASE_TICKS);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            player.setData(IcarusRegistry.KNOWLEDGE_PRICE_END, 0L);
            Sight sight = ACTIVE.remove(player.getUUID());
            if (sight != null) {
                clear(player, sight);
            }
        }
    }

    // O cliente esquece o time ao sair: na próxima vez ele é criado de novo
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        ACTIVE.remove(event.getEntity().getUUID());
        TEAM_SENT.remove(event.getEntity().getUUID());
    }
}
