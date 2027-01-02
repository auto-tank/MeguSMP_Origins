package com.drigohhh.megusmporigins.inkling.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

// Tinta nas telas (InkWheelScreen e InkFusionScreen), desenhada na hora, sem textura nenhuma: manchas que balançam, fios que
// ligam uma na outra e pingos escorrendo do alto. time anda em ticks; seed deixa cada mancha com um formato.
final class InkDraw {
    static final int INK = 0xF20B0710;
    static final int INK_DIM = 0xC4131018;
    static final int SHEEN = 0xFF2A1B3D;
    static final int VIOLET = 0xFFB55CFF;
    static final int VIOLET_DIM = 0xFF5A3580;
    static final int TEXT = 0xFFF1E8FA;
    static final int TEXT_DIM = 0xFF9388A3;
    static final int TEXT_BAD = 0xFFFF7A8A;
    private static final int STEPS = 56;

    private InkDraw() {}

    // O raio de uma mancha naquela direção
    static float wobble(float radius, float angle, int seed, float time) {
        float s = seed * 1.7f;
        float wave = 0.030f * Mth.sin(angle * 3 + s + time * 0.050f) + 0.024f * Mth.sin(angle * 5 - s * 2 - time * 0.037f)
                + 0.014f * Mth.sin(angle * 8 + s * 3 + time * 0.060f);
        return radius * (1.0f + wave);
    }

    static void blob(GuiGraphics graphics, float x, float y, float radius, int seed, float time, int color) {
        ring(graphics, x, y, radius, 0.0f, 1.0f, seed, time, color);
    }

    // O contorno: da fração from à fração to do raio da mancha
    static void ring(GuiGraphics graphics, float x, float y, float radius, float from, float to, int seed, float time, int color) {
        Matrix4f pose = graphics.pose().last().pose();
        VertexConsumer buffer = graphics.bufferSource().getBuffer(RenderType.gui());
        for (int i = 0; i < STEPS; i++) {
            float a = Mth.TWO_PI * i / STEPS;
            float b = Mth.TWO_PI * (i + 1) / STEPS;
            float ra = wobble(radius, a, seed, time);
            float rb = wobble(radius, b, seed, time);
            // Na ordem do GuiGraphics.fill: o RenderType.gui não desenha o lado de trás
            point(buffer, pose, x, y, ra * to, a, color);
            point(buffer, pose, x, y, ra * from, a, color);
            point(buffer, pose, x, y, rb * from, b, color);
            point(buffer, pose, x, y, rb * to, b, color);
        }
    }

    private static void point(VertexConsumer buffer, Matrix4f pose, float x, float y, float radius, float angle, int color) {
        buffer.addVertex(pose, x + Mth.sin(angle) * radius, y - Mth.cos(angle) * radius, 0.0f).setColor(color);
    }

    // Uma mancha com volume: a tinta, um tom por dentro e o brilho molhado no alto, à esquerda
    static void glossy(GuiGraphics graphics, float x, float y, float radius, int seed, float time, int ink, int sheen) {
        blob(graphics, x, y, radius, seed, time, ink);
        ring(graphics, x - radius * 0.05f, y - radius * 0.06f, radius, 0.80f, 0.86f, seed, time, withAlpha(sheen, 0.55f));
        gleam(graphics, x - radius * 0.46f, y - radius * 0.56f, radius * 0.20f, radius * 0.10f, -0.7f, withAlpha(0xFFFFFFFF, 0.30f));
        gleam(graphics, x - radius * 0.68f, y - radius * 0.28f, radius * 0.07f, radius * 0.05f, -1.1f, withAlpha(0xFFFFFFFF, 0.24f));
    }

    private static void gleam(GuiGraphics graphics, float x, float y, float wide, float high, float tilt, int color) {
        Matrix4f pose = graphics.pose().last().pose();
        VertexConsumer buffer = graphics.bufferSource().getBuffer(RenderType.gui());
        float cos = Mth.cos(tilt);
        float sin = Mth.sin(tilt);
        for (int i = 0; i < 16; i++) {
            buffer.addVertex(pose, x, y, 0.0f).setColor(color);
            buffer.addVertex(pose, x, y, 0.0f).setColor(color);
            for (int j = i + 1; j >= i; j--) {
                float a = Mth.TWO_PI * j / 16;
                float dx = Mth.sin(a) * wide;
                float dy = -Mth.cos(a) * high;
                buffer.addVertex(pose, x + dx * cos - dy * sin, y + dx * sin + dy * cos, 0.0f).setColor(color);
            }
        }
    }

    // O fio de tinta entre duas manchas, fino no meio
    static void neck(GuiGraphics graphics, float x0, float y0, float x1, float y1, float width, float thin, int color) {
        Matrix4f pose = graphics.pose().last().pose();
        VertexConsumer buffer = graphics.bufferSource().getBuffer(RenderType.gui());
        float length = Math.max(0.01f, Mth.sqrt(Mth.square(x1 - x0) + Mth.square(y1 - y0)));
        float nx = -(y1 - y0) / length;
        float ny = (x1 - x0) / length;
        int steps = 10;
        for (int i = 0; i < steps; i++) {
            float a = (float) i / steps;
            float b = (float) (i + 1) / steps;
            float wa = width * (1.0f - (1.0f - thin) * Mth.sin(a * Mth.PI));
            float wb = width * (1.0f - (1.0f - thin) * Mth.sin(b * Mth.PI));
            float ax = Mth.lerp(a, x0, x1);
            float ay = Mth.lerp(a, y0, y1);
            float bx = Mth.lerp(b, x0, x1);
            float by = Mth.lerp(b, y0, y1);
            buffer.addVertex(pose, ax - nx * wa, ay - ny * wa, 0.0f).setColor(color);
            buffer.addVertex(pose, ax + nx * wa, ay + ny * wa, 0.0f).setColor(color);
            buffer.addVertex(pose, bx + nx * wb, by + ny * wb, 0.0f).setColor(color);
            buffer.addVertex(pose, bx - nx * wb, by - ny * wb, 0.0f).setColor(color);
        }
    }

    // A tinta escorrendo da borda de cima da tela. open de 0 a 1: quanto já desceu
    static void drips(GuiGraphics graphics, int width, float open, float time) {
        Matrix4f pose = graphics.pose().last().pose();
        VertexConsumer buffer = graphics.bufferSource().getBuffer(RenderType.gui());
        int step = 3;
        for (int x = 0; x < width; x += step) {
            float a = drip(x, width, time) * open;
            float b = drip(x + step, width, time) * open;
            buffer.addVertex(pose, x, 0.0f, 0.0f).setColor(INK);
            buffer.addVertex(pose, x, a, 0.0f).setColor(INK);
            buffer.addVertex(pose, x + step, b, 0.0f).setColor(INK);
            buffer.addVertex(pose, x + step, 0.0f, 0.0f).setColor(INK);
        }
    }

    private static float drip(float x, int width, float time) {
        float height = 5.0f + 2.5f * Mth.sin(x * 0.045f + time * 0.02f) + 1.5f * Mth.sin(x * 0.11f - time * 0.03f);
        int slot = 46;
        int index = Mth.floor(x / slot);
        // Cada pingo no seu lugar, com o seu tamanho; os do meio da tela, curtos, para não cobrir o menu
        for (int i = index - 1; i <= index + 1; i++) {
            float seed = Mth.frac(Mth.sin(i * 12.9898f) * 43758.547f);
            float center = (i + 0.25f + 0.5f * seed) * slot;
            float half = 4.0f + 5.0f * Mth.frac(seed * 7.3f);
            float away = Math.abs(x - center) / half;
            if (away < 1.0f) {
                float edge = Math.min(1.0f, Math.abs(center - width / 2.0f) / (width * 0.32f));
                float length = (10.0f + 46.0f * Mth.frac(seed * 3.7f) * edge) * (1.0f + 0.06f * Mth.sin(time * 0.05f + i));
                height = Math.max(height, 5.0f + length * Mth.sqrt(1.0f - away * away) * (1.0f - 0.35f * away));
            }
        }
        return height;
    }

    // A largura de uma mancha (o raio) àquela distância do meio dela
    static float chord(float radius, float away) {
        return 2.0f * Mth.sqrt(Math.max(0.0f, radius * radius - away * away));
    }

    // Um texto centrado em x, encolhido se for mais largo que width
    static void fitted(GuiGraphics graphics, Font font, Component text, int x, int y, float width, int color) {
        float scale = Math.min(1.0f, Math.max(0.5f, width / Math.max(1, font.width(text))));
        graphics.pose().pushPose();
        graphics.pose().translate(x, y + 4.0f * (1.0f - scale), 0.0f);
        graphics.pose().scale(scale, scale, 1.0f);
        graphics.drawCenteredString(font, text, 0, 0, color);
        graphics.pose().popPose();
    }

    static int withAlpha(int color, float alpha) {
        return color & 0xFFFFFF | Math.round((color >>> 24) * alpha) << 24;
    }

    // Sai rápido e chega devagar, passando um pouco do ponto (uma gota que estica e volta)
    static float pop(float t) {
        float x = Mth.clamp(t, 0.0f, 1.0f) - 1.0f;
        return 1.0f + 2.2f * x * x * x + 1.2f * x * x;
    }
}
