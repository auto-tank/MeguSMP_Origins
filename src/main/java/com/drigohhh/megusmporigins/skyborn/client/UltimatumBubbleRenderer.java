package com.drigohhh.megusmporigins.skyborn.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.clowntown.client.SoapBubbleRenderer;
import com.drigohhh.megusmporigins.entity.clowntown.SoapBubbleEntity;
import com.drigohhh.megusmporigins.entity.skyborn.UltimatumBubbleEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

// A bolha do Ultimato: a mesma esfera da bolha de sabão do Clown Town, do mesmo tamanho em volta do preso, só que branca,
// com dois anéis de runas douradas (textura entity/skyborn/runes, uma faixa de 8 runas) girando em volta dela, um em cada
// sentido, somados à luz (RenderType.eyes: brilham no escuro).
public class UltimatumBubbleRenderer extends EntityRenderer<UltimatumBubbleEntity> {
    private static final ResourceLocation RUNES = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID,
            "textures/entity/skyborn/runes.png");
    private static final int ALPHA = 95;
    private static final int RING_SEGMENTS = 32;
    // Quantas vezes a faixa de 8 runas se repete em volta do anel
    private static final float RING_REPEAT = 3.0f;
    private static final float RING_HEIGHT = 0.45f;
    private static final float RING_SPEED = 0.04f;

    public UltimatumBubbleRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0f;
    }

    @Override
    public void render(UltimatumBubbleEntity bubble, float entityYaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        Entity trapped = bubble.trapped();
        if (trapped == null) {
            return;
        }
        float radius = (float) SoapBubbleEntity.radiusFor(trapped);
        float centerY = trapped.getBbHeight() / 2.0f;
        float time = bubble.tickCount + partialTicks;
        SoapBubbleRenderer.drawSphere(buffer.getBuffer(SoapBubbleRenderer.bubbleType()), poseStack.last().pose(),
                radius, centerY, time, 0.0f, ALPHA);
        VertexConsumer runes = buffer.getBuffer(RenderType.eyes(RUNES));
        PoseStack.Pose pose = poseStack.last();
        ring(pose, runes, radius, centerY + radius * 0.35f, time * RING_SPEED);
        ring(pose, runes, radius, centerY - radius * 0.35f, -time * RING_SPEED * 1.3f);
        super.render(bubble, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    // Um anel de runas na altura y (a 35% do raio acima ou abaixo do meio da esfera, colado por fora dela), girando pelo
    // ângulo spin
    private static void ring(PoseStack.Pose pose, VertexConsumer consumer, float sphereRadius, float y, float spin) {
        float lift = sphereRadius * 0.35f;
        float ringRadius = Mth.sqrt(sphereRadius * sphereRadius - lift * lift) + 0.15f;
        for (int i = 0; i < RING_SEGMENTS; i++) {
            float a0 = Mth.TWO_PI * i / RING_SEGMENTS + spin;
            float a1 = Mth.TWO_PI * (i + 1) / RING_SEGMENTS + spin;
            float u0 = RING_REPEAT * i / RING_SEGMENTS;
            float u1 = RING_REPEAT * (i + 1) / RING_SEGMENTS;
            float x0 = Mth.cos(a0) * ringRadius;
            float z0 = Mth.sin(a0) * ringRadius;
            float x1 = Mth.cos(a1) * ringRadius;
            float z1 = Mth.sin(a1) * ringRadius;
            float bottom = y - RING_HEIGHT / 2;
            float top = y + RING_HEIGHT / 2;
            // As duas faces (vista de dentro e de fora)
            vertex(consumer, pose, x0, bottom, z0, u0, 1.0f, x0, z0);
            vertex(consumer, pose, x1, bottom, z1, u1, 1.0f, x1, z1);
            vertex(consumer, pose, x1, top, z1, u1, 0.0f, x1, z1);
            vertex(consumer, pose, x0, top, z0, u0, 0.0f, x0, z0);
            vertex(consumer, pose, x0, top, z0, u0, 0.0f, -x0, -z0);
            vertex(consumer, pose, x1, top, z1, u1, 0.0f, -x1, -z1);
            vertex(consumer, pose, x1, bottom, z1, u1, 1.0f, -x1, -z1);
            vertex(consumer, pose, x0, bottom, z0, u0, 1.0f, -x0, -z0);
        }
    }

    private static void vertex(VertexConsumer consumer, PoseStack.Pose pose, float x, float y, float z, float u, float v,
                               float nx, float nz) {
        consumer.addVertex(pose, x, y, z)
                .setColor(255, 214, 120, 255)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, nx, 0.0f, nz);
    }

    @Override
    public ResourceLocation getTextureLocation(UltimatumBubbleEntity bubble) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
