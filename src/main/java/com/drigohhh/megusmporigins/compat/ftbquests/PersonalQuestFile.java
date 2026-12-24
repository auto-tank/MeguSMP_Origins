package com.drigohhh.megusmporigins.compat.ftbquests;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.mojang.util.UndashedUuid;
import dev.ftb.mods.ftblibrary.snbt.SNBTCompoundTag;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.api.Team;
import dev.ftb.mods.ftbteams.api.event.PlayerChangedTeamEvent;
import dev.ftb.mods.ftbteams.api.event.PlayerLoggedInAfterTeamEvent;
import dev.ftb.mods.ftbteams.api.event.TeamCreatedEvent;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.event.server.ServerStartingEvent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// O arquivo de quests do servidor com o progresso por jogador (ver FtbQuestsCompat): onde o FTB Quests pediria os dados
// da party, saem os do time individual do jogador. Os avisos e as recompensas automáticas vão junto, porque os membros
// online do time individual são só o próprio jogador.
public class PersonalQuestFile extends ServerQuestFile {
    private static final String MIGRATED_SUFFIX = ".antes-das-quests-individuais";

    public PersonalQuestFile(MinecraftServer server) {
        super(server);
    }

    // O FTB Quests cria o arquivo no ServerAboutToStart e só o carrega no ServerStarted: a troca é entre os dois
    public static void onServerStarting(ServerStartingEvent event) {
        ServerQuestFile current = ServerQuestFile.INSTANCE;
        if (current == null || current.getClass() != ServerQuestFile.class) {
            MeguSMPOrigins.LOGGER.warn("[MeguSMP Origins] Quests individuais desligadas: arquivo do FTB Quests inesperado ({})", current);
            return;
        }
        ServerQuestFile.INSTANCE = new PersonalQuestFile(event.getServer());
    }

    static Optional<Team> personalTeam(UUID player) {
        return FTBTeamsAPI.api().getManager().getPlayerTeamForPlayerID(player);
    }

    @Override
    public Optional<TeamData> getTeamData(Player player) {
        return player.level().isClientSide
                ? super.getTeamData(player)
                : personalTeam(player.getUUID()).map(this::getOrCreateTeamData);
    }

    @Override
    public TeamData getOrCreateTeamData(Entity player) {
        return personalTeam(player.getUUID()).map(this::getOrCreateTeamData).orElse(null);
    }

    // Uma party não tem progresso. É também o que cala a detecção de itens do FTB Quests para quem está numa (ela busca
    // os dados pelo ID da party, sem dizer o jogador); o PartyItemDetection faz a parte dela.
    @Override
    public TeamData getNullableTeamData(UUID id) {
        return FTBTeamsAPI.api().getManager().getTeamByID(id).filter(Team::isPartyTeam).isPresent()
                ? null
                : super.getNullableTeamData(id);
    }

    @Override
    public boolean isPlayerOnTeam(Player player, TeamData teamData) {
        return player.getUUID().equals(teamData.getTeamId());
    }

    @Override
    public void playerLoggedIn(PlayerLoggedInAfterTeamEvent event) {
        Team team = personalTeam(event.getPlayer().getUUID()).orElse(event.getTeam());
        super.playerLoggedIn(new PlayerLoggedInAfterTeamEvent(team, event.getPlayer()));
        PartyItemDetection.listen(event.getPlayer(), event.getPlayer().inventoryMenu);
    }

    @Override
    public void teamCreated(TeamCreatedEvent event) {
        if (!event.getTeam().isPartyTeam()) {
            super.teamCreated(event);
        }
    }

    // Entrar ou sair de uma party não mexe no progresso de ninguém
    @Override
    public void playerChangedTeam(PlayerChangedTeamEvent event) {}

    @Override
    public void load(boolean quests, boolean progression) {
        super.load(quests, progression);
        if (progression) {
            splitPartyProgress();
        }
    }

    // O progresso que as parties já tinham, de antes das quests individuais: cada membro fica com uma cópia (não dá para
    // saber quem fez o quê, e assim ninguém perde nada nem pega a mesma recompensa duas vezes). O arquivo da party é
    // renomeado, então isso só acontece uma vez.
    private void splitPartyProgress() {
        for (TeamData party : List.copyOf(getAllTeamData())) {
            UUID partyId = party.getTeamId();
            Team team = FTBTeamsAPI.api().getManager().getTeamByID(partyId).filter(Team::isPartyTeam).orElse(null);
            if (team == null) {
                continue;
            }
            for (UUID member : team.getMembers()) {
                TeamData personal = getOrCreateTeamData(member);
                personal.mergeData(copyFor(party, member));
                personal.markDirty();
                personal.saveIfChanged();
            }
            teamDataMap.remove(partyId);

            Path file = server.getWorldPath(FTBQUESTS_DATA).resolve(partyId + ".snbt");
            try {
                if (Files.exists(file)) {
                    Files.move(file, file.resolveSibling(file.getFileName() + MIGRATED_SUFFIX));
                }
                MeguSMPOrigins.LOGGER.info("[MeguSMP Origins] Progresso de quests da party {} copiado para {} membros", partyId, team.getMembers().size());
            } catch (IOException e) {
                MeguSMPOrigins.LOGGER.error("[MeguSMP Origins] Não deu para renomear o progresso de quests da party {}", partyId, e);
            }
        }
    }

    // Os dados da party só com as preferências (quests fixadas, modo de edição) desse membro
    private TeamData copyFor(TeamData party, UUID member) {
        SNBTCompoundTag nbt = party.serializeNBT();
        String key = UndashedUuid.toString(member);
        CompoundTag all = nbt.getCompound("player_data");
        CompoundTag own = new CompoundTag();
        if (all.contains(key)) {
            own.put(key, all.getCompound(key));
        }
        nbt.put("player_data", own);

        TeamData copy = new TeamData(party.getTeamId(), this);
        copy.deserializeNBT(nbt);
        return copy;
    }
}
