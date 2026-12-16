package com.drigohhh.megusmporigins.darkslayer.client;

import com.drigohhh.megusmporigins.darkslayer.JudgementCut;
import com.drigohhh.megusmporigins.entity.darkslayer.JudgementCutEntity;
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

import java.util.Random;

// A distorção do Judgement Cut (JudgementCutEntity): uma esfera de brilho azul que se abre num instante e se fecha
// devagar, riscada por cortes brancos que aparecem um depois do outro, cada um se desenhando de ponta a ponta e se
// apagando. Os riscos mudam a cada corte (a semente é o id da entidade e o índice do corte).
public class JudgementCutRenderer extends EntityRenderer<JudgementCutEntity> {
    private static final int SLASHES = 9;
    // Tempo entre um risco e o próximo, quanto um risco leva para se desenhar, ficar aceso e se apagar (ticks)
    private static final float SLASH_STEP = 0.5f;
    private static final float SLASH_DRAW = 0.7f;
    private static final float SLASH_HOLD = 2.5f;
    private static final float SLASH_FADE = 4.0f;

    public JudgementCutRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(JudgementCutEntity cut, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffers, int packedLight) {
        float age = cut.tickCount + partialTick;
        if (age > JudgementCutEntity.LIFETIME) {
            return;
        }
        float radius = (float) JudgementCut.RADIUS;
        Vector3f center = new Vector3f(0.0f, 0.25f, 0.0f);
        Vec3 position = cut.getPosition(partialTick);
        Vector3f camera = this.entityRenderDispatcher.camera.getPosition().subtract(position).toVector3f();

        poseStack.pushPose();
        Matrix4f matrix = poseStack.last().pose();
        VertexConsumer glow = buffers.getBuffer(DarkSlayerRender.glowType());

        // Os riscos
        Random random = new Random(cut.getId() * 31L + cut.index() * 7919L);
        for (int i = 0; i < SLASHES; i++) {
            Vector3f dir = new Vector3f((float) random.nextGaussian(), (float) random.nextGaussian() * 0.7f,
                    (float) random.nextGaussian());
            if (dir.lengthSquared() < 1.0E-4f) {
                dir.set(1.0f, 0.0f, 0.0f);
            }
            dir.normalize();
            Vector3f through = new Vector3f((float) random.nextGaussian(), (float) random.nextGaussian(),
                    (float) random.nextGaussian()).mul(radius * 0.25f).add(center);
            float half = radius * (0.85f + random.nextFloat() * 0.45f);
            float local = age - i * SLASH_STEP;
            if (local < 0.0f) {
                continue;
            }
            float drawn = DarkSlayerRender.clamp01(local / SLASH_DRAW);
            float fade = local < SLASH_HOLD ? 1.0f : DarkSlayerRender.clamp01(1.0f - (local - SLASH_HOLD) / SLASH_FADE);
            if (fade <= 0.0f) {
                continue;
            }
            Vector3f a = new Vector3f(dir).mul(-half).add(through);
            Vector3f b = new Vector3f(dir).mul(-half + 2 * half * drawn).add(through);
            DarkSlayerRender.slash(matrix, glow, a, b, camera, 0.55f, DarkSlayerRender.BLUE, 0.45f * fade);
            DarkSlayerRender.slash(matrix, glow, a, b, camera, 0.22f, DarkSlayerRender.CYAN, 0.7f * fade);
            DarkSlayerRender.slash(matrix, glow, a, b, camera, 0.07f, DarkSlayerRender.CORE, 1.0f * fade);
        }

        // A esfera: abre em 2 ticks, fica e se fecha
        float sphere;
        float alpha;
        if (age < 2.0f) {
            sphere = DarkSlayerRender.easeOut(age / 2.0f);
            alpha = 0.2f;
        } else if (age < 7.0f) {
            sphere = 1.0f;
            alpha = 0.2f;
        } else {
            float t = DarkSlayerRender.clamp01((age - 7.0f) / 6.0f);
            sphere = 1.0f - t * t;
            alpha = 0.2f * (1.0f - t);
        }
        if (sphere > 0.01f) {
            DarkSlayerRender.sphere(matrix, glow, center, radius * sphere, 8, 14, DarkSlayerRender.BLUE, alpha);
            DarkSlayerRender.sphere(matrix, glow, center, radius * sphere * 0.92f, 8, 14, DarkSlayerRender.CYAN, alpha * 0.35f);
        }
        // O clarão do primeiro instante
        if (age < 3.0f) {
            float flash = 1.0f - age / 3.0f;
            DarkSlayerRender.sphere(matrix, glow, center, 0.7f * flash + 0.2f, 6, 10, DarkSlayerRender.CORE, 0.6f * flash);
        }
        poseStack.popPose();
    }

    @Override
    public ResourceLocation getTextureLocation(JudgementCutEntity cut) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
