package com.drigohhh.drismp.admin;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.GameProfileArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

// Esconde jogadores só da lista do Tab. Eles continuam no mundo, com skin e nome normais.
// Usa a flag "listed" do protocolo (1.19.3+): tudo roda no servidor.
public class TabHide {

    public static void register() {
        NeoForge.EVENT_BUS.register(TabHide.class);
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();

        dispatcher.register(Commands.literal("tabhide")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> listHidden(ctx.getSource()))
                .then(Commands.argument("targets", GameProfileArgument.gameProfile())
                        .executes(ctx -> setHidden(ctx.getSource(), GameProfileArgument.getGameProfiles(ctx, "targets"), true))));

        dispatcher.register(Commands.literal("tabshow")
                .requires(source -> source.hasPermission(2))
                .then(Commands.argument("targets", GameProfileArgument.gameProfile())
                        .executes(ctx -> setHidden(ctx.getSource(), GameProfileArgument.getGameProfiles(ctx, "targets"), false))));
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer joined)) {
            return;
        }

        // Disparado depois que o vanilla já mandou a lista completa (com todos "listed = true"),
        // então os pacotes abaixo chegam por último e prevalecem.
        MinecraftServer server = joined.server;
        TabHideData data = TabHideData.get(server);

        if (data.isHidden(joined.getUUID())) {
            broadcastListed(server, joined, false);
        }

        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            if (other != joined && data.isHidden(other.getUUID())) {
                joined.connection.send(createListedPacket(other, false));
            }
        }
    }

    private static int setHidden(CommandSourceStack source, Collection<GameProfile> profiles, boolean hide) {
        MinecraftServer server = source.getServer();
        TabHideData data = TabHideData.get(server);
        int changed = 0;

        for (GameProfile profile : profiles) {
            if (!data.setHidden(profile.getId(), hide)) {
                continue;
            }
            changed++;

            ServerPlayer online = server.getPlayerList().getPlayer(profile.getId());
            if (online != null) {
                broadcastListed(server, online, !hide);
            }
        }

        String action = hide ? "escondido(s) do" : "visível(is) no";
        if (changed == 0) {
            source.sendFailure(Component.literal("Nada mudou: o(s) jogador(es) já estava(m) " + (hide ? "escondido(s)." : "visível(is).")));
        } else {
            int count = changed;
            source.sendSuccess(() -> Component.literal(count + " jogador(es) agora " + action + " Tab."), true);
        }
        return changed;
    }

    private static int listHidden(CommandSourceStack source) {
        MinecraftServer server = source.getServer();
        List<String> names = TabHideData.get(server).getHidden().stream()
                .map(uuid -> nameOf(server, uuid))
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();

        if (names.isEmpty()) {
            source.sendSuccess(() -> Component.literal("Nenhum jogador escondido do Tab."), false);
        } else {
            source.sendSuccess(() -> Component.literal("Escondidos do Tab (" + names.size() + "): " + String.join(", ", names)), false);
        }
        return names.size();
    }

    private static String nameOf(MinecraftServer server, UUID uuid) {
        ServerPlayer online = server.getPlayerList().getPlayer(uuid);
        if (online != null) {
            return online.getGameProfile().getName();
        }
        if (server.getProfileCache() != null) {
            return server.getProfileCache().get(uuid).map(GameProfile::getName).orElse(uuid.toString());
        }
        return uuid.toString();
    }

    // Manda para todos (menos o próprio jogador, que continua se vendo no Tab)
    private static void broadcastListed(MinecraftServer server, ServerPlayer target, boolean listed) {
        ClientboundPlayerInfoUpdatePacket packet = createListedPacket(target, listed);
        for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            if (viewer != target) {
                viewer.connection.send(packet);
            }
        }
    }

    private static ClientboundPlayerInfoUpdatePacket createListedPacket(ServerPlayer player, boolean listed) {
        // O construtor vanilla sempre marca "listed = true", então trocamos a entrada pela nossa.
        // O campo "entries" é liberado em META-INF/accesstransformer.cfg.
        ClientboundPlayerInfoUpdatePacket packet = new ClientboundPlayerInfoUpdatePacket(
                EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LISTED), List.of());
        packet.entries = List.of(new ClientboundPlayerInfoUpdatePacket.Entry(
                player.getUUID(),
                player.getGameProfile(),
                listed,
                player.connection.latency(),
                player.gameMode.getGameModeForPlayer(),
                player.getTabListDisplayName(),
                null
        ));
        return packet;
    }
}
