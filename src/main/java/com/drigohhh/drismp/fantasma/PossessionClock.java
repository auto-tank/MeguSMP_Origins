package com.drigohhh.drismp.fantasma;

// Relógio da Possessão no cliente: o gameTime em que o corpo do jogador local explode (0 = sem corpo possuído).
// O servidor só avisa quando muda (PossessionClockPayload: ao possuir, ao entrar no servidor e ao acabar); o cliente
// calcula o que falta pelo próprio gameTime, que anda junto com o contador do servidor enquanto o jogador está online.
// Não usa nenhuma classe de cliente, então pode ficar no código comum (o desenho fica em PossessionClockHud).
public final class PossessionClock {
    private static long endGameTime;

    private PossessionClock() {}

    public static void set(long newEndGameTime) {
        endGameTime = newEndGameTime;
    }

    public static void reset() {
        endGameTime = 0;
    }

    // De 0 a 1: quanto da 1 hora ainda falta (0 = sem corpo possuído)
    public static float remaining(long gameTime, float partialTick) {
        if (endGameTime <= 0) {
            return 0;
        }
        float left = endGameTime - gameTime - partialTick;
        return Math.clamp(left / BodyPossession.DURATION_TICKS, 0, 1);
    }
}
