package com.drigohhh.megusmporigins.compat;

import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import net.neoforged.fml.ModList;

import java.util.UUID;

// Os times do FTB Teams, sem depender dele: sem o mod (singleplayer, testes), cada jogador é o próprio time. As classes
// do FTB Teams só são tocadas dentro de Api, que só carrega com o mod presente.
public final class FtbTeamsCompat {
    private static final boolean LOADED = ModList.get().isLoaded("ftbteams");

    private FtbTeamsCompat() {}

    // Dois jogadores no mesmo time (o próprio jogador conta como do time dele). Só no servidor.
    public static boolean sameTeam(UUID a, UUID b) {
        if (a.equals(b)) {
            return true;
        }
        return LOADED && Api.sameTeam(a, b);
    }

    private static final class Api {
        static boolean sameTeam(UUID a, UUID b) {
            FTBTeamsAPI.API api = FTBTeamsAPI.api();
            return api.isManagerLoaded() && api.getManager().arePlayersInSameTeam(a, b);
        }
    }
}
