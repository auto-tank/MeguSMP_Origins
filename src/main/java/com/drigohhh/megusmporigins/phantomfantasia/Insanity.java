package com.drigohhh.megusmporigins.phantomfantasia;

// As regras da Insanidade do Third Eye Tango (passiva do Phantom Fantasia), comuns ao servidor (ThirdEyeTango) e ao
// cliente (ThirdEyeTangoClient). A insanidade é guardada como o tempo de encarada acumulado, em ticks: cada tick sendo
// encarado soma 1, e cada tick sem soma -0,25 (desce com 1/4 da velocidade com que subiu: o que levou 4s para subir
// leva 16s para zerar; a barra cheia leva 50s). A encarada não precisa ser contínua.
// Os estágios (25% da barra cada) pedem 1,5s, depois mais 2,5s, mais 3,5s e mais 5s de encarada: 12,5s no total até os
// 100%.
public final class Insanity {
    public static final float GAIN_PER_TICK = 1.0f;
    public static final float DECAY_PER_TICK = 0.25f;
    // Onde cada estágio começa (25%, 50%, 75% e 100%), em ticks de encarada acumulados
    private static final float[] THRESHOLDS = {30, 4 * 20, 150, 250};
    public static final float MAX = THRESHOLDS[THRESHOLDS.length - 1];

    private Insanity() {}

    // 0 = nada, 1 = 25%, 2 = 50%, 3 = 75%, 4 = 100%
    public static int stage(float value) {
        int stage = 0;
        for (float threshold : THRESHOLDS) {
            if (value >= threshold) {
                stage++;
            }
        }
        return stage;
    }

    // A barra de 0 a 1: cada estágio ocupa 25% dela, cheio na mesma proporção do tempo daquele estágio
    public static float bar(float value) {
        if (value >= MAX) {
            return 1.0f;
        }
        float start = 0;
        for (int i = 0; i < THRESHOLDS.length; i++) {
            float end = THRESHOLDS[i];
            if (value < end) {
                return (i + (value - start) / (end - start)) / THRESHOLDS.length;
            }
            start = end;
        }
        return 1.0f;
    }
}
