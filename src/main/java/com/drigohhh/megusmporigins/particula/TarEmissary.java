package com.drigohhh.megusmporigins.particula;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// A tecla do Emissário do Piche (o poder do NeoOrigins só roda /megusmp_origins_tar): um toque rápido cobre a arma da mão de
// piche (TarWeapons); segurar por 0,5s ativa o Domínio de Piche (TarDomain). O mesmo esquema de toque/segurar do Blade
// Domain (com SkillKeyPayload).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class TarEmissary {
    private static final int HOLD_TICKS = 10;

    // Só no servidor: a contagem de apertos no último uso (segurar a tecla não repete) e quem está segurando a tecla,
    // ainda sem saber se é toque ou Domínio, há quantos ticks
    private static final Map<UUID, Integer> LAST_PRESS = new HashMap<>();
    private static final Map<UUID, Integer> HOLDING = new HashMap<>();

    private TarEmissary() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_tar")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    press(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static boolean freshPress(ServerPlayer player) {
        int presses = SkillKeyPayload.presses(player);
        Integer last = LAST_PRESS.put(player.getUUID(), presses);
        return last == null || presses > last;
    }

    private static void press(ServerPlayer player) {
        if (!TarStock.isParticula(player) || !freshPress(player)) {
            return;
        }
        // Num toque rápido a tecla já chega solta aqui (ver SkillKeyPayload)
        if (SkillKeyPayload.isHeld(player)) {
            HOLDING.put(player.getUUID(), 0);
        } else {
            TarWeapons.coatHeld(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Integer ticks = HOLDING.get(player.getUUID());
        if (ticks == null) {
            return;
        }
        // Morreu, virou espectador ou abriu um menu no meio: não é toque nem Domínio
        if (player.isDeadOrDying() || player.isSpectator() || player.containerMenu != player.inventoryMenu
                || !TarStock.isParticula(player)) {
            HOLDING.remove(player.getUUID());
        } else if (!SkillKeyPayload.isHeld(player)) {
            HOLDING.remove(player.getUUID());
            TarWeapons.coatHeld(player);
        } else if (ticks + 1 >= HOLD_TICKS) {
            HOLDING.remove(player.getUUID());
            TarDomain.activate(player);
        } else {
            HOLDING.put(player.getUUID(), ticks + 1);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_PRESS.remove(event.getEntity().getUUID());
        HOLDING.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        LAST_PRESS.clear();
        HOLDING.clear();
    }
}
