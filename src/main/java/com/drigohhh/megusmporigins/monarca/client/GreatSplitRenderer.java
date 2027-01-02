package com.drigohhh.megusmporigins.monarca.client;

import com.drigohhh.megusmporigins.darkslayer.client.DarkSlayerRender;
import com.drigohhh.megusmporigins.entity.monarca.GreatSplitEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

// O corte do Great Split: Horizontal (GreatSplitEntity), em brilhos somados: uma meia-lua deitada de RANGE blocos que é
// aberta da direita para a esquerda, como um golpe de espada, e depois se apaga crescendo um pouco:
// - o rastro carmesim da Mimicry, largo e fraco, por dentro;
// - o corpo ciano da armadura, com dois fios de luz mais perto dele;
// - o fio branco na borda, com faixas em pé (branca, azul e carmesim) para o corte não virar uma linha fina para quem o
//   deu, que o vê quase de lado (o plano dele é deitado).
public class GreatSplitRenderer extends EntityRenderer<GreatSplitEntity> {
    private static final float HALF_ANGLE = (float) Math.toRadians(GreatSplitEntity.HALF_ANGLE);
    private static final int SEGMENTS = 40;
    // Quanto do arco a ponta do golpe leva para aparecer inteira
    private static final float TIP = 0.25f;
    private static final int WHITE = 0xF2FEFF;
    private static final int CYAN = 0x45E6F4;
    // Puxado para o azul: somado ao verde da grama, o ciano sozinho viraria branco
    private static final int BLUE = 0x1478FF;
    private static final int DEEP_BLUE = 0x0A4FA0;
    private static final int CRIMSON = 0xC8142C;
    private static final int DARK_RED = 0x4A0010;

    public GreatSplitRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(GreatSplitEntity slash, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffers, int packedLight) {
        float age = slash.tickCount + partialTick;
        float left = 1.0f - (age - GreatSplitEntity.SWEEP_TICKS) / (GreatSplitEntity.LIFETIME - GreatSplitEntity.SWEEP_TICKS);
        float fade = DarkSlayerRender.clamp01(left);
        fade *= fade;
        if (fade <= 0.0f) {
            return;
        }
        // Até onde o golpe já chegou no arco, de -1 (a direita dele) a 1 + TIP (a ponta já passou de tudo)
        float reach = -1.0f + (2.0f + TIP) * DarkSlayerRender.easeOut(age / GreatSplitEntity.SWEEP_TICKS);
        float radius = GreatSplitEntity.RANGE * (1.0f + 0.05f * (1.0f - fade));
        double yaw = Math.toRadians(slash.getYRot());
        Vector3f forward = new Vector3f((float) -Math.sin(yaw), 0.0f, (float) Math.cos(yaw));
        // A esquerda dele
        Vector3f side = new Vector3f(0.0f, 1.0f, 0.0f).cross(forward).normalize();

        poseStack.pushPose();
        Matrix4f m = poseStack.last().pose();
        VertexConsumer b = buffers.getBuffer(DarkSlayerRender.glowType());
        blade(m, b, forward, side, radius * 0.97f, 6.5f, reach, CRIMSON, 0.55f * fade, DARK_RED, 0.0f);
        blade(m, b, forward, side, radius * 0.72f, 0.5f, reach, CRIMSON, 0.55f * fade, DARK_RED, 0.0f);
        blade(m, b, forward, side, radius * 0.84f, 0.35f, reach, CYAN, 0.6f * fade, DEEP_BLUE, 0.0f);
        blade(m, b, forward, side, radius, 3.2f, reach, CYAN, 0.95f * fade, DEEP_BLUE, 0.1f * fade);
        blade(m, b, forward, side, radius + 0.5f, 0.55f, reach, DEEP_BLUE, 0.0f, CYAN, 0.6f * fade);
        blade(m, b, forward, side, radius + 0.04f, 0.5f, reach, WHITE, fade, WHITE, 0.5f * fade);
        edge(m, b, forward, side, radius, 0.35f, reach, WHITE, fade, CYAN);
        edge(m, b, forward, side, radius + 0.02f, 1.15f, reach, BLUE, 0.9f * fade, DEEP_BLUE);
        edge(m, b, forward, side, radius * 0.72f, 0.7f, reach, CRIMSON, 0.7f * fade, DARK_RED);
        poseStack.popPose();
    }

    // De 0 a 1: as pontas do arco somem aos poucos, e a frente do golpe também
    private static float strength(float t, float reach) {
        return (float) Math.sqrt(Math.max(0.0, Math.cos(t * Math.PI * 0.5))) * DarkSlayerRender.clamp01((reach - t) / TIP);
    }

    private static Vector3f at(Vector3f forward, Vector3f side, float t, float radius) {
        float angle = t * HALF_ANGLE;
        return new Vector3f(forward).mul(Mth.cos(angle) * radius).add(new Vector3f(side).mul(Mth.sin(angle) * radius));
    }

    // Uma faixa curva deitada, grossa no meio e fina nas pontas, só até onde o golpe chegou
    private static void blade(Matrix4f m, VertexConsumer b, Vector3f forward, Vector3f side, float radius, float thickness,
                              float reach, int outerRgb, float outerAlpha, int innerRgb, float innerAlpha) {
        Vector3f lastOuter = null;
        Vector3f lastInner = null;
        float last = 0.0f;
        for (int i = 0; i <= SEGMENTS; i++) {
            float t = (float) i / SEGMENTS * 2.0f - 1.0f;
            float now = strength(t, reach);
            Vector3f outer = at(forward, side, t, radius);
            Vector3f inner = at(forward, side, t, radius - thickness * Mth.cos(t * Mth.HALF_PI));
            if (lastOuter != null && (last > 0.0f || now > 0.0f)) {
                DarkSlayerRender.quad(m, b, lastInner, lastOuter, outer, inner, innerRgb, innerAlpha * last,
                        outerRgb, outerAlpha * last, outerRgb, outerAlpha * now, innerRgb, innerAlpha * now);
            }
            lastOuter = outer;
            lastInner = inner;
            last = now;
        }
    }

    // Uma faixa em pé acompanhando o arco, forte no meio e sumindo para cima e para baixo
    private static void edge(Matrix4f m, VertexConsumer b, Vector3f forward, Vector3f side, float radius, float height,
                             float reach, int rgb, float alpha, int farRgb) {
        Vector3f lastMid = null;
        float last = 0.0f;
        for (int i = 0; i <= SEGMENTS; i++) {
            float t = (float) i / SEGMENTS * 2.0f - 1.0f;
            float now = strength(t, reach);
            Vector3f mid = at(forward, side, t, radius);
            if (lastMid != null && (last > 0.0f || now > 0.0f)) {
                for (int way = -1; way <= 1; way += 2) {
                    Vector3f far0 = new Vector3f(lastMid).add(0.0f, height * last * way, 0.0f);
                    Vector3f far1 = new Vector3f(mid).add(0.0f, height * now * way, 0.0f);
                    DarkSlayerRender.quad(m, b, lastMid, mid, far1, far0, rgb, alpha * last, rgb, alpha * now,
                            farRgb, 0.0f, farRgb, 0.0f);
                }
            }
            lastMid = mid;
            last = now;
        }
    }

    @Override
    public ResourceLocation getTextureLocation(GreatSplitEntity slash) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
