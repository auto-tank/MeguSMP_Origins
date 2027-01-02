package com.drigohhh.megusmporigins.inkling.client;

import com.drigohhh.megusmporigins.entity.inkling.InkWaveEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

// O Tsunami de Tinta (InkWaveEntity): uma onda que se curva para a frente. O perfil (PROFILE) é o corte dela visto de lado,
// repetido de faixa em faixa: cada uma tem a altura do próprio chão, e a crista balança. A tinta sobe pela frente da onda
// e cai pela crista.
public class InkWaveRenderer extends EntityRenderer<InkWaveEntity> {
    // Para a frente (blocos) e para cima (fração da altura da faixa), de trás para a frente, por cima da crista
    private static final float[][] PROFILE = {
            {-2.6f, -0.12f}, {-2.0f, 0.16f}, {-1.35f, 0.44f}, {-0.75f, 0.72f}, {-0.05f, 0.93f}, {0.75f, 1.0f},
            {1.45f, 0.93f}, {1.85f, 0.78f}, {1.55f, 0.72f}, {1.0f, 0.66f}, {0.55f, 0.48f}, {0.4f, 0.28f},
            {0.6f, 0.1f}, {1.3f, -0.1f}};
    private static final float TILE = 4.0f;

    public InkWaveRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(InkWaveEntity wave, float yaw, float partialTick, PoseStack poseStack, MultiBufferSource buffer, int light) {
        float rise = wave.rise(partialTick);
        if (rise <= 0.01f) {
            return;
        }
        VertexConsumer ink = buffer.getBuffer(RenderType.entityCutoutNoCull(InkZoneRenderer.INK));
        PoseStack.Pose pose = poseStack.last();
        Vec3 front = wave.direction();
        float baseY = (float) Mth.lerp(partialTick, wave.yo, wave.getY());
        float time = wave.tickCount + partialTick;
        int lanes = InkWaveEntity.LANES;
        // Os pontos de cada emenda entre faixas: [emenda][ponto][x, y, z, comprimento no perfil]
        float[][][] points = new float[lanes + 1][][];
        for (int edge = 0; edge <= lanes; edge++) {
            points[edge] = edge(wave, edge, partialTick, rise, front, baseY, time);
        }
        for (int lane = 0; lane < lanes; lane++) {
            if (!wave.isLaneUp(lane)) {
                continue;
            }
            float[][] a = points[lane];
            float[][] b = points[lane + 1];
            int laneLight = LevelRenderer.getLightColor(wave.level(), BlockPos.containing(wave.getX() + a[5][0],
                    wave.getY() + a[5][1], wave.getZ() + a[5][2]));
            for (int i = 0; i + 1 < PROFILE.length; i++) {
                quad(pose, ink, a[i], a[i + 1], b[i + 1], b[i], lane, time, laneLight);
            }
        }
        super.render(wave, yaw, partialTick, poseStack, buffer, light);
    }

    private static float[][] edge(InkWaveEntity wave, int edge, float partialTick, float rise, Vec3 front, float baseY, float time) {
        int lanes = InkWaveEntity.LANES;
        float ground = 0.0f;
        float height = 0.0f;
        int known = 0;
        for (int lane = edge - 1; lane <= edge; lane++) {
            if (lane >= 0 && lane < lanes && wave.isLaneUp(lane)) {
                ground += wave.laneGround(lane, partialTick);
                height += InkWaveEntity.laneHeight(lane);
                known++;
            }
        }
        if (known == 0) {
            return new float[PROFILE.length][4];
        }
        ground = ground / known - baseY;
        // A ponta solta de uma faixa desce até o chão
        height = height / known * (known == 2 ? 1.0f : 0.35f) * rise;
        height *= 1.0f + 0.07f * Mth.sin(edge * 1.9f + time * 0.35f) + 0.05f * Mth.sin(edge * 0.8f - time * 0.21f);
        float off = edge - lanes / 2.0f;
        float curl = 0.35f + 0.65f * rise;
        float[][] points = new float[PROFILE.length][];
        float along = 0.0f;
        for (int i = 0; i < PROFILE.length; i++) {
            float ahead = PROFILE[i][0] * curl + 0.25f * Mth.sin(edge * 1.3f + time * 0.28f) * PROFILE[i][1];
            float up = ground + PROFILE[i][1] * height;
            if (i > 0) {
                along += Mth.sqrt(Mth.square(PROFILE[i][0] - PROFILE[i - 1][0])
                        + Mth.square((PROFILE[i][1] - PROFILE[i - 1][1]) * InkWaveEntity.HEIGHT));
            }
            points[i] = new float[] {(float) (front.x * ahead - front.z * off), up, (float) (front.z * ahead + front.x * off), along};
        }
        return points;
    }

    private static void quad(PoseStack.Pose pose, VertexConsumer ink, float[] a, float[] b, float[] c, float[] d, int lane,
                             float time, int light) {
        float ux = b[0] - a[0];
        float uy = b[1] - a[1];
        float uz = b[2] - a[2];
        float vx = d[0] - a[0];
        float vy = d[1] - a[1];
        float vz = d[2] - a[2];
        float nx = vy * uz - vz * uy;
        float ny = vz * ux - vx * uz;
        float nz = vx * uy - vy * ux;
        float length = Math.max(1.0E-4f, Mth.sqrt(nx * nx + ny * ny + nz * nz));
        nx /= length;
        ny /= length;
        nz /= length;
        float flow = time * 0.05f;
        vertex(pose, ink, a, lane, flow, light, nx, ny, nz);
        vertex(pose, ink, b, lane, flow, light, nx, ny, nz);
        vertex(pose, ink, c, lane + 1, flow, light, nx, ny, nz);
        vertex(pose, ink, d, lane + 1, flow, light, nx, ny, nz);
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer ink, float[] at, int edge, float flow, int light,
                               float nx, float ny, float nz) {
        ink.addVertex(pose, at[0], at[1], at[2]).setColor(255, 255, 255, 255).setUv(edge / TILE, at[3] / TILE - flow)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }

    @Override
    public boolean shouldRender(InkWaveEntity wave, Frustum frustum, double x, double y, double z) {
        return true;
    }

    @Override
    public ResourceLocation getTextureLocation(InkWaveEntity wave) {
        return InkZoneRenderer.INK;
    }
}
