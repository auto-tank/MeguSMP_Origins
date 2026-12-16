package com.drigohhh.megusmporigins.clowntown.client;

import com.drigohhh.megusmporigins.entity.clowntown.SoapBubbleEntity;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.joml.Matrix4f;

// A bolha de sabão do Delusion's Gift: uma esfera 3D translúcida em volta de quem está preso, desenhada no código (sem
// textura: quads só de cor). As cores correm pela superfície como o furta-cor de uma bolha de sabão, e ela pulsa de leve.
// As bolhinhas estourando em volta saem do próprio SoapBubbleEntity.
public class SoapBubbleRenderer extends EntityRenderer<SoapBubbleEntity> {
    // Como o RenderType.debugQuads (o do piche da Partícula de Deus, TarClient), mas sem gravar a profundidade. Gravando,
    // a esfera escondia tudo o que fosse desenhado depois dela atrás da superfície, a começar por quem está preso dentro:
    // as entidades são desenhadas na ordem da lista do mundo, então quando o preso vinha depois da bolha (de vez em quando,
    // por exemplo se ele entrou no alcance de visão depois de a bolha existir) ele sumia.
    private static final RenderType BUBBLE = RenderType.create("megusmp_origins_soap_bubble", DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS, 1536, false, true,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false));

    private static final int RINGS = 14;
    private static final int SEGMENTS = 24;
    private static final int ALPHA = 70;
    private static final float SATURATION = 0.45f;
    private static final float HUE_SPEED = 0.006f;
    private static final float WOBBLE = 0.03f;

    public SoapBubbleRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0f;
    }

    @Override
    public void render(SoapBubbleEntity bubble, float entityYaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        Entity trapped = bubble.trapped();
        if (trapped == null) {
            return;
        }
        float radius = (float) SoapBubbleEntity.radiusFor(trapped);
        float centerY = trapped.getBbHeight() / 2;
        float time = bubble.tickCount + partialTicks;
        drawSphere(buffer.getBuffer(BUBBLE), poseStack.last().pose(), radius, centerY, time, SATURATION, ALPHA);
        super.render(bubble, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    // A esfera pulsante (também a da bolha branca do Ultimato e a do sol da Skyborn, com saturação 0): saturation é o
    // quanto do furta-cor aparece (0 = branca) e alpha, a opacidade. Usar com bubbleType().
    public static void drawSphere(VertexConsumer consumer, Matrix4f pose, float radius, float centerY, float time,
                                  float saturation, int alpha) {
        for (int ring = 0; ring < RINGS; ring++) {
            for (int segment = 0; segment < SEGMENTS; segment++) {
                vertex(consumer, pose, ring, segment, radius, centerY, time, saturation, alpha);
                vertex(consumer, pose, ring + 1, segment, radius, centerY, time, saturation, alpha);
                vertex(consumer, pose, ring + 1, segment + 1, radius, centerY, time, saturation, alpha);
                vertex(consumer, pose, ring, segment + 1, radius, centerY, time, saturation, alpha);
            }
        }
    }

    public static RenderType bubbleType() {
        return BUBBLE;
    }

    // Um ponto da esfera: ring vai de um polo ao outro, segment dá a volta
    private static void vertex(VertexConsumer consumer, Matrix4f pose, int ring, int segment, float radius,
                               float centerY, float time, float saturation, int alpha) {
        float theta = (float) Math.PI * ring / RINGS;
        float phi = (float) (Math.PI * 2) * segment / SEGMENTS;
        float pulse = radius * (1.0f + WOBBLE * Mth.sin(time * 0.25f + theta * 3.0f + phi * 2.0f));
        float sin = Mth.sin(theta);
        float x = pulse * sin * Mth.cos(phi);
        float y = pulse * Mth.cos(theta);
        float z = pulse * sin * Mth.sin(phi);
        float hue = (phi / (float) (Math.PI * 2) + theta / (float) Math.PI * 0.6f + time * HUE_SPEED) % 1.0f;
        int rgb = Mth.hsvToRgb(hue, saturation, 1.0f);
        consumer.addVertex(pose, x, centerY + y, z)
                .setColor((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, alpha);
    }

    @Override
    public ResourceLocation getTextureLocation(SoapBubbleEntity bubble) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
