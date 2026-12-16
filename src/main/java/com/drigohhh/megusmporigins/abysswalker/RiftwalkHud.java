package com.drigohhh.megusmporigins.abysswalker;

// Estado do HUD do Riftwalk no cliente: enquanto o Abysswalker canaliza, conta os ticks desde o começo.
// O servidor só avisa quando a canalização começa e quando acaba (RiftwalkHudPayload); o cliente conta sozinho.
// Não usa nenhuma classe de cliente, então pode ficar no código comum (o desenho fica em client/RiftwalkHudLayer).
public final class RiftwalkHud {
    private static boolean channeling;
    private static int ticks;

    private RiftwalkHud() {}

    public static void set(boolean nowChanneling) {
        channeling = nowChanneling;
        ticks = 0;
    }

    public static void reset() {
        channeling = false;
    }

    // Chamado a cada tick do cliente. Para no limite até o servidor avisar que a fenda abriu.
    public static void tick() {
        if (channeling && ticks < Riftwalk.MAX_CHANNEL_TICKS) {
            ticks++;
        }
    }

    public static boolean isChanneling() {
        return channeling;
    }

    // Ticks canalizados, com a fração do tick atual para a barra subir sem degraus
    public static float channelTicks(float partialTick) {
        return Math.min(Riftwalk.MAX_CHANNEL_TICKS, ticks + (ticks < Riftwalk.MAX_CHANNEL_TICKS ? partialTick : 0));
    }
}
