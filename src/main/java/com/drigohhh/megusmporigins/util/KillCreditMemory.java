package com.drigohhh.megusmporigins.util;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Quem o jogador estava enfrentando quando entrou numa habilidade de fuga que mata se ele demorar (o Fora do Rascunho
// do Inacabado, o Abyss Veil do Abysswalker). O vanilla só lembra quem bateu por 5s, e a morte nelas vem depois disso:
// sem isto a mensagem de morte sairia sem o "enquanto fugia de". Antes do dano que pode matar, restore devolve esse
// crédito (a mensagem usa a variante .player, e a kill conta para quem ele fugia). Só no servidor; cada habilidade tem
// a sua instância.
public final class KillCreditMemory {
    private record Credit(UUID entity, boolean player) {}

    private final Map<UUID, Credit> credits = new HashMap<>();

    // Ao entrar: guarda quem tem o crédito agora (quem bateu nos últimos 5s), se alguém
    public void remember(ServerPlayer player) {
        LivingEntity credit = player.getKillCredit();
        if (credit == null || credit == player) {
            credits.remove(player.getUUID());
        } else {
            credits.put(player.getUUID(), new Credit(credit.getUUID(), credit instanceof Player));
        }
    }

    // Antes do dano que pode matar: se ninguém bateu nele desde então, o crédito volta para quem ele fugia (se ainda
    // estiver no servidor, ou vivo e no mesmo mundo, no caso de um mob)
    public void restore(ServerPlayer player) {
        Credit credit = credits.get(player.getUUID());
        if (credit == null || player.getKillCredit() != null) {
            return;
        }
        Entity entity = credit.player() ? player.server.getPlayerList().getPlayer(credit.entity())
                : player.serverLevel().getEntity(credit.entity());
        if (entity instanceof Player attacker) {
            player.setLastHurtByPlayer(attacker);
        } else if (entity instanceof LivingEntity mob && mob.isAlive()) {
            player.setLastHurtByMob(mob);
        }
    }

    // Ao sair da habilidade (ou do jogo)
    public void forget(ServerPlayer player) {
        credits.remove(player.getUUID());
    }
}
