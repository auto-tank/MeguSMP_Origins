package com.drigohhh.megusmporigins.darkslayer.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

// Desenhos que as skills do Dark Slayer dividem (só no cliente):
// - blade: a Lâmina Ilusória, duas faces cruzadas com a textura da adaga, somadas à luz da cena (RenderType.eyes: o preto
//   some e ela brilha no escuro);
// - glow / ribbon / slash / sphere: brilhos somados (RenderType.dragonRays, sem escrever profundidade: os brilhos se
//   sobrepõem sem se cortar). As fitas ficam sempre de frente para a câmera, girando em volta do próprio eixo.
public final class DarkSlayerRender {
    public static final ResourceLocation BLADE_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "textures/entity/dark_slayer/illusory_blade.png");
    // A adaga tem metade do tamanho de uma espada; a textura é 16x64 (1 por 4)
    public static final float BLADE_LENGTH = 0.65f;
    public static final float BLADE_WIDTH = BLADE_LENGTH / 4.0f;

    // As cores do brilho da Yamato
    public static final int CORE = 0xE6F4FF;
    public static final int CYAN = 0x6FD8FF;
    public static final int BLUE = 0x2E6BFF;

    private DarkSlayerRender() {}

    public static RenderType bladeType() {
        return RenderType.eyes(BLADE_TEXTURE);
    }

    public static RenderType glowType() {
        return RenderType.dragonRays();
    }

    // ===== A adaga =====

    // A lâmina com o centro em center e a ponta para dir; roll gira as duas faces em volta do eixo dela
    public static void blade(PoseStack.Pose pose, VertexConsumer buffer, Vector3f center, Vector3f dir, float length,
                             float width, float brightness, float roll) {
        Vector3f d = new Vector3f(dir).normalize();
        Vector3f reference = Math.abs(d.y) > 0.95f ? new Vector3f(1.0f, 0.0f, 0.0f) : new Vector3f(0.0f, 1.0f, 0.0f);
        Vector3f side = new Vector3f(d).cross(reference).normalize();
        Vector3f up = new Vector3f(side).cross(d).normalize();
        float cos = (float) Math.cos(roll);
        float sin = (float) Math.sin(roll);
        Vector3f a = new Vector3f(side).mul(cos).add(new Vector3f(up).mul(sin));
        Vector3f b = new Vector3f(up).mul(cos).sub(new Vector3f(side).mul(sin));
        int light = Math.round(Math.max(0.0f, Math.min(1.0f, brightness)) * 255);
        bladeFace(pose, buffer, center, d, a, length, width, light);
        bladeFace(pose, buffer, center, d, b, length, width, light);
    }

    private static void bladeFace(PoseStack.Pose pose, VertexConsumer buffer, Vector3f center, Vector3f d, Vector3f side,
                                  float length, float width, int light) {
        Vector3f tip = new Vector3f(d).mul(length / 2).add(center);
        Vector3f end = new Vector3f(d).mul(-length / 2).add(center);
        Vector3f half = new Vector3f(side).mul(width / 2);
        Vector3f p0 = new Vector3f(end).sub(half);
        Vector3f p1 = new Vector3f(end).add(half);
        Vector3f p2 = new Vector3f(tip).add(half);
        Vector3f p3 = new Vector3f(tip).sub(half);
        Vector3f normal = new Vector3f(d).cross(side).normalize();
        // A ponta da textura (v = 0) vai na ponta da lâmina; as duas voltas, para ser vista dos dois lados
        bladeVertex(pose, buffer, p0, 0.0f, 1.0f, light, normal);
        bladeVertex(pose, buffer, p1, 1.0f, 1.0f, light, normal);
        bladeVertex(pose, buffer, p2, 1.0f, 0.0f, light, normal);
        bladeVertex(pose, buffer, p3, 0.0f, 0.0f, light, normal);
        normal.negate();
        bladeVertex(pose, buffer, p3, 0.0f, 0.0f, light, normal);
        bladeVertex(pose, buffer, p2, 1.0f, 0.0f, light, normal);
        bladeVertex(pose, buffer, p1, 1.0f, 1.0f, light, normal);
        bladeVertex(pose, buffer, p0, 0.0f, 1.0f, light, normal);
    }

    private static void bladeVertex(PoseStack.Pose pose, VertexConsumer buffer, Vector3f p, float u, float v, int light,
                                    Vector3f normal) {
        buffer.addVertex(pose, p.x, p.y, p.z)
                .setColor(light, light, light, 255)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, normal.x, normal.y, normal.z);
    }

    // ===== Brilhos =====

    // Uma fita de a até b, com a largura e a cor (RGB e alfa de 0 a 1) de cada ponta, de frente para a câmera
    public static void ribbon(Matrix4f matrix, VertexConsumer buffer, Vector3f a, Vector3f b, Vector3f camera,
                              float widthA, float widthB, int rgbA, float alphaA, int rgbB, float alphaB) {
        Vector3f axis = new Vector3f(b).sub(a);
        Vector3f view = new Vector3f(a).add(b).mul(0.5f).sub(camera);
        Vector3f across = axis.cross(view);
        if (across.lengthSquared() < 1.0E-10f) {
            return;
        }
        across.normalize();
        Vector3f a0 = new Vector3f(across).mul(-widthA / 2).add(a);
        Vector3f a1 = new Vector3f(across).mul(widthA / 2).add(a);
        Vector3f b1 = new Vector3f(across).mul(widthB / 2).add(b);
        Vector3f b0 = new Vector3f(across).mul(-widthB / 2).add(b);
        quad(matrix, buffer, a0, a1, b1, b0, rgbA, alphaA, rgbA, alphaA, rgbB, alphaB, rgbB, alphaB);
    }

    // Um corte: fino nas pontas e largo no meio
    public static void slash(Matrix4f matrix, VertexConsumer buffer, Vector3f a, Vector3f b, Vector3f camera, float width,
                             int rgb, float alpha) {
        Vector3f middle = new Vector3f(a).add(b).mul(0.5f);
        ribbon(matrix, buffer, a, middle, camera, 0.0f, width, rgb, alpha * 0.6f, rgb, alpha);
        ribbon(matrix, buffer, middle, b, camera, width, 0.0f, rgb, alpha, rgb, alpha * 0.6f);
    }

    // Uma esfera de brilho (as duas faces)
    public static void sphere(Matrix4f matrix, VertexConsumer buffer, Vector3f center, float radius, int rings, int segments,
                              int rgb, float alpha) {
        for (int i = 0; i < rings; i++) {
            double lat0 = Math.PI * i / rings - Math.PI / 2;
            double lat1 = Math.PI * (i + 1) / rings - Math.PI / 2;
            for (int j = 0; j < segments; j++) {
                double lon0 = 2 * Math.PI * j / segments;
                double lon1 = 2 * Math.PI * (j + 1) / segments;
                Vector3f p00 = spherePoint(center, radius, lat0, lon0);
                Vector3f p01 = spherePoint(center, radius, lat0, lon1);
                Vector3f p11 = spherePoint(center, radius, lat1, lon1);
                Vector3f p10 = spherePoint(center, radius, lat1, lon0);
                quad(matrix, buffer, p00, p01, p11, p10, rgb, alpha, rgb, alpha, rgb, alpha, rgb, alpha);
            }
        }
    }

    private static Vector3f spherePoint(Vector3f center, float radius, double lat, double lon) {
        return new Vector3f((float) (Math.cos(lat) * Math.cos(lon)), (float) Math.sin(lat),
                (float) (Math.cos(lat) * Math.sin(lon))).mul(radius).add(center);
    }

    // Um quadrilátero em dois triângulos (dragonRays desenha triângulos), dos dois lados
    public static void quad(Matrix4f matrix, VertexConsumer buffer, Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3,
                            int rgb0, float alpha0, int rgb1, float alpha1, int rgb2, float alpha2, int rgb3, float alpha3) {
        triangle(matrix, buffer, p0, rgb0, alpha0, p1, rgb1, alpha1, p2, rgb2, alpha2);
        triangle(matrix, buffer, p0, rgb0, alpha0, p2, rgb2, alpha2, p3, rgb3, alpha3);
        triangle(matrix, buffer, p2, rgb2, alpha2, p1, rgb1, alpha1, p0, rgb0, alpha0);
        triangle(matrix, buffer, p3, rgb3, alpha3, p2, rgb2, alpha2, p0, rgb0, alpha0);
    }

    private static void triangle(Matrix4f matrix, VertexConsumer buffer, Vector3f a, int rgbA, float alphaA, Vector3f b,
                                 int rgbB, float alphaB, Vector3f c, int rgbC, float alphaC) {
        glowVertex(matrix, buffer, a, rgbA, alphaA);
        glowVertex(matrix, buffer, b, rgbB, alphaB);
        glowVertex(matrix, buffer, c, rgbC, alphaC);
    }

    private static void glowVertex(Matrix4f matrix, VertexConsumer buffer, Vector3f p, int rgb, float alpha) {
        int a = Math.round(Math.max(0.0f, Math.min(1.0f, alpha)) * 255);
        buffer.addVertex(matrix, p.x, p.y, p.z).setColor((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, a);
    }

    public static float clamp01(float value) {
        return Math.max(0.0f, Math.min(1.0f, value));
    }

    public static float easeOut(float t) {
        float c = clamp01(t);
        return 1.0f - (1.0f - c) * (1.0f - c);
    }
}
