package com.drigohhh.megusmporigins.skyborn.client;

import com.drigohhh.megusmporigins.clowntown.client.SoapBubbleRenderer;
import com.drigohhh.megusmporigins.darkslayer.client.DarkSlayerRender;
import com.drigohhh.megusmporigins.entity.skyborn.SunOrbEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

// O sol do Segundo Sol, um orbe de luz puro: o miolo branco opaco (a esfera da bolha de sabão do Clown Town,
// SoapBubbleRenderer.drawSphere, branca) com camadas de brilho somado em volta, pulsando (os brilhos do Dark Slayer,
// DarkSlayerRender). Canalizando, um feixe fino de luz desce do céu até ele e fios de luz dourada vêm de todos os lados e
// entram nele; arremessado, deixa um rastro de luz. As chamas brancas em volta saem do SunOrbEntity.
public class SunOrbRenderer extends EntityRenderer<SunOrbEntity> {
    private static final int CORE_ALPHA = 255;
    private static final float PILLAR_HEIGHT = 80.0f;
    private static final int GATHER_STREAKS = 14;
    private static final float GATHER_CYCLE = 18.0f;
    private static final float GATHER_DISTANCE = 7.0f;

    public SunOrbRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0f;
    }

    @Override
    public void render(SunOrbEntity orb, float entityYaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        float radius = orb.radius();
        float time = orb.tickCount + partialTicks;
        float pulse = 1.0f + 0.06f * Mth.sin(time * 0.45f);
        Matrix4f pose = poseStack.last().pose();
        Vector3f center = new Vector3f(0.0f, orb.getBbHeight() / 2.0f, 0.0f);
        Vec3 orbPos = orb.getPosition(partialTicks);
        // Canalizando: acima da cabeça dela como ela está neste quadro (segue a cabeça liso)
        if (orb.isCharging() && orb.getOwner() instanceof Player owner) {
            Vec3 head = SunOrbEntity.aboveHead(owner.getEyePosition(partialTicks), radius).subtract(orbPos);
            center.set((float) head.x, (float) head.y, (float) head.z);
        }
        Vec3 cameraPos = this.entityRenderDispatcher.camera.getPosition();
        Vector3f eye = new Vector3f((float) (cameraPos.x - orbPos.x), (float) (cameraPos.y - orbPos.y),
                (float) (cameraPos.z - orbPos.z));

        // O miolo branco
        poseStack.pushPose();
        poseStack.translate(center.x, 0.0f, center.z);
        SoapBubbleRenderer.drawSphere(buffer.getBuffer(SoapBubbleRenderer.bubbleType()), poseStack.last().pose(), radius,
                center.y, time, 0.0f, CORE_ALPHA);
        poseStack.popPose();

        VertexConsumer glow = buffer.getBuffer(DarkSlayerRender.glowType());
        DarkSlayerRender.sphere(pose, glow, center, radius * 1.18f * pulse, 10, 18, SkybornFx.WHITE, 0.5f);
        DarkSlayerRender.sphere(pose, glow, center, radius * 1.5f * pulse, 10, 18, SkybornFx.WARM, 0.22f);
        DarkSlayerRender.sphere(pose, glow, center, radius * 2.0f * pulse, 10, 18, SkybornFx.GOLD, 0.09f);

        if (orb.isCharging()) {
            pillar(pose, glow, center, eye, radius, time);
            gather(pose, glow, center, eye, radius, time, orb.getId());
        } else {
            trail(pose, glow, orb.trail, orbPos, eye, radius);
        }
        super.render(orb, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    // O feixe de luz descendo do céu até o sol
    private static void pillar(Matrix4f pose, VertexConsumer glow, Vector3f center, Vector3f eye, float radius, float time) {
        float flicker = 0.85f + 0.15f * Mth.sin(time * 0.9f);
        Vector3f top = new Vector3f(center).add(0.0f, PILLAR_HEIGHT, 0.0f);
        Vector3f bottom = new Vector3f(center).add(0.0f, radius * 0.5f, 0.0f);
        DarkSlayerRender.ribbon(pose, glow, bottom, top, eye, 1.6f, 1.0f, SkybornFx.GOLD, 0.3f * flicker,
                SkybornFx.GOLD, 0.0f);
        DarkSlayerRender.ribbon(pose, glow, bottom, top, eye, 0.45f, 0.3f, SkybornFx.WHITE, 0.85f * flicker,
                SkybornFx.WARM, 0.0f);
    }

    // Fios de luz dourada vindo de longe e entrando no sol, cada um num ponto do ciclo
    private static void gather(Matrix4f pose, VertexConsumer glow, Vector3f center, Vector3f eye, float radius, float time,
                               int seed) {
        for (int i = 0; i < GATHER_STREAKS; i++) {
            float shifted = time + i * GATHER_CYCLE / GATHER_STREAKS;
            int cycle = (int) (shifted / GATHER_CYCLE);
            float t = (shifted % GATHER_CYCLE) / GATHER_CYCLE;
            RandomSource random = RandomSource.create(seed * 7919L + i * 104729L + cycle * 15485863L);
            Vector3f dir = new Vector3f((float) random.nextGaussian(), (float) random.nextGaussian(),
                    (float) random.nextGaussian()).normalize();
            float travel = t * t;
            float head = Mth.lerp(travel, radius + GATHER_DISTANCE, radius * 0.9f);
            float tail = Math.min(radius + GATHER_DISTANCE, head + 1.8f);
            Vector3f a = new Vector3f(dir).mul(tail).add(center);
            Vector3f b = new Vector3f(dir).mul(head).add(center);
            float alpha = Mth.sin(t * Mth.PI) * 0.9f;
            DarkSlayerRender.ribbon(pose, glow, a, b, eye, 0.02f, 0.14f, SkybornFx.GOLD, 0.0f, SkybornFx.WARM, alpha);
        }
    }

    // O rastro de luz atrás dele no voo (as posições ficam no próprio sol, só no cliente)
    private static void trail(Matrix4f pose, VertexConsumer glow, List<Vec3> trail, Vec3 orbPos, Vector3f eye, float radius) {
        int count = trail.size();
        for (int i = 0; i + 1 < count; i++) {
            Vec3 a = trail.get(i).subtract(orbPos);
            Vec3 b = trail.get(i + 1).subtract(orbPos);
            float near = 1.0f - (float) i / count;
            float far = 1.0f - (float) (i + 1) / count;
            DarkSlayerRender.ribbon(pose, glow, new Vector3f((float) a.x, (float) a.y, (float) a.z),
                    new Vector3f((float) b.x, (float) b.y, (float) b.z), eye, radius * 1.6f * near, radius * 1.6f * far,
                    SkybornFx.WARM, 0.55f * near, SkybornFx.GOLD, 0.55f * far);
        }
    }

    @Override
    public boolean shouldRender(SunOrbEntity orb, Frustum frustum, double x, double y, double z) {
        return true;
    }

    @Override
    public ResourceLocation getTextureLocation(SunOrbEntity orb) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
