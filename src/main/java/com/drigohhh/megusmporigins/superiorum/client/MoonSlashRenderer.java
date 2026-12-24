package com.drigohhh.megusmporigins.superiorum.client;

import com.drigohhh.megusmporigins.darkslayer.client.DarkSlayerRender;
import com.drigohhh.megusmporigins.entity.superiorum.MoonSlashEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import static com.drigohhh.megusmporigins.superiorum.client.SuperiorUmRender.LILAC;
import static com.drigohhh.megusmporigins.superiorum.client.SuperiorUmRender.MOON;
import static com.drigohhh.megusmporigins.superiorum.client.SuperiorUmRender.VIOLET;
import static com.drigohhh.megusmporigins.superiorum.client.SuperiorUmRender.WHITE;

// O corte do Ouroboros (MoonSlashEntity), em brilhos somados: uma meia-lua horizontal enorme que corre da usuária até
// RANGE blocos em SWEEP_TICKS, do jeito da Respiração da Lua:
// - o corte em camadas: o brilho violeta largo, o corpo lilás e a borda azul-clara, com dois rastros mais fracos atrás;
// - uma faixa vertical na borda, para o corte não sumir quando visto de lado (o plano dele é deitado);
// - pequenas luas crescentes de frente para a câmera, espalhadas pela borda, girando.
// Depois de chegar ao fim, tudo some aos poucos até LIFETIME.
public class MoonSlashRenderer extends EntityRenderer<MoonSlashEntity> {
    private static final float HALF_ANGLE = (float) Math.toRadians(MoonSlashEntity.HALF_ANGLE);
    private static final int SEGMENTS = 36;
    private static final int MOONS = 9;

    public MoonSlashRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(MoonSlashEntity slash, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffers, int packedLight) {
        float age = slash.tickCount + partialTick;
        if (age > MoonSlashEntity.LIFETIME) {
            return;
        }
        float sweep = DarkSlayerRender.easeOut(age / MoonSlashEntity.SWEEP_TICKS);
        float fade = DarkSlayerRender.clamp01(1.0f - (age - MoonSlashEntity.SWEEP_TICKS)
                / (MoonSlashEntity.LIFETIME - MoonSlashEntity.SWEEP_TICKS));
        float appear = DarkSlayerRender.clamp01(age / 1.5f);
        float alpha = fade * appear;
        if (alpha <= 0.0f) {
            return;
        }
        float front = 1.0f + (MoonSlashEntity.RANGE - 1.0f) * sweep;
        double yaw = Math.toRadians(slash.getYRot());
        Vector3f u = new Vector3f((float) -Math.sin(yaw), 0.0f, (float) Math.cos(yaw));
        Vector3f v = new Vector3f(u).cross(0.0f, 1.0f, 0.0f).normalize();
        Vector3f center = new Vector3f();

        poseStack.pushPose();
        Matrix4f m = poseStack.last().pose();
        VertexConsumer b = buffers.getBuffer(DarkSlayerRender.glowType());
        Vector3f camera = this.entityRenderDispatcher.camera.getPosition().subtract(slash.getPosition(partialTick)).toVector3f();

        // Os rastros atrás da frente (mais fracos e mais finos)
        SuperiorUmRender.arcBlade(m, b, center, u, v, front * 0.55f, 0.6f + front * 0.05f, HALF_ANGLE, SEGMENTS, LILAC,
                0.22f * alpha, VIOLET, 0.0f);
        SuperiorUmRender.arcBlade(m, b, center, u, v, front * 0.78f, 0.8f + front * 0.07f, HALF_ANGLE, SEGMENTS, LILAC,
                0.38f * alpha, VIOLET, 0.0f);
        // O corte: brilho largo, corpo e borda
        float thickness = 1.0f + front * 0.12f;
        SuperiorUmRender.arcBlade(m, b, center, u, v, front + 0.35f, thickness * 2.2f, HALF_ANGLE * 1.04f, SEGMENTS, VIOLET,
                0.45f * alpha, VIOLET, 0.0f);
        SuperiorUmRender.arcBlade(m, b, center, u, v, front, thickness, HALF_ANGLE, SEGMENTS, LILAC, 0.95f * alpha, VIOLET,
                0.15f * alpha);
        SuperiorUmRender.arcBlade(m, b, center, u, v, front + 0.06f, 0.32f, HALF_ANGLE * 0.97f, SEGMENTS, WHITE, alpha, MOON,
                0.6f * alpha);
        rim(m, b, u, v, front + 0.03f, 0.42f + front * 0.015f, alpha);

        // As pequenas luas na borda, cada uma no seu lugar (fixo por corte) e girando
        int seed = slash.getId() * 31;
        for (int i = 0; i < MOONS; i++) {
            float t = (i + 0.5f) / MOONS * 2.0f - 1.0f + (hash(seed, i) - 0.5f) * 0.12f;
            float angle = t * HALF_ANGLE * 0.92f;
            float behind = 0.4f + hash(seed + 7, i) * 1.8f;
            float r = Math.max(0.5f, front - behind);
            Vector3f at = new Vector3f(u).mul((float) Math.cos(angle) * r).add(new Vector3f(v).mul((float) Math.sin(angle) * r));
            at.y += (hash(seed + 13, i) - 0.4f) * 0.9f;
            float size = (0.28f + hash(seed + 3, i) * 0.32f) * (0.6f + 0.4f * sweep);
            float roll = age * 0.35f * (i % 2 == 0 ? 1.0f : -1.0f) + hash(seed + 5, i) * 6.28f;
            float edge = (float) Math.sqrt(Math.cos(t * Math.PI * 0.5));
            SuperiorUmRender.billboardCrescent(m, b, at, camera, size * 1.7f, roll, LILAC, 0.25f * alpha * edge, VIOLET, 0.0f);
            SuperiorUmRender.billboardCrescent(m, b, at, camera, size, roll, MOON, 0.95f * alpha * edge, WHITE, 0.35f * alpha * edge);
        }
        poseStack.popPose();
    }

    // A faixa vertical na borda do corte: mais forte na altura do corte e sumindo para cima e para baixo; as pontas somem
    private static void rim(Matrix4f m, VertexConsumer b, Vector3f u, Vector3f v, float radius, float height, float alpha) {
        Vector3f lastMid = null;
        float lastFade = 0.0f;
        for (int i = 0; i <= SEGMENTS; i++) {
            float t = (float) i / SEGMENTS * 2.0f - 1.0f;
            float angle = t * HALF_ANGLE;
            Vector3f mid = new Vector3f(u).mul((float) Math.cos(angle) * radius).add(new Vector3f(v).mul((float) Math.sin(angle) * radius));
            float fade = (float) Math.sqrt(Math.cos(t * Math.PI * 0.5));
            if (lastMid != null) {
                float h0 = height * lastFade;
                float h1 = height * fade;
                Vector3f top0 = new Vector3f(lastMid).add(0.0f, h0, 0.0f);
                Vector3f top1 = new Vector3f(mid).add(0.0f, h1, 0.0f);
                Vector3f bottom0 = new Vector3f(lastMid).add(0.0f, -h0, 0.0f);
                Vector3f bottom1 = new Vector3f(mid).add(0.0f, -h1, 0.0f);
                float a0 = alpha * lastFade;
                float a1 = alpha * fade;
                DarkSlayerRender.quad(m, b, lastMid, mid, top1, top0, MOON, a0 * 0.8f, MOON, a1 * 0.8f, LILAC, 0.0f, LILAC, 0.0f);
                DarkSlayerRender.quad(m, b, lastMid, mid, bottom1, bottom0, MOON, a0 * 0.8f, MOON, a1 * 0.8f, LILAC, 0.0f,
                        LILAC, 0.0f);
            }
            lastMid = mid;
            lastFade = fade;
        }
    }

    // Um número de 0 a 1 que só depende de (seed, i): os detalhes ficam iguais de um quadro para o outro
    static float hash(int seed, int i) {
        int h = seed * 0x9E3779B1 + i * 0x85EBCA6B;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 12;
        h *= 0x297A2D39;
        h ^= h >>> 15;
        return (h >>> 8) / 16777216.0f;
    }

    @Override
    public ResourceLocation getTextureLocation(MoonSlashEntity slash) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
