package com.drigohhh.megusmporigins.admin;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.mojang.authlib.GameProfile;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

// /hidetab e /showtab: esconde jogadores só da lista do Tab, para todos (inclusive eles mesmos).
// Eles continuam no mundo, com skin e nome normais.
// Usa a flag "listed" do protocolo (1.19.3+): tudo roda no servidor.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class TabHide {

    private TabHide() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        HideCommands.register(event.getDispatcher(), "hidetab", "showtab", "no Tab", TabHide::setHidden, TabHide::hiddenNames);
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
            server.getPlayerList().broadcastAll(listedPacket(joined.getUUID(), false));
        }

        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            if (other != joined && data.isHidden(other.getUUID())) {
                joined.connection.send(listedPacket(other.getUUID(), false));
            }
        }
    }

    private static boolean setHidden(MinecraftServer server, GameProfile profile, boolean hide) {
        if (!TabHideData.get(server).setHidden(profile.getId(), hide)) {
            return false;
        }
        if (server.getPlayerList().getPlayer(profile.getId()) != null) {
            server.getPlayerList().broadcastAll(listedPacket(profile.getId(), !hide));
        }
        return true;
    }

    private static Collection<String> hiddenNames(MinecraftServer server) {
        return TabHideData.get(server).getHidden().stream()
                .map(uuid -> nameOf(server, uuid))
                .toList();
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

    private static ClientboundPlayerInfoUpdatePacket listedPacket(UUID playerId, boolean listed) {
        // O construtor vanilla sempre marca "listed = true", então trocamos a entrada pela nossa.
        // Com a ação UPDATE_LISTED só o UUID e o "listed" são lidos; o resto da entrada fica vazio.
        // O campo "entries" é liberado em META-INF/accesstransformer.cfg.
        ClientboundPlayerInfoUpdatePacket packet = new ClientboundPlayerInfoUpdatePacket(
                EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LISTED), List.of());
        packet.entries = List.of(new ClientboundPlayerInfoUpdatePacket.Entry(playerId, null, listed, 0, null, null, null));
        return packet;
    }
}
