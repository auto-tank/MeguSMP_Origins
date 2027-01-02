package com.drigohhh.megusmporigins.inkling.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.inkling.InkBallEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

// A bola de tinta dos bichos dos Soldados de Tinta (InkBallEntity): uma gota redonda sempre virada para quem olha
public class InkBallRenderer extends EntityRenderer<InkBallEntity> {
    private static final ResourceLocation TEXTURE = MeguSMPOrigins.id("textures/entity/inkling/ink_ball.png");

    public InkBallRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(InkBallEntity ball, float yaw, float partialTick, PoseStack poseStack, MultiBufferSource buffer, int light) {
        poseStack.pushPose();
        poseStack.translate(0.0, ball.getBbHeight() / 2.0, 0.0);
        poseStack.mulPose(this.entityRenderDispatcher.cameraOrientation());
        poseStack.scale(ball.size(), ball.size(), ball.size());
        PoseStack.Pose pose = poseStack.last();
        VertexConsumer vertices = buffer.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        vertex(pose, vertices, -0.5f, -0.5f, 0.0f, 1.0f, light);
        vertex(pose, vertices, 0.5f, -0.5f, 1.0f, 1.0f, light);
        vertex(pose, vertices, 0.5f, 0.5f, 1.0f, 0.0f, light);
        vertex(pose, vertices, -0.5f, 0.5f, 0.0f, 0.0f, light);
        poseStack.popPose();
        super.render(ball, yaw, partialTick, poseStack, buffer, light);
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer vertices, float x, float y, float u, float v, int light) {
        vertices.addVertex(pose, x, y, 0.0f).setColor(255, 255, 255, 255).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose, 0.0f, 1.0f, 0.0f);
    }

    @Override
    public ResourceLocation getTextureLocation(InkBallEntity ball) {
        return TEXTURE;
    }
}
