package com.drigohhh.megusmporigins.fragmentado;

// Relógio do Além do Limite no cliente: o gameTime em que o corpo do jogador local vira pó (0 = habilidade desligada),
// a duração com que o estágio atual começou e o nível. O servidor só avisa quando muda (OverloadClockPayload: a cada
// aperto e ao acabar); o cliente calcula o que falta pelo próprio gameTime, que anda junto com o contador do servidor.
// Não usa nenhuma classe de cliente, então pode ficar no código comum (o desenho fica em OverloadClockHud).
public final class OverloadClock {
    private static long endGameTime;
    private static int stageTicks;
    private static int level;

    private OverloadClock() {}

    public static void set(long newEndGameTime, int newStageTicks, int newLevel) {
        endGameTime = newEndGameTime;
        stageTicks = newStageTicks;
        level = newLevel;
    }

    public static void reset() {
        set(0, 0, 0);
    }

    public static int level() {
        return endGameTime > 0 ? level : 0;
    }

    // De 0 a 1: quanto do estágio atual ainda falta (0 = habilidade desligada)
    public static float remaining(long gameTime, float partialTick) {
        if (endGameTime <= 0 || stageTicks <= 0) {
            return 0;
        }
        float left = endGameTime - gameTime - partialTick;
        return Math.clamp(left / stageTicks, 0, 1);
    }
}
