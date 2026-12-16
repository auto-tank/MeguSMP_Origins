package com.drigohhh.megusmporigins.admin;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.mojang.authlib.GameProfile;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Collection;
import java.util.List;

// /hidename e /showname: esconde o nome acima da cabeça para todos.
// Usa um time do scoreboard com "nametagVisibility = never": o vanilla sincroniza com os
// clientes e salva no mundo sozinho. Um jogador só pode estar em um time por vez, então
// entrar aqui o tira de qualquer outro time.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class NameHide {
    private static final String TEAM_NAME = "megusmp_origins_hidename";

    private NameHide() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        HideCommands.register(event.getDispatcher(), "hidename", "showname", "acima da cabeça", NameHide::setHidden, NameHide::hiddenNames);
    }

    private static boolean setHidden(MinecraftServer server, GameProfile profile, boolean hide) {
        ServerScoreboard scoreboard = server.getScoreboard();
        String name = profile.getName();
        PlayerTeam current = scoreboard.getPlayersTeam(name);

        if (hide) {
            PlayerTeam team = getOrCreateTeam(scoreboard);
            return current != team && scoreboard.addPlayerToTeam(name, team);
        }

        if (current == null || !current.getName().equals(TEAM_NAME)) {
            return false;
        }
        scoreboard.removePlayerFromTeam(name, current);
        return true;
    }

    private static Collection<String> hiddenNames(MinecraftServer server) {
        PlayerTeam team = server.getScoreboard().getPlayerTeam(TEAM_NAME);
        return team == null ? List.of() : team.getPlayers();
    }

    private static PlayerTeam getOrCreateTeam(ServerScoreboard scoreboard) {
        PlayerTeam team = scoreboard.getPlayerTeam(TEAM_NAME);
        if (team == null) {
            team = scoreboard.addPlayerTeam(TEAM_NAME);
        }
        // Reaplica caso alguém tenha mexido no time com /team (cada setter manda um pacote, então só se mudou)
        if (team.getNameTagVisibility() != Team.Visibility.NEVER) {
            team.setNameTagVisibility(Team.Visibility.NEVER);
        }
        // Sem isso, jogadores escondidos se veriam translúcidos quando invisíveis, por serem do mesmo time
        if (team.canSeeFriendlyInvisibles()) {
            team.setSeeFriendlyInvisibles(false);
        }
        return team;
    }
}
