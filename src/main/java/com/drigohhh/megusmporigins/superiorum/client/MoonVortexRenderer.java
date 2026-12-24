package com.drigohhh.megusmporigins.superiorum.client;

import com.drigohhh.megusmporigins.darkslayer.client.DarkSlayerRender;
import com.drigohhh.megusmporigins.entity.superiorum.MoonVortexEntity;
import com.drigohhh.megusmporigins.superiorum.CrescentMoonCalamity;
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

// O vórtice da Calamidade: Lua Crescente do Céu (MoonVortexEntity), em brilhos somados, no ponto onde ela usou (a
// entidade fica 1 bloco acima dos pés dela):
// - a cada golpe (de HIT_INTERVAL em HIT_INTERVAL ticks), uma rajada de cortes curvos lilás em direções sorteadas, que
//   nascem perto do centro e se abrem até perto de RADIUS, e uma onda no chão;
// - quatro grandes cortes deitados girando em volta do centro, abrindo com a tempestade (o vórtice);
// - dezenas de pequenas luas crescentes azul-claras voando para fora, girando;
// - uma coluna de luz no centro com duas espirais subindo.
// Tudo some aos poucos depois do último golpe, até LIFETIME.
public class MoonVortexRenderer extends EntityRenderer<MoonVortexEntity> {
    private static final float R = MoonVortexEntity.RADIUS;
    private static final int HITS = CrescentMoonCalamity.HITS;
    private static final int HIT_INTERVAL = CrescentMoonCalamity.HIT_INTERVAL;
    private static final float STORM = HITS * HIT_INTERVAL;
    private static final float GROUND = -0.97f;
    // A rajada de cada golpe
    private static final int BURST = 5;
    private static final float BURST_LIFE = 9.0f;
    // As luas que voam para fora
    private static final int MOONS = 44;
    private static final float MOON_LIFE = 14.0f;
    // A onda no chão de cada golpe
    private static final float WAVE_LIFE = 9.0f;

    public MoonVortexRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(MoonVortexEntity vortex, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffers, int packedLight) {
        float age = vortex.tickCount + partialTick;
        if (age > MoonVortexEntity.LIFETIME) {
            return;
        }
        float fade = DarkSlayerRender.clamp01((MoonVortexEntity.LIFETIME - age) / (MoonVortexEntity.LIFETIME - STORM));
        float appear = DarkSlayerRender.clamp01(age / 2.0f);
        float alpha = fade * appear;
        if (alpha <= 0.0f) {
            return;
        }
        poseStack.pushPose();
        Matrix4f m = poseStack.last().pose();
        VertexConsumer b = buffers.getBuffer(DarkSlayerRender.glowType());
        Vector3f camera = this.entityRenderDispatcher.camera.getPosition().subtract(vortex.getPosition(partialTick)).toVector3f();
        int seed = vortex.getId() * 131;

        groundWaves(m, b, age, alpha);
        spinningBlades(m, b, age, alpha);
        bursts(m, b, age, alpha, seed);
        moons(m, b, camera, age, alpha, seed);
        column(m, b, camera, age, alpha);
        poseStack.popPose();
    }

    // A onda que se abre no chão a cada golpe, e um brilho fraco cobrindo a área
    private static void groundWaves(Matrix4f m, VertexConsumer b, float age, float alpha) {
        float open = DarkSlayerRender.easeOut(age / 8.0f);
        SuperiorUmRender.flatDisc(m, b, 0.0f, 0.0f, GROUND, R * open, 48, VIOLET, 0.16f * alpha, 0.02f * alpha);
        SuperiorUmRender.flatRing(m, b, 0.0f, 0.0f, GROUND + 0.004f, R * open, 0.18f, 96, 0.0f, (float) (Math.PI * 2), LILAC,
                0.5f * alpha);
        for (int hit = 0; hit < HITS; hit++) {
            float t = (age - hit * HIT_INTERVAL) / WAVE_LIFE;
            if (t < 0.0f || t > 1.0f) {
                continue;
            }
            float radius = 1.0f + (R - 1.0f) * DarkSlayerRender.easeOut(t);
            float a = alpha * (1.0f - t);
            SuperiorUmRender.flatRing(m, b, 0.0f, 0.0f, GROUND + 0.008f, radius, 1.2f * (1.0f - t) + 0.15f, 72, 0.0f,
                    (float) (Math.PI * 2), VIOLET, 0.35f * a);
            SuperiorUmRender.flatRing(m, b, 0.0f, 0.0f, GROUND + 0.01f, radius, 0.14f, 72, 0.0f, (float) (Math.PI * 2), MOON,
                    0.8f * a);
        }
    }

    // Os quatro grandes cortes deitados girando em volta do centro, abrindo com a tempestade e um pouco inclinados
    private static void spinningBlades(Matrix4f m, VertexConsumer b, float age, float alpha) {
        float radius = 2.5f + (R - 3.5f) * DarkSlayerRender.easeOut(age / STORM);
        float spin = age * 0.32f;
        for (int i = 0; i < 4; i++) {
            float angle = spin + (float) (Math.PI / 2 * i);
            float tilt = (float) Math.toRadians(i % 2 == 0 ? 6.0 : -6.0);
            Vector3f u = new Vector3f((float) Math.cos(angle), 0.0f, (float) Math.sin(angle));
            Vector3f v = new Vector3f((float) -Math.sin(angle), 0.0f, (float) Math.cos(angle));
            v.add(0.0f, (float) Math.sin(tilt), 0.0f).normalize();
            Vector3f center = new Vector3f(0.0f, 0.4f + 0.3f * i, 0.0f);
            float half = (float) Math.toRadians(38.0);
            float thickness = 0.9f + radius * 0.08f;
            SuperiorUmRender.arcBlade(m, b, center, u, v, radius + 0.3f, thickness * 2.0f, half * 1.05f, 20, VIOLET,
                    0.35f * alpha, VIOLET, 0.0f);
            SuperiorUmRender.arcBlade(m, b, center, u, v, radius, thickness, half, 20, LILAC, 0.85f * alpha, VIOLET,
                    0.1f * alpha);
            SuperiorUmRender.arcBlade(m, b, center, u, v, radius + 0.05f, 0.28f, half * 0.96f, 20, WHITE, 0.95f * alpha, MOON,
                    0.5f * alpha);
        }
    }

    // A rajada de cortes de cada golpe: cada corte num plano sorteado em volta do centro, abrindo de perto do centro até o
    // raio dele e sumindo
    private static void bursts(Matrix4f m, VertexConsumer b, float age, float alpha, int seed) {
        for (int hit = 0; hit < HITS; hit++) {
            float t = (age - hit * HIT_INTERVAL) / BURST_LIFE;
            if (t < 0.0f || t > 1.0f) {
                continue;
            }
            float a = alpha * (t < 0.15f ? t / 0.15f : 1.0f - (t - 0.15f) / 0.85f);
            for (int k = 0; k < BURST; k++) {
                int id = hit * BURST + k;
                float heading = MoonSlashRenderer.hash(seed, id) * 6.2832f;
                float elevation = (float) Math.toRadians((MoonSlashRenderer.hash(seed + 1, id) - 0.5f) * 36.0f);
                float roll = (float) Math.toRadians((MoonSlashRenderer.hash(seed + 2, id) - 0.5f) * 100.0f);
                float reach = 6.0f + MoonSlashRenderer.hash(seed + 3, id) * (R - 7.0f);
                float half = (float) Math.toRadians(22.0f + MoonSlashRenderer.hash(seed + 4, id) * 30.0f);
                Vector3f u = new Vector3f((float) (Math.cos(heading) * Math.cos(elevation)), (float) Math.sin(elevation),
                        (float) (Math.sin(heading) * Math.cos(elevation)));
                Vector3f tangent = new Vector3f((float) -Math.sin(heading), 0.0f, (float) Math.cos(heading));
                Vector3f normal = new Vector3f(u).cross(tangent).normalize();
                Vector3f v = new Vector3f(tangent).mul((float) Math.cos(roll)).add(normal.mul((float) Math.sin(roll))).normalize();
                float radius = reach * (0.3f + 0.7f * DarkSlayerRender.easeOut(t));
                float thickness = 0.5f + radius * 0.07f;
                Vector3f center = new Vector3f();
                SuperiorUmRender.arcBlade(m, b, center, u, v, radius + 0.2f, thickness * 2.0f, half * 1.05f, 16, VIOLET,
                        0.3f * a, VIOLET, 0.0f);
                SuperiorUmRender.arcBlade(m, b, center, u, v, radius, thickness, half, 16, LILAC, 0.9f * a, VIOLET, 0.1f * a);
                SuperiorUmRender.arcBlade(m, b, center, u, v, radius + 0.04f, 0.22f, half * 0.95f, 16, WHITE, a, MOON, 0.5f * a);
            }
        }
    }

    // As pequenas luas: cada uma nasce num momento da tempestade, perto do centro, e voa para fora girando
    private static void moons(Matrix4f m, VertexConsumer b, Vector3f camera, float age, float alpha, int seed) {
        for (int i = 0; i < MOONS; i++) {
            float born = (float) i / MOONS * (STORM - 4.0f);
            float t = (age - born) / MOON_LIFE;
            if (t < 0.0f || t > 1.0f) {
                continue;
            }
            float heading = MoonSlashRenderer.hash(seed + 11, i) * 6.2832f;
            float rise = (MoonSlashRenderer.hash(seed + 12, i) - 0.3f) * 0.35f;
            float reach = 7.0f + MoonSlashRenderer.hash(seed + 13, i) * (R - 6.0f);
            float distance = 1.0f + (reach - 1.0f) * DarkSlayerRender.easeOut(t);
            Vector3f at = new Vector3f((float) Math.cos(heading), rise, (float) Math.sin(heading)).mul(distance);
            at.y += (MoonSlashRenderer.hash(seed + 14, i) - 0.4f) * 2.5f;
            float size = 0.35f + MoonSlashRenderer.hash(seed + 15, i) * 0.55f;
            float roll = age * (0.25f + MoonSlashRenderer.hash(seed + 16, i) * 0.3f) * (i % 2 == 0 ? 1.0f : -1.0f);
            float a = alpha * (t < 0.1f ? t / 0.1f : 1.0f - (t - 0.1f) / 0.9f);
            SuperiorUmRender.billboardCrescent(m, b, at, camera, size * 1.8f, roll, LILAC, 0.25f * a, VIOLET, 0.0f);
            SuperiorUmRender.billboardCrescent(m, b, at, camera, size, roll, MOON, 0.95f * a, WHITE, 0.4f * a);
        }
    }

    // A coluna de luz no centro e as duas espirais subindo em volta dela
    private static void column(Matrix4f m, VertexConsumer b, Vector3f camera, float age, float alpha) {
        float strength = alpha * DarkSlayerRender.clamp01(1.0f - (age - STORM) / 6.0f);
        if (strength <= 0.0f) {
            return;
        }
        Vector3f bottom = new Vector3f(0.0f, GROUND, 0.0f);
        Vector3f top = new Vector3f(0.0f, 6.0f, 0.0f);
        DarkSlayerRender.ribbon(m, b, bottom, top, camera, 1.6f, 0.3f, VIOLET, 0.4f * strength, VIOLET, 0.0f);
        DarkSlayerRender.ribbon(m, b, bottom, top, camera, 0.45f, 0.08f, MOON, 0.9f * strength, LILAC, 0.0f);
        int steps = 28;
        for (int strand = 0; strand < 2; strand++) {
            Vector3f last = null;
            for (int i = 0; i <= steps; i++) {
                float h = (float) i / steps;
                float angle = age * 0.45f + h * 9.0f + strand * (float) Math.PI;
                float radius = 0.5f + h * 1.1f;
                Vector3f point = new Vector3f((float) Math.cos(angle) * radius, GROUND + h * 6.5f, (float) Math.sin(angle) * radius);
                if (last != null) {
                    float a = strength * (1.0f - h);
                    DarkSlayerRender.ribbon(m, b, last, point, camera, 0.18f, 0.18f, LILAC, 0.8f * a, MOON, 0.8f * a);
                }
                last = point;
            }
        }
    }

    @Override
    public ResourceLocation getTextureLocation(MoonVortexEntity vortex) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
