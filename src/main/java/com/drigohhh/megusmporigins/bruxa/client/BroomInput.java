package com.drigohhh.megusmporigins.bruxa.client;

import net.minecraft.client.Minecraft;

// Tecla de descer da vassoura (só no cliente): a tecla de agachar, seja qual for (Shift, Ctrl...). O LocalPlayer zera o
// input.shiftKeyDown no fim de todo tick em que está montado (LocalPlayer.rideTick), então a vassoura, que anda antes
// do passageiro, nunca via a tecla pelo jogador; por isso ela é lida direto da configuração de teclas.
public final class BroomInput {
    private BroomInput() {}

    public static boolean descending() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.screen == null && minecraft.options.keyShift.isDown();
    }
}
