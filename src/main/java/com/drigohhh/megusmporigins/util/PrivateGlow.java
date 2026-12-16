package com.drigohhh.megusmporigins.util;

import net.minecraft.ChatFormatting;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.util.List;

// Contorno brilhante que só UM jogador vê: o servidor manda só a ele as flags vanilla da entidade com o brilho ligado,
// e põe a entidade num time colorido que só existe no cliente dele (nunca entra no placar do servidor). Nada muda no
// mundo. Usado pela Audição Aguçada (Sculk Demon) e pelo O conhecimento é o seu sol (Réplica de Ícarus).
public final class PrivateGlow {
    public static final byte GLOWING_FLAG = 1 << 6;

    private PrivateGlow() {}

    public static PlayerTeam createTeam(String name, ChatFormatting color) {
        PlayerTeam team = new PlayerTeam(new Scoreboard(), name);
        team.setColor(color);
        return team;
    }

    public static byte realFlags(Entity entity) {
        return entity.getEntityData().get(Entity.DATA_SHARED_FLAGS_ID);
    }

    public static void sendFlags(ServerPlayer viewer, Entity entity, byte flags) {
        viewer.connection.send(new ClientboundSetEntityDataPacket(entity.getId(),
                List.of(SynchedEntityData.DataValue.create(Entity.DATA_SHARED_FLAGS_ID, flags))));
    }
}
