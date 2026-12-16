package com.drigohhh.megusmporigins.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

// Anel dos relógios do HUD (o do Além do Limite do Fragmentado e o da Burning Requiem): desenhado em pedaços com o
// RenderType.gui(), no sentido do relógio a partir do meio-dia
public final class HudRing {
    private static final int SEGMENTS = 60;

    private HudRing() {}

    // Pedaço do anel entre duas posições do ponteiro (0 = meio-dia, 0,5 = 6h, 1 = meio-dia de novo), no sentido do relógio
    public static void ring(VertexConsumer buffer, Matrix4f matrix, float centerX, float centerY, float inner,
                            float outer, float from, float to, int color) {
        int steps = Math.max(1, Mth.ceil((to - from) * SEGMENTS));
        for (int i = 0; i < steps; i++) {
            float angle0 = Mth.TWO_PI * Mth.lerp(i / (float) steps, from, to);
            float angle1 = Mth.TWO_PI * Mth.lerp((i + 1) / (float) steps, from, to);
            // Mesmo sentido de vértices do GuiGraphics.fill
            vertex(buffer, matrix, centerX, centerY, outer, angle0, color);
            vertex(buffer, matrix, centerX, centerY, inner, angle0, color);
            vertex(buffer, matrix, centerX, centerY, inner, angle1, color);
            vertex(buffer, matrix, centerX, centerY, outer, angle1, color);
        }
    }

    private static void vertex(VertexConsumer buffer, Matrix4f matrix, float centerX, float centerY, float radius,
                               float angle, int color) {
        buffer.addVertex(matrix, centerX + Mth.sin(angle) * radius, centerY - Mth.cos(angle) * radius, 0).setColor(color);
    }
}
