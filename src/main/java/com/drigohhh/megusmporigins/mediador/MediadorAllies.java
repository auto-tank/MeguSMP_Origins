package com.drigohhh.megusmporigins.mediador;

import com.drigohhh.megusmporigins.compat.FtbTeamsCompat;
import com.drigohhh.megusmporigins.compat.SummonerCompat;
import com.drigohhh.megusmporigins.monarca.Spectres;
import com.drigohhh.megusmporigins.particula.TarDomain;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;

import java.util.UUID;
import java.util.function.Predicate;

// Quem é do lado de um jogador, para as skills do mod: ele, os jogadores do time dele (FTB Teams, ver FtbTeamsCompat) e o
// que é deles: espectros do Monarca, mobs de piche, bichos domesticados, invocações e projéteis (o dono pelo
// SummonerCompat; um projétil de um espectro vale o dono do espectro). Só no servidor.
// As skills poupam os aliados (isAlly, isHarmableFoe), menos as do Superior Um e as da Aversão e Zelo, que só poupam o
// próprio jogador e o que é dele (isHarmable).
public final class MediadorAllies {
    // Projétil de uma invocação de um jogador: no máximo esses passos até chegar num jogador
    private static final int MAX_DEPTH = 3;

    private MediadorAllies() {}

    public static boolean isAlly(ServerPlayer player, Entity entity) {
        return isAlly(player.getUUID(), entity);
    }

    // Pelo UUID: vale também com o jogador fora do jogo
    public static boolean isAlly(UUID player, Entity entity) {
        return belongsTo(entity, owner -> FtbTeamsCompat.sameTeam(player, owner), 0);
    }

    // O próprio jogador e o que é dele, sem o time
    private static boolean isOwn(ServerPlayer player, Entity entity) {
        return belongsTo(entity, player.getUUID()::equals, 0);
    }

    // Quem uma skill de dano do jogador pode acertar (as chamas e a passiva do Fragmento de Dragão, as do Dark Slayer): os
    // de isHarmable, menos os aliados
    public static boolean isHarmableFoe(ServerPlayer player, LivingEntity target) {
        return isHarmable(player, target) && !isAlly(player, target);
    }

    // Quem o jogador pode ferir, aliados inclusive: vivo, sem ser espectador, suporte de armadura, invulnerável, ele mesmo
    // nem o que é dele; um jogador também precisa poder levar dano dele (PvP ligado, fora do criativo)
    public static boolean isHarmable(ServerPlayer player, LivingEntity target) {
        if (!target.isAlive() || target.isSpectator() || target instanceof ArmorStand || target.isInvulnerable()
                || isOwn(player, target)) {
            return false;
        }
        if (target instanceof Player other) {
            return !other.getAbilities().invulnerable && player.canHarmPlayer(other);
        }
        return true;
    }

    // Mob que é de algum jogador, seja quem for: bicho domesticado, espectro, invocação...
    public static boolean isOwnedByPlayer(Entity entity) {
        return !(entity instanceof Player) && belongsTo(entity, owner -> true, 0);
    }

    // A entidade é um jogador aceito, ou é de um
    private static boolean belongsTo(Entity entity, Predicate<UUID> accepted, int depth) {
        if (entity instanceof Player player) {
            return accepted.test(player.getUUID());
        }
        if (depth >= MAX_DEPTH) {
            return false;
        }
        ServerPlayer spectreOwner = Spectres.ownerOf(entity);
        if (spectreOwner != null) {
            return accepted.test(spectreOwner.getUUID());
        }
        UUID tarOwner = TarDomain.tarOwner(entity);
        if (tarOwner != null) {
            return accepted.test(tarOwner);
        }
        // Pelo UUID do dono: o bicho conta mesmo com o dono fora do jogo ou em outra dimensão
        if (entity instanceof OwnableEntity pet && pet.getOwnerUUID() != null && accepted.test(pet.getOwnerUUID())) {
            return true;
        }
        Entity owner = SummonerCompat.summonerOf(entity);
        return owner != null && owner != entity && belongsTo(owner, accepted, depth + 1);
    }
}
