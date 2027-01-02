package com.drigohhh.megusmporigins.minhoca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.skillclock.KeyPress;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.List;
import java.util.Map;
import java.util.UUID;

// Instinto (skill 2 da Minhoca Cósmica; o poder do NeoOrigins só roda /megusmp_origins_worm_instinct): uma tecla só, que
// faz o que a forma atual sabe fazer.
// - Cósmica: começa a flutuar ou pousa (como os dois toques no espaço);
// - Aquática: sente as estruturas por perto (nível 20);
// - Deserta: um toque mergulha na terra, segurar sente as estruturas por perto;
// - Infernal: agarra quem está na mira e, de novo, arremessa (nível 25);
// - Espacial: conjura um raio no domínio ou na tempestade; fora deles, o voo curto.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class WormInstinct {
    // Segurando por isso é "segurar"; soltando antes, é um toque. Só a Deserta separa os dois
    private static final int HOLD_TICKS = 8;

    private static final KeyPress KEY = new KeyPress();
    // Quando cada Deserta apertou a tecla, esperando para saber se é um toque
    private static final Map<UUID, Integer> PRESSED = PlayerMemory.untilLogout();

    private WormInstinct() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_worm_instinct")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    press(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void press(ServerPlayer player) {
        if (!KEY.isFresh(player) || !CosmicWorm.isWorm(player) || !player.isAlive()) {
            return;
        }
        int stage = WormStage.of(player);
        switch (CosmicWorm.form(player)) {
            case COSMIC -> WormFlight.toggle(player);
            case AQUATIC -> AquaticForm.sense(player, stage);
            case DESERT -> {
                if (SkillKeyPayload.isHeld(player)) {
                    PRESSED.putIfAbsent(player.getUUID(), player.server.getTickCount());
                } else {
                    DesertForm.dig(player);
                }
            }
            case INFERNAL -> WormGrab.press(player, stage);
            case SPATIAL -> SpatialForm.instinct(player);
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (PRESSED.isEmpty()) {
            return;
        }
        for (Map.Entry<UUID, Integer> entry : List.copyOf(PRESSED.entrySet())) {
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            boolean held = player != null && SkillKeyPayload.isHeld(player);
            boolean longEnough = event.getServer().getTickCount() - entry.getValue() >= HOLD_TICKS;
            if (held && !longEnough) {
                continue;
            }
            PRESSED.remove(entry.getKey());
            if (player == null || !player.isAlive() || !CosmicWorm.isForm(player, WormForm.DESERT)) {
                continue;
            }
            if (held) {
                DesertForm.sense(player, WormStage.of(player));
            } else {
                DesertForm.dig(player);
            }
        }
    }

    // Ainda não chegou no nível desta habilidade
    static void refuseLevel(ServerPlayer player, int stage) {
        player.displayClientMessage(Component.translatable("message.megusmp_origins.worm.instinct_level",
                WormStage.level(stage)).withStyle(ChatFormatting.GRAY), true);
    }

    static void clearCooldowns(ServerPlayer player) {
        WormFlight.clear(player);
        StructureSense.COOLDOWN.clear(player);
        DesertForm.DIG_COOLDOWN.clear(player);
        SpatialForm.LIGHTNING_COOLDOWN.clear(player);
        WormGrab.COOLDOWN.clear(player);
        Catalysts.PLACE_COOLDOWN.clear(player);
    }
}
