package com.drigohhh.megusmporigins.superiorum.client;

import com.drigohhh.megusmporigins.darkslayer.client.DarkSlayerRender;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import org.joml.Vector3f;

// Desenhos que as skills do Superior Um dividem (só no cliente), em brilhos somados (RenderType.dragonRays, os mesmos
// do Dark Slayer, ver DarkSlayerRender.quad):
// - linhas, anéis, discos e polígonos deitados no chão (a bússola do Hakkai Satsu);
// - arcos de lâmina (o corte do Ouroboros e os cortes do vórtice): uma faixa curva grossa no meio e fina nas pontas;
// - luas crescentes, deitadas num plano qualquer ou de frente para a câmera (as pequenas luas da Respiração da Lua).
public final class SuperiorUmRender {
    // O sangue e o dourado da bússola, o lilás dos cortes e o azul-claro das luas
    public static final int CRIMSON = 0xD01830;
    public static final int DEEP_RED = 0x700010;
    public static final int GOLD = 0xFFC23A;
    public static final int PALE_GOLD = 0xFFE7A6;
    public static final int LILAC = 0xA066FF;
    public static final int VIOLET = 0x5A22C8;
    public static final int MOON = 0xBFE4FF;
    public static final int WHITE = 0xFFF2FA;

    private SuperiorUmRender() {}

    // ===== No chão (plano XZ, na altura y) =====

    // Uma linha reta de (x0, z0) a (x1, z1)
    public static void flatLine(Matrix4f m, VertexConsumer b, float x0, float z0, float x1, float z1, float y, float width,
                                int rgb, float alpha) {
        float dx = x1 - x0;
        float dz = z1 - z0;
        float length = (float) Math.sqrt(dx * dx + dz * dz);
        if (length < 1.0E-5f || alpha <= 0.0f) {
            return;
        }
        float nx = -dz / length * width * 0.5f;
        float nz = dx / length * width * 0.5f;
        DarkSlayerRender.quad(m, b, new Vector3f(x0 + nx, y, z0 + nz), new Vector3f(x0 - nx, y, z0 - nz),
                new Vector3f(x1 - nx, y, z1 - nz), new Vector3f(x1 + nx, y, z1 + nz), rgb, alpha, rgb, alpha, rgb, alpha, rgb, alpha);
    }

    // Uma linha com brilho: uma faixa larga e fraca por fora e a linha forte por dentro
    public static void glowLine(Matrix4f m, VertexConsumer b, float x0, float z0, float x1, float z1, float y, float width,
                                int glow, int core, float alpha) {
        flatLine(m, b, x0, z0, x1, z1, y, width * 3.2f, glow, alpha * 0.22f);
        flatLine(m, b, x0, z0, x1, z1, y, width, core, alpha);
    }

    // Um anel (ou um pedaço dele, de start a end em radianos) de raio radius e largura width
    public static void flatRing(Matrix4f m, VertexConsumer b, float cx, float cz, float y, float radius, float width,
                                int segments, float start, float end, int rgb, float alpha) {
        if (alpha <= 0.0f || radius <= 0.0f) {
            return;
        }
        float inner = Math.max(0.0f, radius - width * 0.5f);
        float outer = radius + width * 0.5f;
        for (int i = 0; i < segments; i++) {
            float a0 = start + (end - start) * i / segments;
            float a1 = start + (end - start) * (i + 1) / segments;
            float c0 = (float) Math.cos(a0);
            float s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1);
            float s1 = (float) Math.sin(a1);
            DarkSlayerRender.quad(m, b, new Vector3f(cx + c0 * inner, y, cz + s0 * inner),
                    new Vector3f(cx + c0 * outer, y, cz + s0 * outer), new Vector3f(cx + c1 * outer, y, cz + s1 * outer),
                    new Vector3f(cx + c1 * inner, y, cz + s1 * inner), rgb, alpha, rgb, alpha, rgb, alpha, rgb, alpha);
        }
    }

    // Um anel com brilho
    public static void glowRing(Matrix4f m, VertexConsumer b, float cx, float cz, float y, float radius, float width,
                                int segments, int glow, int core, float alpha) {
        flatRing(m, b, cx, cz, y, radius, width * 3.2f, segments, 0.0f, (float) (Math.PI * 2), glow, alpha * 0.22f);
        flatRing(m, b, cx, cz, y, radius, width, segments, 0.0f, (float) (Math.PI * 2), core, alpha);
    }

    // Um disco cheio, mais forte no meio (alphaCenter) que na borda (alphaEdge)
    public static void flatDisc(Matrix4f m, VertexConsumer b, float cx, float cz, float y, float radius, int segments,
                                int rgb, float alphaCenter, float alphaEdge) {
        for (int i = 0; i < segments; i++) {
            double a0 = Math.PI * 2 * i / segments;
            double a1 = Math.PI * 2 * (i + 1) / segments;
            Vector3f center = new Vector3f(cx, y, cz);
            Vector3f p0 = new Vector3f(cx + (float) Math.cos(a0) * radius, y, cz + (float) Math.sin(a0) * radius);
            Vector3f p1 = new Vector3f(cx + (float) Math.cos(a1) * radius, y, cz + (float) Math.sin(a1) * radius);
            DarkSlayerRender.quad(m, b, center, p0, p1, center, rgb, alphaCenter, rgb, alphaEdge, rgb, alphaEdge, rgb, alphaCenter);
        }
    }

    // O contorno de um polígono regular (hexágono, triângulo...) girado de rotation radianos
    public static void flatPolygon(Matrix4f m, VertexConsumer b, float cx, float cz, float y, float radius, int sides,
                                   float rotation, float width, int glow, int core, float alpha) {
        for (int i = 0; i < sides; i++) {
            double a0 = rotation + Math.PI * 2 * i / sides;
            double a1 = rotation + Math.PI * 2 * (i + 1) / sides;
            glowLine(m, b, cx + (float) Math.cos(a0) * radius, cz + (float) Math.sin(a0) * radius,
                    cx + (float) Math.cos(a1) * radius, cz + (float) Math.sin(a1) * radius, y, width, glow, core, alpha);
        }
    }

    // ===== Arcos de lâmina =====

    // Uma faixa curva em volta de center, no plano de u (o meio do arco) e v, de -halfAngle a +halfAngle: a borda de fora
    // no raio radius, a de dentro radius - thickness * (grossa no meio, fina nas pontas)
    public static void arcBlade(Matrix4f m, VertexConsumer b, Vector3f center, Vector3f u, Vector3f v, float radius,
                                float thickness, float halfAngle, int segments, int outerRgb, float outerAlpha,
                                int innerRgb, float innerAlpha) {
        if (radius <= 0.0f || outerAlpha <= 0.0f && innerAlpha <= 0.0f) {
            return;
        }
        Vector3f lastOuter = null;
        Vector3f lastInner = null;
        float lastFade = 0.0f;
        for (int i = 0; i <= segments; i++) {
            float t = (float) i / segments * 2.0f - 1.0f;
            float angle = t * halfAngle;
            float profile = (float) Math.cos(t * Math.PI * 0.5);
            float c = (float) Math.cos(angle);
            float s = (float) Math.sin(angle);
            Vector3f dir = new Vector3f(u).mul(c).add(new Vector3f(v).mul(s));
            Vector3f outer = new Vector3f(dir).mul(radius).add(center);
            Vector3f inner = new Vector3f(dir).mul(Math.max(0.0f, radius - thickness * profile)).add(center);
            // As pontas somem aos poucos
            float fade = (float) Math.sqrt(profile);
            if (lastOuter != null) {
                DarkSlayerRender.quad(m, b, lastInner, lastOuter, outer, inner, innerRgb, innerAlpha * lastFade,
                        outerRgb, outerAlpha * lastFade, outerRgb, outerAlpha * fade, innerRgb, innerAlpha * fade);
            }
            lastOuter = outer;
            lastInner = inner;
            lastFade = fade;
        }
    }

    // ===== Luas crescentes =====

    // Uma lua crescente no plano de u (para onde fica a barriga dela) e v (as pontas): o círculo de fora menos um de
    // dentro deslocado, desenhada em faixas da borda de fora (outer) para a de dentro (inner)
    public static void crescent(Matrix4f m, VertexConsumer b, Vector3f center, Vector3f u, Vector3f v, float radius,
                                int segments, int outerRgb, float outerAlpha, int innerRgb, float innerAlpha) {
        if (radius <= 0.0f || outerAlpha <= 0.0f) {
            return;
        }
        Vector3f lastOuter = null;
        Vector3f lastInner = null;
        for (int i = 0; i <= segments; i++) {
            float t = (float) i / segments * 2.0f - 1.0f;
            double angle = t * Math.PI * 0.8;
            float c = (float) Math.cos(angle);
            float s = (float) Math.sin(angle);
            float innerRadius = radius * (1.0f - 0.55f * (float) Math.cos(angle * 0.625));
            Vector3f dir = new Vector3f(u).mul(c).add(new Vector3f(v).mul(s));
            Vector3f outer = new Vector3f(dir).mul(radius).add(center);
            Vector3f inner = new Vector3f(dir).mul(innerRadius).add(center);
            if (lastOuter != null) {
                DarkSlayerRender.quad(m, b, lastInner, lastOuter, outer, inner, innerRgb, innerAlpha, outerRgb, outerAlpha,
                        outerRgb, outerAlpha, innerRgb, innerAlpha);
            }
            lastOuter = outer;
            lastInner = inner;
        }
    }

    // Uma lua crescente de frente para a câmera, girada de roll radianos
    public static void billboardCrescent(Matrix4f m, VertexConsumer b, Vector3f center, Vector3f camera, float radius,
                                         float roll, int outerRgb, float outerAlpha, int innerRgb, float innerAlpha) {
        Vector3f view = new Vector3f(center).sub(camera);
        if (view.lengthSquared() < 1.0E-6f) {
            return;
        }
        view.normalize();
        Vector3f right = new Vector3f(view).cross(0.0f, 1.0f, 0.0f);
        if (right.lengthSquared() < 1.0E-6f) {
            right.set(1.0f, 0.0f, 0.0f);
        }
        right.normalize();
        Vector3f up = new Vector3f(right).cross(view).normalize();
        float c = (float) Math.cos(roll);
        float s = (float) Math.sin(roll);
        Vector3f u = new Vector3f(right).mul(c).add(new Vector3f(up).mul(s));
        Vector3f v = new Vector3f(up).mul(c).sub(new Vector3f(right).mul(s));
        crescent(m, b, center, u, v, radius, 10, outerRgb, outerAlpha, innerRgb, innerAlpha);
    }

    // Uma faixa vertical de luz de a até b (no chão), de altura height, forte embaixo e sumindo em cima
    public static void wall(Matrix4f m, VertexConsumer b, Vector3f a, Vector3f c, float height, int rgb, float alpha) {
        Vector3f a1 = new Vector3f(a).add(0.0f, height, 0.0f);
        Vector3f c1 = new Vector3f(c).add(0.0f, height, 0.0f);
        DarkSlayerRender.quad(m, b, a, c, c1, a1, rgb, alpha, rgb, alpha, rgb, 0.0f, rgb, 0.0f);
    }

    public static float smooth(float t) {
        float c = DarkSlayerRender.clamp01(t);
        return c * c * (3.0f - 2.0f * c);
    }
}
