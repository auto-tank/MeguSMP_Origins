package com.drigohhh.megusmporigins.phantomfantasia;

import javax.annotation.Nullable;
import java.util.UUID;

// A Insanidade do jogador local, no cliente (InsanityPayload): o valor e o Phantom que a causou. Entre um pacote e
// outro (a cada 4 ticks), o cliente não adivinha nada: a barra só anda quando chega um valor novo.
// Não usa nenhuma classe de cliente, então pode ficar no código comum (o desenho fica em ThirdEyeTangoClient).
public final class InsanityView {
    private static float value;
    @Nullable private static UUID starer;

    private InsanityView() {}

    public static void set(float newValue, @Nullable UUID newStarer) {
        value = newValue;
        if (newStarer != null || newValue <= 0) {
            starer = newStarer;
        }
    }

    public static void reset() {
        set(0, null);
    }

    public static float value() {
        return value;
    }

    public static int stage() {
        return Insanity.stage(value);
    }

    @Nullable
    public static UUID starer() {
        return starer;
    }
}
