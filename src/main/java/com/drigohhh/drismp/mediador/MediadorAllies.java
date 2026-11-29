package com.drigohhh.drismp.mediador;

import com.drigohhh.drismp.compat.FtbTeamsCompat;
import com.drigohhh.drismp.compat.SummonerCompat;
import com.drigohhh.drismp.monarca.Spectres;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

// Quem é do lado do Mediador Fundamental (o Graviton e o Glúon não mexem com eles): ele, os jogadores do time dele
// (FTB Teams, ver FtbTeamsCompat) e o que é deles: espectros do Monarca, bichos domesticados, invocações e projéteis
// (o dono pelo SummonerCompat; um projétil de um espectro vale o dono do espectro). Só no servidor.
public final class MediadorAllies {
    // Projétil de uma invocação de um jogador: no máximo esses passos até chegar num jogador
    private static final int MAX_DEPTH = 3;

    private MediadorAllies() {}

    public static boolean isAlly(ServerPlayer mediador, Entity entity) {
        return isAlly(mediador, entity, 0);
    }

    private static boolean isAlly(ServerPlayer mediador, Entity entity, int depth) {
        if (entity == mediador) {
            return true;
        }
        if (entity instanceof Player player) {
            return FtbTeamsCompat.sameTeam(mediador.getUUID(), player.getUUID());
        }
        if (depth >= MAX_DEPTH) {
            return false;
        }
        ServerPlayer spectreOwner = Spectres.ownerOf(entity);
        if (spectreOwner != null) {
            return FtbTeamsCompat.sameTeam(mediador.getUUID(), spectreOwner.getUUID());
        }
        Entity owner = SummonerCompat.summonerOf(entity);
        return owner != null && owner != entity && isAlly(mediador, owner, depth + 1);
    }
}
