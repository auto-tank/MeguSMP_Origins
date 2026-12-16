package com.drigohhh.megusmporigins.tecelao;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

// Estado da Sombra do Trapaceiro no cliente: quem está invisível agora e por quantos ticks ainda.
// O servidor avisa quando alguém some (com a duração) e quando volta (TricksterShadowPayload); o cliente conta sozinho,
// então mesmo que o aviso de volta se perca, ninguém fica escondido para sempre.
// Não usa nenhuma classe de cliente, então pode ficar no código comum (o desenho fica em client/TricksterShadowClient).
public final class TricksterShadowState {
    private static final Map<UUID, Integer> REMAINING = new HashMap<>();

    private TricksterShadowState() {}

    public static void set(UUID player, int ticks) {
        if (ticks > 0) {
            REMAINING.put(player, ticks);
        } else {
            REMAINING.remove(player);
        }
    }

    public static void reset() {
        REMAINING.clear();
    }

    // Chamado a cada tick do cliente
    public static void tick() {
        for (Iterator<Map.Entry<UUID, Integer>> it = REMAINING.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Integer> entry = it.next();
            if (entry.getValue() <= 1) {
                it.remove();
            } else {
                entry.setValue(entry.getValue() - 1);
            }
        }
    }

    // Atalho para o desenho de jogadores: quase sempre ninguém está invisível
    public static boolean anyHidden() {
        return !REMAINING.isEmpty();
    }

    public static boolean isHidden(UUID player) {
        return REMAINING.containsKey(player);
    }

    // Ticks que faltam (0 se não está invisível)
    public static int remaining(UUID player) {
        return REMAINING.getOrDefault(player, 0);
    }
}
