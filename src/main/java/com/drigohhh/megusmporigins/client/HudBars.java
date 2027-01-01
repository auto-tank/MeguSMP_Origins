package com.drigohhh.megusmporigins.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

// As barras das origens em cima da fileira de fome (a de Piche da Partícula de Deus, a de Higgs do Mediador
// Fundamental): do tamanho da fileira (alinhada à direita, como ela), com o texto à esquerda (ou à direita, fora da
// fileira, quando o texto é comprido e invadiria o espaço acima da vida, como os corações guardados do Aversão e Zelo). A altura de cada fileira
// da direita fica em Gui.rightHeight (do NeoForge): quem vem antes já subiu ela, a barra sobe mais uma linha para o que
// vem depois (as bolhas de ar)
public final class HudBars {
    // A fileira de fome: 10 ícones de 9 pixels (81 de largura), uma linha de 10 pixels de altura
    private static final int BAR_WIDTH = 81;
    private static final int BAR_HEIGHT = 3;
    private static final int LINE_HEIGHT = 10;

    private HudBars() {}

    // fraction de 0 a 1; shine é a linha de brilho em cima da parte cheia
    public static void drawAboveFood(GuiGraphics graphics, double fraction, int color, int shine, String label, int labelColor) {
        drawAboveFood(graphics, fraction, color, shine, label, labelColor, false);
    }

    public static void drawAboveFood(GuiGraphics graphics, double fraction, int color, int shine, String label, int labelColor,
                                     boolean labelRight) {
        Minecraft minecraft = Minecraft.getInstance();
        int right = graphics.guiWidth() / 2 + 91;
        int x = right - BAR_WIDTH;
        int top = graphics.guiHeight() - minecraft.gui.rightHeight;
        int y = top + 3;
        int filled = (int) Math.round(BAR_WIDTH * Math.clamp(fraction, 0.0, 1.0));
        graphics.fill(x - 1, y - 1, right + 1, y + BAR_HEIGHT + 1, 0xCC000000);
        graphics.fill(x, y, right, y + BAR_HEIGHT, 0x33FFFFFF);
        graphics.fill(x, y, x + filled, y + BAR_HEIGHT, color);
        graphics.fill(x, y, x + filled, y + 1, shine);
        int labelX = labelRight ? right + 4 : x - 3 - minecraft.font.width(label);
        graphics.drawString(minecraft.font, label, labelX, top + 1, labelColor);
        minecraft.gui.rightHeight += LINE_HEIGHT;
    }

    // Mistura duas cores ARGB (t de 0 = a, até 1 = b)
    public static int mix(int a, int b, float t) {
        int result = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            int from = (a >>> shift) & 0xFF;
            int to = (b >>> shift) & 0xFF;
            result |= Math.round(from + (to - from) * t) << shift;
        }
        return result;
    }
}
