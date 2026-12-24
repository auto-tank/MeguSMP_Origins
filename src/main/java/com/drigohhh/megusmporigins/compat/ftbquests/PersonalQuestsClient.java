package com.drigohhh.megusmporigins.compat.ftbquests;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.quest.BaseQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.api.client.KnownClientPlayer;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.UUID;

// O cliente do FTB Quests: o livro já usa os dados que o servidor manda (os do jogador, ver PersonalQuestFile), mas o
// resto (as barreiras de quest, a permissão de editar) busca os dados pelo ID da party. Aqui o ID dela aponta para os
// dados do próprio jogador.
public final class PersonalQuestsClient {
    private static Field teamDataMap;
    private static boolean failed;

    // A party apontada agora e o arquivo em que ela foi apontada (ele é trocado a cada sincronização das quests)
    private static ClientQuestFile aliasFile;
    private static UUID aliasId;

    private PersonalQuestsClient() {}

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientQuestFile file = ClientQuestFile.INSTANCE;
        if (failed || minecraft.player == null || file == null || file.selfTeamData == null
                || !FTBTeamsAPI.api().isClientManagerLoaded()) {
            return;
        }
        // Só com os dados do jogador: num servidor sem as quests individuais, são os da party e já estão no ID dela
        UUID self = minecraft.player.getUUID();
        TeamData own = file.selfTeamData;
        UUID team = FTBTeamsAPI.api().getClientManager().getKnownPlayer(self).map(KnownClientPlayer::teamId).orElse(self);
        UUID wanted = own.getTeamId().equals(self) && !team.equals(self) ? team : null;

        Map<UUID, TeamData> data = teamDataMap(file);
        if (data == null) {
            return;
        }
        if (aliasFile == file && aliasId != null && !aliasId.equals(wanted)) {
            data.remove(aliasId);
        }
        aliasFile = file;
        aliasId = wanted;
        if (wanted != null && data.get(wanted) != own) {
            data.put(wanted, own);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<UUID, TeamData> teamDataMap(ClientQuestFile file) {
        try {
            if (teamDataMap == null) {
                Field field = BaseQuestFile.class.getDeclaredField("teamDataMap");
                field.setAccessible(true);
                teamDataMap = field;
            }
            return (Map<UUID, TeamData>) teamDataMap.get(file);
        } catch (ReflectiveOperationException | RuntimeException e) {
            failed = true;
            MeguSMPOrigins.LOGGER.error("[MeguSMP Origins] Quests individuais: o cliente do FTB Quests mudou", e);
            return null;
        }
    }
}
