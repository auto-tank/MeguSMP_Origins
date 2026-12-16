package com.drigohhh.megusmporigins.admin;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Function;

// Base comum dos pares de comandos "esconder/mostrar" (hidetab/showtab, hidename/showname).
// Avisos vão só para quem usou o comando e para os jogadores afetados, nunca para o servidor todo.
final class HideCommands {

    @FunctionalInterface
    interface Toggle {
        // Retorna true se o estado do jogador mudou
        boolean apply(MinecraftServer server, GameProfile profile, boolean hide);
    }

    private HideCommands() {}

    // "where" completa as frases: "Seu nome <where> foi escondido."
    static void register(CommandDispatcher<CommandSourceStack> dispatcher, String hideCommand, String showCommand,
                         String where, Toggle toggle, Function<MinecraftServer, Collection<String>> hiddenNames) {
        dispatcher.register(Commands.literal(hideCommand)
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> list(ctx.getSource(), where, hiddenNames))
                .then(targets(where, toggle, true)));

        dispatcher.register(Commands.literal(showCommand)
                .requires(source -> source.hasPermission(2))
                .then(targets(where, toggle, false)));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, GameProfileArgument.Result> targets(String where, Toggle toggle, boolean hide) {
        return Commands.argument("targets", GameProfileArgument.gameProfile())
                .executes(ctx -> run(ctx.getSource(), GameProfileArgument.getGameProfiles(ctx, "targets"), where, toggle, hide));
    }

    private static int run(CommandSourceStack source, Collection<GameProfile> profiles, String where, Toggle toggle, boolean hide) {
        MinecraftServer server = source.getServer();
        List<GameProfile> changed = new ArrayList<>();
        for (GameProfile profile : profiles) {
            if (toggle.apply(server, profile, hide)) {
                changed.add(profile);
            }
        }

        if (changed.isEmpty()) {
            source.sendFailure(Component.literal("Nada mudou: o nome " + where + " já estava " + (hide ? "escondido." : "visível.")));
            return 0;
        }

        String state = hide ? "foi escondido" : "está visível novamente";
        Component personal = Component.literal("Seu nome " + where + " " + state + ".");
        ServerPlayer executor = source.getPlayer();

        // Quem usou o comando recebe só o retorno abaixo, então nunca vê a mensagem duas vezes
        for (GameProfile profile : changed) {
            ServerPlayer target = server.getPlayerList().getPlayer(profile.getId());
            if (target != null && target != executor) {
                target.sendSystemMessage(personal);
            }
        }

        Component feedback;
        if (changed.size() > 1) {
            feedback = Component.literal("Nome " + where + (hide ? " escondido" : " visível novamente") + " para " + changed.size() + " jogadores.");
        } else if (executor != null && executor.getUUID().equals(changed.get(0).getId())) {
            feedback = personal;
        } else {
            feedback = Component.literal("Nome de " + changed.get(0).getName() + " " + where + " " + state + ".");
        }
        source.sendSuccess(() -> feedback, false);
        return changed.size();
    }

    private static int list(CommandSourceStack source, String where, Function<MinecraftServer, Collection<String>> hiddenNames) {
        List<String> names = hiddenNames.apply(source.getServer()).stream()
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();

        String message = names.isEmpty()
                ? "Nenhum nome escondido " + where + "."
                : "Nomes escondidos " + where + " (" + names.size() + "): " + String.join(", ", names);
        source.sendSuccess(() -> Component.literal(message), false);
        return names.size();
    }
}
