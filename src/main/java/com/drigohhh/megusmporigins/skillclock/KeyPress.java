package com.drigohhh.megusmporigins.skillclock;

import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.UUID;

// A contagem de apertos de tecla de habilidade no último uso de uma skill (ver SkillKeyPayload): as skills do MeguSMP
// Origins não têm recarga no NeoOrigins, então segurar a tecla repetiria o comando. Uma instância por skill. As skills que
// têm um SkillClock podem usar direto o SkillClocks.freshPress.
public final class KeyPress {
    private final Map<UUID, Integer> last = PlayerMemory.untilLogout();

    // Um aperto novo da tecla, e não a repetição de quem a segura
    public boolean isFresh(ServerPlayer player) {
        int presses = SkillKeyPayload.presses(player);
        Integer before = this.last.put(player.getUUID(), presses);
        return before == null || presses > before;
    }
}
