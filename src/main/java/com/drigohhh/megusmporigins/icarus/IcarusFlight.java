package com.drigohhh.megusmporigins.icarus;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.icarus.IcarusRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

// Alcançar os céus?: o poder do NeoOrigins só roda /megusmp_origins_icarus_flight. A recarga de 10 min (contada a partir do uso)
// é do MeguSMP Origins, com o relógio da elytra acima da fome (SkillClock.ICARUS_FLIGHT: o voo e depois a recarga). Por 5 min
// a Réplica de Ícarus voa como com uma elytra, sem precisar dela no peito: o voo é o power
// neoorigins:natural_glide (megusmp_origins:replica_icarus/voo_das_asas), concedido e revogado com /power grant|revoke, como o
// Fora do Rascunho do Inacabado. O power não desenha nada: as asas de metal são sempre desenhadas pelo próprio MeguSMP Origins
// (client/MetalWingsLayer), dobradas; enquanto a skill dura, o atributo megusmp_origins:metal_wings sobe para 2 e elas abrem.
// - Planando, dois toques rápidos no pulo batem as asas, com o impulso de um foguete (IcarusFlap).
// - Faltando 10s, um aviso (som e mensagem na barra de ação). Ao acabar as asas fecham e, se ele estiver no ar, cai.
// - Morrer, sair do jogo ou perder a origem encerra o voo na hora.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class IcarusFlight {
    public static final int DURATION_TICKS = 5 * 60 * 20;
    public static final int WARNING_TICKS = 10 * 20;
    private static final int COOLDOWN_TICKS = 10 * 60 * 20;
    // A fase da recarga no relógio, depois do voo inteiro
    private static final int COOLDOWN_PHASE_TICKS = COOLDOWN_TICKS - DURATION_TICKS;
    private static final String FLIGHT_POWER = "megusmp_origins:replica_icarus/voo_das_asas";
    private static final ResourceLocation OPEN_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "icarus_wings_open");

    // Tick do jogo em que o voo de cada jogador acaba (só no servidor)
    private static final Map<UUID, Long> ACTIVE = new HashMap<>();

    private IcarusFlight() {}

    // Chamado pelo poder no NeoOrigins (que roda comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_icarus_flight")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    start(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void start(ServerPlayer player) {
        if (!SkillClocks.freshPress(player, SkillClock.ICARUS_FLIGHT)
                || SkillClocks.refuseIfCooling(player, player.getData(IcarusRegistry.FLIGHT_USED), COOLDOWN_TICKS, "Alcançar os céus?")) {
            return;
        }
        boolean wasActive = ACTIVE.containsKey(player.getUUID());
        long now = player.level().getGameTime();
        ACTIVE.put(player.getUUID(), now + DURATION_TICKS);
        player.setData(IcarusRegistry.FLIGHT_USED, now);
        if (wasActive) {
            return;
        }
        powerCommand(player, "grant");
        AttributeInstance wings = player.getAttribute(IcarusRegistry.METAL_WINGS);
        if (wings != null) {
            wings.addOrUpdateTransientModifier(new AttributeModifier(OPEN_ID, 1.0, AttributeModifier.Operation.ADD_VALUE));
        }
        play(player, SoundEvents.ARMOR_EQUIP_ELYTRA.value(), 1.0f, 0.7f);
        play(player, SoundEvents.PISTON_EXTEND, 0.6f, 1.3f);
    }

    private static void stop(ServerPlayer player, boolean effects) {
        ACTIVE.remove(player.getUUID());
        powerCommand(player, "revoke");
        AttributeInstance wings = player.getAttribute(IcarusRegistry.METAL_WINGS);
        if (wings != null) {
            wings.removeModifier(OPEN_ID);
        }
        if (effects) {
            play(player, SoundEvents.PISTON_CONTRACT, 0.6f, 1.1f);
            play(player, SoundEvents.CHAIN_BREAK, 1.0f, 0.6f);
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (Iterator<Map.Entry<UUID, Long>> it = ACTIVE.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Long> entry = it.next();
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                it.remove();
                continue;
            }
            long left = entry.getValue() - player.level().getGameTime();
            // Sem a origem (o power dá 1, a skill dá o outro 1) o voo acaba
            boolean lostOrigin = player.getAttributeValue(IcarusRegistry.METAL_WINGS) < 2;
            if (left <= 0 || lostOrigin) {
                it.remove();
                stop(player, true);
            } else if (left == WARNING_TICKS) {
                player.displayClientMessage(Component.literal("Suas asas começam a ceder...")
                        .withStyle(ChatFormatting.GOLD), true);
                player.playNotifySound(SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 1.0f, 1.4f);
                player.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 0.8f, 0.5f);
            }
        }
    }

    // O relógio da elytra: o voo e depois o que falta da recarga
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            long used = player.getData(IcarusRegistry.FLIGHT_USED);
            SkillClocks.sync(player, SkillClock.ICARUS_FLIGHT, player.getAttributeValue(IcarusRegistry.METAL_WINGS) >= 1,
                    ACTIVE.getOrDefault(player.getUUID(), 0L), DURATION_TICKS, 0L, 0,
                    used == 0L ? 0L : used + COOLDOWN_TICKS, COOLDOWN_PHASE_TICKS);
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && ACTIVE.containsKey(player.getUUID())) {
            stop(player, false);
        }
    }

    // Ainda está na lista de jogadores aqui, então o /power revoke o encontra
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && ACTIVE.containsKey(player.getUUID())) {
            stop(player, false);
        }
    }

    // O power concedido fica salvo pelo NeoOrigins: se o servidor caiu com o voo ativo, ele é tirado ao entrar. Vale
    // para todos (a marca da origem pode ainda não ter sido aplicada aqui) e não faz nada em quem não tem o power.
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !ACTIVE.containsKey(player.getUUID())) {
            powerCommand(player, "revoke");
        }
    }

    private static void powerCommand(ServerPlayer player, String action) {
        MinecraftServer server = player.server;
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                "power " + action + " " + player.getStringUUID() + " " + FLIGHT_POWER);
    }

    private static void play(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
    }
}
