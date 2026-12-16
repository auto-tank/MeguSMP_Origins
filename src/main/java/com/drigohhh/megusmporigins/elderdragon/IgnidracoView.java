package com.drigohhh.megusmporigins.elderdragon;

import com.drigohhh.megusmporigins.network.IgnidracoSyncPayload;
import net.minecraft.world.item.ItemStack;

// O que o cliente sabe do espaço exclusivo da Ignidraco do próprio jogador (vem do IgnidracoSyncPayload). Sem nada de
// cliente aqui: o pacote chama set() e o desenho fica em client/IgnidracoClient.
public final class IgnidracoView {
    private static ItemStack spear = ItemStack.EMPTY;
    private static byte state = IgnidracoSyncPayload.HOME;
    private static long stuckUntil;

    private IgnidracoView() {}

    public static void set(ItemStack spear, byte state, long stuckUntil) {
        IgnidracoView.spear = spear;
        IgnidracoView.state = state;
        IgnidracoView.stuckUntil = stuckUntil;
    }

    public static void reset() {
        set(ItemStack.EMPTY, IgnidracoSyncPayload.HOME, 0L);
    }

    public static ItemStack spear() {
        return spear;
    }

    public static byte state() {
        return state;
    }

    public static long stuckUntil() {
        return stuckUntil;
    }
}
