package com.drigohhh.megusmporigins.fragmentodragao.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.fragmentodragao.PurpleFireballEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

// A ponta da bola de fogo do Hálito Púrpura Flamejante: a fire charge com o fogo trocado por roxo, sempre virada para a
// câmera e acesa (como a bola de fogo do dragão do vanilla), no meio da caixa da bola. O rastro de partículas vem atrás
// (PurpleFireballEntity.trail).
public class PurpleFireballRenderer extends EntityRenderer<PurpleFireballEntity> {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID,
            "textures/entity/fragmento_do_dragao/purple_fire_charge.png");
    private static final RenderType RENDER_TYPE = RenderType.entityCutoutNoCull(TEXTURE);
    // O lado do desenho, em blocos (a caixa da bola tem 0,5)
    private static final float SIZE = 0.6f;

    public PurpleFireballRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected int getBlockLightLevel(PurpleFireballEntity entity, BlockPos pos) {
        return 15;
    }

    @Override
    public void render(PurpleFireballEntity entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        poseStack.pushPose();
        poseStack.translate(0.0f, entity.getBbHeight() / 2.0f, 0.0f);
        poseStack.mulPose(this.entityRenderDispatcher.cameraOrientation());
        poseStack.scale(SIZE, SIZE, SIZE);
        PoseStack.Pose pose = poseStack.last();
        VertexConsumer consumer = buffer.getBuffer(RENDER_TYPE);
        vertex(consumer, pose, packedLight, -0.5f, -0.5f, 0.0f, 1.0f);
        vertex(consumer, pose, packedLight, 0.5f, -0.5f, 1.0f, 1.0f);
        vertex(consumer, pose, packedLight, 0.5f, 0.5f, 1.0f, 0.0f);
        vertex(consumer, pose, packedLight, -0.5f, 0.5f, 0.0f, 0.0f);
        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    private static void vertex(VertexConsumer consumer, PoseStack.Pose pose, int light, float x, float y, float u, float v) {
        consumer.addVertex(pose, x, y, 0.0f)
                .setColor(-1)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(pose, 0.0f, 1.0f, 0.0f);
    }

    @Override
    public ResourceLocation getTextureLocation(PurpleFireballEntity entity) {
        return TEXTURE;
    }
}
