package com.drigohhh.megusmporigins.compat;

import com.drigohhh.megusmporigins.compat.ftbquests.PartyItemDetection;
import com.drigohhh.megusmporigins.compat.ftbquests.PersonalQuestFile;
import com.drigohhh.megusmporigins.compat.ftbquests.PersonalQuestsClient;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;

// Quests individuais no FTB Quests (opcional): ele guarda o progresso por time do FTB Teams, sem opção para mudar, e uma
// quest feita por um valia para a party toda. Aqui cada jogador usa sempre os dados do time individual dele (que continua
// existindo dentro de uma party, com o UUID do jogador). Sem mixin: o PersonalQuestFile entra no lugar do arquivo de
// quests do servidor. As classes do FTB Quests só são tocadas com o mod presente.
public final class FtbQuestsCompat {
    private FtbQuestsCompat() {}

    public static void register() {
        if (!ModList.get().isLoaded("ftbquests")) {
            return;
        }
        NeoForge.EVENT_BUS.addListener(PersonalQuestFile::onServerStarting);
        PartyItemDetection.register();
        if (FMLEnvironment.dist.isClient()) {
            NeoForge.EVENT_BUS.addListener(PersonalQuestsClient::onClientTick);
        }
    }
}
