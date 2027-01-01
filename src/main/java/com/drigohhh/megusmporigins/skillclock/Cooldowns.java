package com.drigohhh.megusmporigins.skillclock;

import com.drigohhh.megusmporigins.util.PlayerMemory;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.UUID;

// A recarga de uma skill guardada só na memória: uma instância por skill (private static final Cooldowns COOLDOWN = new
// Cooldowns()). Continua contando para quem sai e volta e some quando o servidor para (ver PlayerMemory). As recargas que
// precisam sobreviver ao servidor são salvas com o jogador, num attachment, e entram na lista de StoredTimes.
// Conta pelo gameTime, que é o mesmo em todas as dimensões.
public final class Cooldowns {
    private final Map<UUID, Long> ends = PlayerMemory.untilServerStops();
    private final Map<UUID, Integer> totals = PlayerMemory.untilServerStops();

    public void start(ServerPlayer player, int ticks) {
        start(player.getUUID(), player.level().getGameTime(), ticks);
    }

    // Para quem pode não estar no servidor
    public void start(UUID player, long now, int ticks) {
        this.ends.put(player, now + ticks);
        this.totals.put(player, ticks);
    }

    // Quantos ticks faltam (0 = pode usar)
    public long remaining(ServerPlayer player) {
        return Math.max(0L, end(player) - player.level().getGameTime());
    }

    // O gameTime em que a recarga acaba; 0 = nunca usada. Pode já ter passado
    public long end(ServerPlayer player) {
        return this.ends.getOrDefault(player.getUUID(), 0L);
    }

    // A duração inteira da última recarga, para o anel do SkillClocks; fallback para quem nunca usou
    public int total(ServerPlayer player, int fallback) {
        return this.totals.getOrDefault(player.getUUID(), fallback);
    }

    public void clear(ServerPlayer player) {
        this.ends.remove(player.getUUID());
        this.totals.remove(player.getUUID());
    }
}
