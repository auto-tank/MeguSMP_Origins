package com.drigohhh.megusmporigins.encrid;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.encrid.EncridRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.PrivateGlowTracker;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Ecolocalização Sísmica: o poder do NeoOrigins só roda /megusmp_origins_seismic_echo. A recarga de 20s só começa quando o pulso
// acaba (15s de pulso + 20s de recarga) e é do MeguSMP Origins, com o relógio do fragmento de ametista acima da fome
// (SkillClock.SEISMIC_ECHO: o pulso e depois a recarga inteira). A Encrid soca o chão: um ressoar grave de ametista e um
// anel de poeira que se abre até 16 blocos.
// - Por 15s toda criatura viva (e jogador) a até 16 blocos do ponto do golpe fica com contorno lilás, visível só para
//   ela, inclusive através de paredes (util/PrivateGlowTracker, o mesmo método do O conhecimento é o seu sol do Ícarus).
//   Quem entra no raio durante o pulso também acende, e quem sai apaga. Não conta suportes de armadura nem espectadores.
// - Visão Noturna pelos mesmos 15s (EncridVision, renovada a cada 1s para não piscar no fim, e que não apaga a da noite
//   dos Olhos de Quartzo).
// - Estilhaça os blocos da tag megusmp_origins:encrid_shatterable (teias e espeleotemas pontudos) a até 4 blocos, como se
//   quebrados à mão (a teia não dá nada, o espeleotema cai como item). Respeita proteção de spawn, modo aventura e
//   claims (o BreakEvent do NeoForge, que o Open Parties and Claims ouve).
// - Custa 2 pernis (4 pontos) da barra de fome, até zerar: nunca deixa de sair por fome. No criativo não custa.
// - Morrer, sair do jogo ou trocar de dimensão encerra o pulso, e a recarga começa nessa hora.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class SeismicEcholocation {
    public static final int PULSE_TICKS = 15 * 20;
    // Contada a partir do fim do pulso
    private static final int COOLDOWN_TICKS = 20 * 20;
    private static final double RANGE = 16.0;
    private static final int SHATTER_RANGE = 4;
    private static final int HUNGER_COST = 4;
    // De quanto em quanto tempo procura quem entrou ou saiu do raio
    private static final int SCAN_INTERVAL = 5;
    // A Visão Noturna (15s) é renovada nesse ritmo enquanto o pulso dura, para nunca chegar aos últimos 10s, que piscam
    private static final int VISION_RENEW_INTERVAL = 20;
    // O anel de poeira: um a cada 2 ticks, 2 blocos mais largo que o anterior, até os 16 blocos
    private static final int RING_EVERY = 2;
    private static final double RING_STEP = 2.0;
    private static final double RING_SPACING = 1.6;

    private static final PrivateGlowTracker GLOW =
            new PrivateGlowTracker("megusmp_origins_seismic_echo", ChatFormatting.LIGHT_PURPLE);

    // Só no servidor: o pulso de cada Encrid
    private static final Map<UUID, Pulse> ACTIVE = new HashMap<>();

    private SeismicEcholocation() {}

    private record Pulse(Level level, Vec3 origin, long startedAt, long endsAt) {}

    public static boolean isEncrid(Player player) {
        return player.getAttributeValue(EncridRegistry.ENCRID) > 0;
    }

    // Chamado pelo poder no NeoOrigins (que roda comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_seismic_echo")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    start(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void start(ServerPlayer player) {
        // Com o pulso ligado, a tecla não faz nada
        if (!SkillClocks.freshPress(player, SkillClock.SEISMIC_ECHO) || ACTIVE.containsKey(player.getUUID())
                || SkillClocks.refuseIfCooling(player, player.getData(EncridRegistry.ECHO_COOLDOWN_FROM),
                COOLDOWN_TICKS, "Ecolocalização Sísmica")) {
            return;
        }
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        Pulse pulse = new Pulse(level, player.position(), now, now + PULSE_TICKS);
        ACTIVE.put(player.getUUID(), pulse);
        // A recarga começa quando o pulso acabar (se ele for interrompido antes, end() traz para a hora da interrupção)
        player.setData(EncridRegistry.ECHO_COOLDOWN_FROM, pulse.endsAt());

        if (!player.isCreative()) {
            payHunger(player);
        }
        player.swing(InteractionHand.MAIN_HAND, true);
        impact(level, pulse.origin());
        shatter(level, player);
        EncridVision.grant(player, EncridVision.Source.ECHO);
        scan(player, pulse);
    }

    // O esforço do golpe: 2 pernis da barra, até zerar (a saturação nunca fica acima da fome, como no vanilla)
    private static void payHunger(ServerPlayer player) {
        FoodData food = player.getFoodData();
        int left = Math.max(0, food.getFoodLevel() - HUNGER_COST);
        food.setFoodLevel(left);
        if (food.getSaturationLevel() > left) {
            food.setSaturation(left);
        }
    }

    // O soco no chão: o baque e o ressoar grave de ametista, com o chão espirrando nos pés
    private static void impact(ServerLevel level, Vec3 origin) {
        level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.MACE_SMASH_GROUND, SoundSource.PLAYERS,
                0.8f, 0.7f);
        level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS,
                2.0f, 0.5f);
        BlockState ground = level.getBlockState(BlockPos.containing(origin.x, origin.y - 0.2, origin.z));
        if (!ground.isAir()) {
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), origin.x, origin.y + 0.1,
                    origin.z, 24, 0.4, 0.05, 0.4, 0.15);
        }
    }

    // Um anel de poeira no raio dado, na altura do golpe: só onde há chão embaixo
    private static void ring(ServerLevel level, Vec3 origin, double radius) {
        int points = Math.max(8, (int) Math.ceil(2 * Math.PI * radius / RING_SPACING));
        for (int i = 0; i < points; i++) {
            double angle = 2 * Math.PI * i / points;
            double x = origin.x + Math.cos(angle) * radius;
            double z = origin.z + Math.sin(angle) * radius;
            BlockState ground = level.getBlockState(BlockPos.containing(x, origin.y - 0.2, z));
            if (!ground.isAir()) {
                level.sendParticles(new BlockParticleOption(ParticleTypes.DUST_PILLAR, ground), x, origin.y + 0.1, z,
                        1, 0.05, 0.0, 0.05, 0.0);
            }
        }
    }

    private static void shatter(ServerLevel level, ServerPlayer player) {
        BlockPos center = player.blockPosition();
        int rangeSqr = SHATTER_RANGE * SHATTER_RANGE;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-SHATTER_RANGE, -SHATTER_RANGE, -SHATTER_RANGE),
                center.offset(SHATTER_RANGE, SHATTER_RANGE, SHATTER_RANGE))) {
            if (pos.distSqr(center) > rangeSqr) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (!state.is(EncridRegistry.SHATTERABLE)) {
                continue;
            }
            BlockPos target = pos.immutable();
            if (!player.mayInteract(level, target) || CommonHooks.fireBlockBreak(level,
                    player.gameMode.getGameModeForPlayer(), player, target, state).isCanceled()) {
                continue;
            }
            level.destroyBlock(target, !player.isCreative(), player);
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (Iterator<Map.Entry<UUID, Pulse>> it = ACTIVE.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Pulse> entry = it.next();
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                it.remove();
                continue;
            }
            Pulse pulse = entry.getValue();
            long now = pulse.level().getGameTime();
            if (now >= pulse.endsAt() || player.level() != pulse.level()) {
                it.remove();
                end(player, pulse);
                continue;
            }
            long elapsed = now - pulse.startedAt();
            double radius = RING_STEP * (elapsed / RING_EVERY + 1);
            if (elapsed % RING_EVERY == 0 && radius <= RANGE) {
                ring(player.serverLevel(), pulse.origin(), radius);
            }
            if (elapsed % SCAN_INTERVAL == 0) {
                scan(player, pulse);
            }
            if (elapsed % VISION_RENEW_INTERVAL == 0) {
                EncridVision.grant(player, EncridVision.Source.ECHO);
            }
            GLOW.tick(player, now);
        }
    }

    private static void scan(ServerPlayer player, Pulse pulse) {
        Vec3 origin = pulse.origin();
        List<LivingEntity> sensed = player.level().getEntitiesOfClass(LivingEntity.class,
                new AABB(origin, origin).inflate(RANGE), entity -> isSensed(player, origin, entity));
        GLOW.show(player, sensed);
    }

    private static boolean isSensed(ServerPlayer player, Vec3 origin, LivingEntity entity) {
        return entity != player && entity.isAlive() && !entity.isSpectator() && !(entity instanceof ArmorStand)
                && entity.distanceToSqr(origin) <= RANGE * RANGE;
    }

    private static void end(ServerPlayer player, Pulse pulse) {
        startCooldownIfCut(player, pulse);
        GLOW.clear(player);
        EncridVision.release(player, EncridVision.Source.ECHO);
    }

    // Pulso interrompido antes da hora (morte, saída do jogo, troca de dimensão): a recarga começa agora
    private static void startCooldownIfCut(ServerPlayer player, Pulse pulse) {
        long now = player.level().getGameTime();
        if (now < pulse.endsAt()) {
            player.setData(EncridRegistry.ECHO_COOLDOWN_FROM, now);
        }
    }

    // O relógio do fragmento de ametista: o pulso e depois os 20s da recarga
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Pulse pulse = ACTIVE.get(player.getUUID());
        long from = player.getData(EncridRegistry.ECHO_COOLDOWN_FROM);
        SkillClocks.sync(player, SkillClock.SEISMIC_ECHO, isEncrid(player), pulse == null ? 0L : pulse.endsAt(),
                PULSE_TICKS, 0L, 0, from == 0L ? 0L : from + COOLDOWN_TICKS, COOLDOWN_TICKS);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Pulse pulse = ACTIVE.remove(player.getUUID());
            if (pulse != null) {
                end(player, pulse);
            }
        }
    }

    // O cliente esquece o time ao sair: na próxima vez ele é criado de novo. A recarga é salva depois deste evento.
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        Pulse pulse = ACTIVE.remove(event.getEntity().getUUID());
        if (pulse != null && event.getEntity() instanceof ServerPlayer player) {
            startCooldownIfCut(player, pulse);
        }
        GLOW.forget(event.getEntity().getUUID());
    }
}
