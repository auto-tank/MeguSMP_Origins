package com.drigohhh.megusmporigins.minhoca;

import net.minecraft.world.entity.player.Player;

// Quanto maiores forem... (passiva da Minhoca Cósmica): a cada LEVELS_PER_STAGE níveis de XP ela sobe um estágio, até o
// MAX (nível 40). Cada estágio dá um segmento a mais na cauda, meio coração de vida máxima e as melhorias de cada forma.
// O estágio é sempre o do nível de AGORA: gastar XP (encantar, morrer) tira o que ele dava.
// PARA MUDAR OS NÍVEIS, BASTA MUDAR ESTE NÚMERO: a ficha deixa escolher entre 3 e 5, e o 5 é o que combina com o XP fácil
// do servidor. Os textos dos poderes falam dos níveis de 5 em 5.
public final class WormStage {
    public static final int LEVELS_PER_STAGE = 5;
    public static final int MAX = 8;

    private WormStage() {}

    public static int of(Player player) {
        return Math.clamp(player.experienceLevel / LEVELS_PER_STAGE, 0, MAX);
    }

    // O nível de XP de um estágio
    public static int level(int stage) {
        return stage * LEVELS_PER_STAGE;
    }
}
