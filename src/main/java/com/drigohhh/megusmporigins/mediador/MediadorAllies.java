package com.drigohhh.megusmporigins.mediador;

import com.drigohhh.megusmporigins.compat.FtbTeamsCompat;
import com.drigohhh.megusmporigins.compat.SummonerCompat;
import com.drigohhh.megusmporigins.monarca.Spectres;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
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

    // Quem uma skill de dano do jogador pode acertar (a Aversão, as chamas e a passiva do Fragmento de Dragão): vivo, sem
    // ser espectador, suporte de armadura, invulnerável nem aliado; um jogador também precisa poder levar dano dele (PvP
    // ligado, fora do criativo)
    public static boolean isHarmableFoe(ServerPlayer player, LivingEntity target) {
        if (target == player || !target.isAlive() || target.isSpectator() || target instanceof ArmorStand
                || target.isInvulnerable() || isAlly(player, target)) {
            return false;
        }
        if (target instanceof Player other) {
            return !other.getAbilities().invulnerable && player.canHarmPlayer(other);
        }
        return true;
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
