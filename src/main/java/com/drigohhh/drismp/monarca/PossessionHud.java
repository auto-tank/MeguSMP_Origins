package com.drigohhh.drismp.monarca;

// Estado do HUD da Posse do Absurdo no cliente: barra de canalização enchendo e, depois, a recarga esvaziando.
// O servidor só avisa quando o estado muda (PossessionHudPayload); o cliente conta os ticks sozinho.
// Não usa nenhuma classe de cliente, então pode ficar no código comum (o desenho fica em DriSMPClient).
public final class PossessionHud {
    public static final byte NONE = 0;
    public static final byte CHARGING = 1;
    public static final byte COOLDOWN = 2;

    private static byte mode = NONE;
    private static int duration;
    private static int elapsed;

    private PossessionHud() {}

    public static void set(byte newMode, int newDuration) {
        mode = newDuration > 0 ? newMode : NONE;
        duration = newDuration;
        elapsed = 0;
    }

    public static void reset() {
        mode = NONE;
    }

    // Chamado a cada tick do cliente. A canalização para cheia no máximo até o servidor avisar o disparo.
    public static void tick() {
        if (mode == NONE || elapsed >= duration) {
            if (mode == COOLDOWN) {
                mode = NONE;
            }
            return;
        }
        elapsed++;
    }

    public static byte mode() {
        return mode;
    }

    // De 0 a 1: quanto da canalização (ou da recarga) já passou
    public static float progress(float partialTick) {
        if (duration <= 0) {
            return 1;
        }
        return Math.min(1, (elapsed + (elapsed < duration ? partialTick : 0)) / duration);
    }

    public static int elapsedTicks() {
        return elapsed;
    }

    public static int remainingTicks() {
        return Math.max(0, duration - elapsed);
    }
}
