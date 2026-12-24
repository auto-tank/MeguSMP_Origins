package com.drigohhh.megusmporigins.ygvar;

// O que o cliente sabe do espaço do Cristal de Ygvar do próprio jogador (vem do YgvarSlotSyncPayload). Sem nada de
// cliente aqui: o pacote chama set() e o desenho fica em client/YgvarSlotClient.
public final class YgvarSlotView {
    private static int count;

    private YgvarSlotView() {}

    public static void set(int count) {
        YgvarSlotView.count = count;
    }

    public static int count() {
        return count;
    }
}
