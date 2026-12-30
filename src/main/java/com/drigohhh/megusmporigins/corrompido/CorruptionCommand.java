package com.drigohhh.megusmporigins.corrompido;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.corrompido.CorrompidoRegistry;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Collection;

// Comando da staff para testar a Barra de Corrupção (OP nível 2):
// - /megusmp_origins_corrupcao <jogadores>: mostra quanto falta na barra de cada um;
// - /megusmp_origins_corrupcao <jogadores> <minutos>: quantos minutos faltam para o aviso, de 180 (barra cheia, como
//   quem acabou de comer) a -30 (o degrau injogável). 0 = o aviso e o 1º degrau; de -1 a -29 = o 1º degrau, faltando
//   esse tanto para o 2º. Só vale para Corrompidos. Os degraus, os avisos e os efeitos acompanham no próximo segundo.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class CorruptionCommand {
    private static final int MAX_MINUTES = CorrompidoRegistry.WARNING_SECONDS / 60;
    private static final int MIN_MINUTES = -(CorrompidoRegistry.FINAL_SECONDS - CorrompidoRegistry.WARNING_SECONDS) / 60;

    private CorruptionCommand() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_corrupcao")
                .requires(source -> source.hasPermission(2))
                .then(Commands.argument("jogadores", EntityArgument.players())
                        .executes(CorruptionCommand::show)
                        .then(Commands.argument("minutos", IntegerArgumentType.integer(MIN_MINUTES, MAX_MINUTES))
                                .executes(CorruptionCommand::set))));
    }

    private static int show(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        Collection<ServerPlayer> players = EntityArgument.getPlayers(context, "jogadores");
        int shown = 0;
        for (ServerPlayer player : players) {
            if (!Corrupted.isCorrupted(player)) {
                context.getSource().sendFailure(Component.literal(name(player) + " não é Corrompido."));
                continue;
            }
            Component line = Component.literal(name(player) + ": " + describe(remainingMinutes(player)));
            context.getSource().sendSuccess(() -> line, false);
            shown++;
        }
        return shown;
    }

    private static int set(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        Collection<ServerPlayer> players = EntityArgument.getPlayers(context, "jogadores");
        int minutes = IntegerArgumentType.getInteger(context, "minutos");
        int changed = 0;
        for (ServerPlayer player : players) {
            if (!Corrupted.isCorrupted(player)) {
                context.getSource().sendFailure(Component.literal(name(player) + " não é Corrompido: nada mudou."));
                continue;
            }
            Corrupted.setRemainingMinutes(player, minutes);
            Component line = Component.literal("Barra de Corrupção de " + name(player) + ": " + describe(minutes));
            context.getSource().sendSuccess(() -> line, true);
            changed++;
        }
        return changed;
    }

    private static int remainingMinutes(ServerPlayer player) {
        return (int) Math.floor((CorrompidoRegistry.WARNING_SECONDS - Corrupted.elapsed(player)) / 60.0);
    }

    private static String describe(int minutes) {
        if (minutes > 0) {
            return "faltam " + minutes + " min para o aviso (estável)";
        }
        if (minutes > MIN_MINUTES) {
            return "1º degrau, faltam " + (minutes - MIN_MINUTES) + " min para o injogável";
        }
        return "2º degrau (injogável)";
    }

    private static String name(ServerPlayer player) {
        return player.getGameProfile().getName();
    }
}
