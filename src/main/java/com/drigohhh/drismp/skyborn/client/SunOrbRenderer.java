package com.drigohhh.drismp.skyborn.client;

import com.drigohhh.drismp.clowntown.client.SoapBubbleRenderer;
import com.drigohhh.drismp.entity.skyborn.SunOrbEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

// O sol do Segundo Sol: a esfera da bolha de sabão do Clown Town (SoapBubbleRenderer.drawSphere) toda branca, quase
// opaca, com um halo mais fraco em volta; o tamanho vem do próprio sol (cresce durante a canalização). As chamas brancas
// em volta saem do SunOrbEntity.
public class SunOrbRenderer extends EntityRenderer<SunOrbEntity> {
    private static final int CORE_ALPHA = 235;
    private static final int HALO_ALPHA = 70;
    private static final float HALO_SCALE = 1.25f;

    public SunOrbRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0f;
    }

    @Override
    public void render(SunOrbEntity orb, float entityYaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        float radius = orb.radius();
        float centerY = orb.getBbHeight() / 2.0f;
        float time = orb.tickCount + partialTicks;
        Matrix4f pose = poseStack.last().pose();
        VertexConsumer consumer = buffer.getBuffer(SoapBubbleRenderer.bubbleType());
        SoapBubbleRenderer.drawSphere(consumer, pose, radius, centerY, time, 0.0f, CORE_ALPHA);
        SoapBubbleRenderer.drawSphere(consumer, pose, radius * HALO_SCALE, centerY, time, 0.0f, HALO_ALPHA);
        super.render(orb, entityYaw, partialTicks, poseStack, buffer, packedLight);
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
