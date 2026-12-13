package com.drigohhh.drismp.skyborn.client;

import com.drigohhh.drismp.entity.skyborn.SkyLanceEntity;
import com.drigohhh.drismp.registry.elderdragon.ElderDragonRegistry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

// A lança branca da Skyborn. Por enquanto com o modelo do item do Ignidraco (vai ter um modelo próprio depois: ao trocar,
// só o item do modelo, modelItem, e o SCALE mudam), desenhado inteiro com a textura branca lisa do vanilla (misc/white.png) e sempre aceso:
// fica toda branca, sem precisar de textura nova. A ponta segue a direção do voo, como a Ignidraco arremessada; presa no
// alvo, a lança fica atravessada no torso, com o meio do modelo no meio do corpo dele.
public class SkyLanceRenderer extends EntityRenderer<SkyLanceEntity> {
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    private static final RenderType RENDER_TYPE = RenderType.entityCutoutNoCull(WHITE);
    private static final float SCALE = 2.0f;

    private ItemStack modelItem;

    public SkyLanceRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0f;
    }

    @Override
    public void render(SkyLanceEntity lance, float entityYaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        if (this.modelItem == null) {
            this.modelItem = new ItemStack(ElderDragonRegistry.IGNIDRACO.get());
        }
        BakedModel model = Minecraft.getInstance().getItemRenderer().getModel(this.modelItem, lance.level(), null, 0);
        poseStack.pushPose();
        // O meio do modelo no meio da caixa da lança (presa, ela fica no meio do corpo do alvo)
        poseStack.translate(0.0, lance.getBbHeight() / 2.0, 0.0);
        poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTicks, lance.yRotO, lance.getYRot()) - 90.0f));
        poseStack.mulPose(Axis.ZP.rotationDegrees(Mth.lerp(partialTicks, lance.xRotO, lance.getXRot())));
        // O modelo fica em pé, com a ponta para cima: -90° a deixa apontada para a frente
        poseStack.mulPose(Axis.ZP.rotationDegrees(-90.0f));
        poseStack.scale(SCALE, SCALE, SCALE);
        poseStack.translate(-0.5, -0.5, -0.5);
        VertexConsumer consumer = buffer.getBuffer(RENDER_TYPE);
        PoseStack.Pose pose = poseStack.last();
        RandomSource random = RandomSource.create(42L);
        for (Direction direction : Direction.values()) {
            random.setSeed(42L);
            for (BakedQuad quad : model.getQuads(null, direction, random)) {
                consumer.putBulkData(pose, quad, 1.0f, 1.0f, 1.0f, 1.0f, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            }
        }
        random.setSeed(42L);
        for (BakedQuad quad : model.getQuads(null, null, random)) {
            consumer.putBulkData(pose, quad, 1.0f, 1.0f, 1.0f, 1.0f, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        }
        poseStack.popPose();
        super.render(lance, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(SkyLanceEntity lance) {
        return WHITE;
    }
}
