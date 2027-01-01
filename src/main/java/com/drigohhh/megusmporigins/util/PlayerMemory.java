package com.drigohhh.megusmporigins.util;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

// Mapas por jogador, só no servidor, que se limpam sozinhos. No singleplayer e no LAN o jogo continua aberto quando o
// mundo fecha: um mapa estático que ninguém limpa leva o que guardou para o próximo mundo (um fim de recarga de um mundo
// velho, com o gameTime muito maior, deixava a skill em recarga por horas num mundo novo). Quem cria o mapa por aqui não
// precisa de onLoggedOut nem de onServerStopping para ele.
// A limpeza é no ServerStopped, e não no ServerStopping: entre os dois os jogadores ainda saem, e a saída de alguns
// começa uma recarga.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class PlayerMemory {
    private static final List<Map<UUID, ?>> UNTIL_LOGOUT = new CopyOnWriteArrayList<>();
    private static final List<Map<UUID, ?>> UNTIL_SERVER_STOPS = new CopyOnWriteArrayList<>();

    private PlayerMemory() {}

    // Esquece o jogador quando ele sai
    public static <V> Map<UUID, V> untilLogout() {
        Map<UUID, V> map = new HashMap<>();
        UNTIL_LOGOUT.add(map);
        return map;
    }

    // Continua valendo para quem sai e volta (as recargas), até o servidor parar
    public static <V> Map<UUID, V> untilServerStops() {
        Map<UUID, V> map = new HashMap<>();
        UNTIL_SERVER_STOPS.add(map);
        return map;
    }

    // LOWEST: depois de quem ainda usa o mapa na saída do jogador
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        UNTIL_LOGOUT.forEach(map -> map.remove(id));
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        UNTIL_LOGOUT.forEach(Map::clear);
        UNTIL_SERVER_STOPS.forEach(Map::clear);
    }
}
