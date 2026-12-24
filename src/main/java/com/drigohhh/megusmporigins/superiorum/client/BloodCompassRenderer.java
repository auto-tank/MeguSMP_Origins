package com.drigohhh.megusmporigins.superiorum.client;

import com.drigohhh.megusmporigins.darkslayer.client.DarkSlayerRender;
import com.drigohhh.megusmporigins.entity.superiorum.BloodCompassEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import static com.drigohhh.megusmporigins.superiorum.client.SuperiorUmRender.CRIMSON;
import static com.drigohhh.megusmporigins.superiorum.client.SuperiorUmRender.DEEP_RED;
import static com.drigohhh.megusmporigins.superiorum.client.SuperiorUmRender.GOLD;
import static com.drigohhh.megusmporigins.superiorum.client.SuperiorUmRender.PALE_GOLD;

// A bússola de sangue do Hakkai Satsu (BloodCompassEntity), deitada no chão, 8x8 blocos, em brilhos somados:
// - o anel de fora e, dentro dele, um anel de marcações (como as de uma bússola) girando devagar;
// - seis raios em forma de floco de neve, com farpas, que terminam em hexágonos com um olho dourado dentro (os seis
//   olhos da Lua Superior Um); entre eles, seis raios menores com um círculo na ponta;
// - no centro, um hexagrama e um núcleo pulsando.
// No primeiro segundo tudo cresce do centro para fora, com uma onda que se abre pelo chão e colunas de luz subindo dos
// seis olhos; depois o desenho pulsa devagar, e nos últimos 2s some aos poucos.
public class BloodCompassRenderer extends EntityRenderer<BloodCompassEntity> {
    private static final float Y = 0.03f;
    private static final float R = BloodCompassEntity.RADIUS;
    private static final float GROW_TICKS = 16.0f;
    private static final float FADE_TICKS = 40.0f;
    private static final float WAVE_TICKS = 14.0f;
    private static final float PILLAR_TICKS = 60.0f;

    public BloodCompassRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(BloodCompassEntity compass, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffers, int packedLight) {
        float age = compass.age(partialTick);
        if (age > BloodCompassEntity.LIFETIME) {
            return;
        }
        float grow = DarkSlayerRender.easeOut(age / GROW_TICKS);
        float fade = DarkSlayerRender.clamp01((BloodCompassEntity.LIFETIME - age) / FADE_TICKS);
        float pulse = 0.85f + 0.15f * (float) Math.sin(age * 0.15f);
        float alpha = fade * pulse;
        if (alpha <= 0.0f) {
            return;
        }
        poseStack.pushPose();
        Matrix4f m = poseStack.last().pose();
        VertexConsumer b = buffers.getBuffer(DarkSlayerRender.glowType());
        Vec3 position = compass.getPosition(partialTick);
        Vector3f camera = this.entityRenderDispatcher.camera.getPosition().subtract(position).toVector3f();

        // O brilho de fundo, avermelhando o chão
        SuperiorUmRender.flatDisc(m, b, 0.0f, 0.0f, Y - 0.01f, R * grow, 40, DEEP_RED, 0.28f * alpha, 0.05f * alpha);

        // Os anéis de fora e as marcações
        SuperiorUmRender.glowRing(m, b, 0.0f, 0.0f, Y, R * grow - 0.08f, 0.09f, 72, CRIMSON, CRIMSON, alpha);
        SuperiorUmRender.glowRing(m, b, 0.0f, 0.0f, Y, (R - 0.48f) * grow, 0.05f, 64, CRIMSON, PALE_GOLD, 0.8f * alpha);
        float spin = age * 0.004f;
        for (int i = 0; i < 36; i++) {
            float a = spin + (float) (Math.PI * 2 * i / 36);
            boolean major = i % 3 == 0;
            float r0 = (R - 0.46f) * grow;
            float r1 = (major ? R - 0.14f : R - 0.3f) * grow;
            SuperiorUmRender.glowLine(m, b, cos(a) * r0, sin(a) * r0, cos(a) * r1, sin(a) * r1, Y, major ? 0.06f : 0.035f,
                    CRIMSON, major ? PALE_GOLD : CRIMSON, alpha * (major ? 0.95f : 0.7f));
        }

        // Os seis raios de floco de neve, com os olhos nas pontas
        for (int i = 0; i < 6; i++) {
            float a = (float) (Math.PI * 2 * i / 6);
            spoke(m, b, a, grow, alpha);
            eye(m, b, a, grow, alpha, age, i);
        }
        // Os seis raios menores
        for (int i = 0; i < 6; i++) {
            float a = (float) (Math.PI * 2 * i / 6 + Math.PI / 6);
            float r0 = 0.95f * grow;
            float r1 = 2.15f * grow;
            SuperiorUmRender.glowLine(m, b, cos(a) * r0, sin(a) * r0, cos(a) * r1, sin(a) * r1, Y, 0.05f, CRIMSON, CRIMSON,
                    0.85f * alpha);
            SuperiorUmRender.glowRing(m, b, cos(a) * 2.35f * grow, sin(a) * 2.35f * grow, Y, 0.2f * grow, 0.04f, 16,
                    CRIMSON, PALE_GOLD, 0.8f * alpha);
        }

        // O hexagrama e o núcleo
        float star = 0.75f * grow;
        SuperiorUmRender.flatPolygon(m, b, 0.0f, 0.0f, Y, star, 3, (float) (Math.PI / 2), 0.05f, CRIMSON, GOLD, alpha);
        SuperiorUmRender.flatPolygon(m, b, 0.0f, 0.0f, Y, star, 3, (float) (-Math.PI / 2), 0.05f, CRIMSON, GOLD, alpha);
        SuperiorUmRender.glowRing(m, b, 0.0f, 0.0f, Y, star, 0.04f, 32, CRIMSON, CRIMSON, 0.9f * alpha);
        float core = 0.28f + 0.06f * (float) Math.sin(age * 0.3f);
        SuperiorUmRender.flatDisc(m, b, 0.0f, 0.0f, Y + 0.005f, core * grow, 20, GOLD, 0.9f * alpha, 0.0f);

        // A onda que se abre pelo chão no primeiro instante
        if (age < WAVE_TICKS) {
            float t = age / WAVE_TICKS;
            float wave = DarkSlayerRender.easeOut(t) * (R + 2.5f);
            SuperiorUmRender.flatRing(m, b, 0.0f, 0.0f, Y + 0.01f, wave, 0.9f * (1.0f - t) + 0.1f, 72, 0.0f,
                    (float) (Math.PI * 2), CRIMSON, 0.7f * (1.0f - t));
            SuperiorUmRender.flatRing(m, b, 0.0f, 0.0f, Y + 0.012f, wave, 0.12f, 72, 0.0f, (float) (Math.PI * 2),
                    PALE_GOLD, 0.9f * (1.0f - t));
        }

        // As colunas de luz subindo dos seis olhos
        if (age < PILLAR_TICKS) {
            float rise = DarkSlayerRender.easeOut(age / 12.0f);
            float pillarAlpha = DarkSlayerRender.clamp01(1.0f - (age - 12.0f) / (PILLAR_TICKS - 12.0f));
            for (int i = 0; i < 6; i++) {
                float a = (float) (Math.PI * 2 * i / 6);
                Vector3f base = new Vector3f(cos(a) * 2.95f * grow, Y, sin(a) * 2.95f * grow);
                Vector3f top = new Vector3f(base).add(0.0f, 3.2f * rise, 0.0f);
                DarkSlayerRender.ribbon(m, b, base, top, camera, 0.55f, 0.05f, CRIMSON, 0.55f * pillarAlpha, CRIMSON, 0.0f);
                DarkSlayerRender.ribbon(m, b, base, top, camera, 0.16f, 0.02f, PALE_GOLD, 0.9f * pillarAlpha, GOLD, 0.0f);
            }
        }
        poseStack.popPose();
    }

    // Um raio de floco de neve: a linha do centro até o olho, com dois pares de farpas para trás
    private static void spoke(Matrix4f m, VertexConsumer b, float a, float grow, float alpha) {
        float r0 = 0.85f * grow;
        float r1 = 2.5f * grow;
        SuperiorUmRender.glowLine(m, b, cos(a) * r0, sin(a) * r0, cos(a) * r1, sin(a) * r1, Y, 0.08f, CRIMSON, CRIMSON, alpha);
        SuperiorUmRender.glowLine(m, b, cos(a) * r0, sin(a) * r0, cos(a) * r1, sin(a) * r1, Y + 0.002f, 0.025f, CRIMSON,
                PALE_GOLD, 0.8f * alpha);
        for (float at : new float[]{1.35f, 1.95f}) {
            float base = at * grow;
            float barb = (at < 1.5f ? 0.5f : 0.38f) * grow;
            float bx = cos(a) * base;
            float bz = sin(a) * base;
            for (int side = -1; side <= 1; side += 2) {
                float ba = a + side * (float) Math.toRadians(140.0);
                SuperiorUmRender.glowLine(m, b, bx, bz, bx + cos(ba) * barb, bz + sin(ba) * barb, Y, 0.05f, CRIMSON,
                        CRIMSON, 0.9f * alpha);
            }
        }
    }

    // O hexágono na ponta do raio com o olho dourado dentro: o contorno de amêndoa, a íris num anel (o meio escuro é a
    // pupila, já que um brilho somado não escurece) e o brilho pulsando de vez em quando
    private static void eye(Matrix4f m, VertexConsumer b, float a, float grow, float alpha, float age, int index) {
        float cx = cos(a) * 2.95f * grow;
        float cz = sin(a) * 2.95f * grow;
        float size = 0.46f * grow;
        SuperiorUmRender.flatPolygon(m, b, cx, cz, Y, size, 6, a, 0.05f, CRIMSON, CRIMSON, alpha);
        SuperiorUmRender.flatDisc(m, b, cx, cz, Y - 0.005f, size * 0.9f, 12, DEEP_RED, 0.35f * alpha, 0.1f * alpha);
        // A amêndoa: dois arcos, de um canto do olho ao outro, atravessados ao raio
        float across = a + (float) (Math.PI / 2);
        float width = size * 0.78f;
        float height = size * 0.38f;
        int segments = 10;
        for (int side = -1; side <= 1; side += 2) {
            float lastX = 0.0f;
            float lastZ = 0.0f;
            for (int i = 0; i <= segments; i++) {
                float t = (float) i / segments * 2.0f - 1.0f;
                float along = t * width;
                float bulge = side * height * (1.0f - t * t);
                float x = cx + cos(across) * along + cos(a) * bulge;
                float z = cz + sin(across) * along + sin(a) * bulge;
                if (i > 0) {
                    SuperiorUmRender.glowLine(m, b, lastX, lastZ, x, z, Y + 0.003f, 0.04f, CRIMSON, GOLD, alpha);
                }
                lastX = x;
                lastZ = z;
            }
        }
        // A íris: abre devagar no começo e "pisca" de vez em quando (cada olho no seu tempo)
        float blink = (float) Math.max(0.0, Math.sin((age + index * 37.0f) * 0.045f));
        float open = DarkSlayerRender.clamp01((age - 6.0f) / 10.0f) * (blink > 0.995f ? 0.3f : 1.0f);
        float iris = size * 0.24f * open;
        if (iris > 0.01f) {
            SuperiorUmRender.flatRing(m, b, cx, cz, Y + 0.004f, iris, iris * 0.55f, 18, 0.0f, (float) (Math.PI * 2), GOLD,
                    alpha);
            SuperiorUmRender.flatRing(m, b, cx, cz, Y + 0.005f, iris * 1.25f, 0.025f, 18, 0.0f, (float) (Math.PI * 2),
                    PALE_GOLD, 0.8f * alpha);
        }
    }

    private static float cos(float a) {
        return (float) Math.cos(a);
    }

    private static float sin(float a) {
        return (float) Math.sin(a);
    }

    @Override
    public ResourceLocation getTextureLocation(BloodCompassEntity compass) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
