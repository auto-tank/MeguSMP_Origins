package com.drigohhh.megusmporigins.monarca;

// Estado do HUD da Posse do Absurdo no cliente: a barra de canalização enchendo. A recarga não aparece mais aqui (o
// servidor não manda mais COOLDOWN): ela fica no relógio acima da fome (SkillClock.POSSESSION).
// O servidor avisa quando o estado muda (PossessionHudPayload), dizendo em que gameTime do mundo ele termina.
// O cliente mede o tempo pelo gameTime do próprio mundo, que vem sincronizado do servidor e congela junto com ele
// (jogo pausado no singleplayer), então a barra nunca anda sem a recarga de verdade andar.
// Não usa nenhuma classe de cliente, então pode ficar no código comum (o desenho fica em MeguSMPOriginsClient).
public final class PossessionHud {
    public static final byte NONE = 0;
    public static final byte CHARGING = 1;
    public static final byte COOLDOWN = 2;

    private static byte mode = NONE;
    private static long endTime;
    private static int duration;

    private PossessionHud() {}

    public static void set(byte newMode, long newEndTime, int newDuration) {
        mode = newDuration > 0 ? newMode : NONE;
        endTime = newEndTime;
        duration = newDuration;
    }

    public static void reset() {
        mode = NONE;
    }

    // Chamado a cada tick do cliente. A canalização fica cheia no máximo até o servidor avisar o disparo.
    public static void tick(long gameTime) {
        if (mode == COOLDOWN && gameTime >= endTime) {
            mode = NONE;
        }
    }

    public static byte mode() {
        return mode;
    }

    // De 0 a 1: quanto da canalização (ou da recarga) já passou
    public static float progress(long gameTime, float partialTick) {
        if (duration <= 0) {
            return 1;
        }
        double elapsed = gameTime + partialTick - (endTime - duration);
        return (float) Math.max(0, Math.min(1, elapsed / duration));
    }

    public static int elapsedTicks(long gameTime) {
        return (int) Math.max(0, Math.min(duration, gameTime - (endTime - duration)));
    }

    public static int remainingTicks(long gameTime) {
        return (int) Math.max(0, endTime - gameTime);
    }
}
