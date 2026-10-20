package com.drigohhh.drismp.pinoquio.client;

import com.drigohhh.drismp.entity.pinoquio.DroppedHeartEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

// Desenha o Órgão P caído como um item no chão (sobe e desce e gira como no ItemEntityRenderer vanilla), tremendo
// como um relógio que ainda está dando corda
public class DroppedHeartRenderer extends EntityRenderer<DroppedHeartEntity> {
    private static final float SHAKE = 0.015f;

    private final ItemRenderer itemRenderer;

    public DroppedHeartRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.itemRenderer = context.getItemRenderer();
        this.shadowRadius = 0.15f;
        this.shadowStrength = 0.75f;
    }

    @Override
    public void render(DroppedHeartEntity heart, float entityYaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        ItemStack stack = heart.getItem();
        if (!stack.isEmpty()) {
            poseStack.pushPose();
            float age = heart.tickCount + partialTicks;
            BakedModel model = itemRenderer.getModel(stack, heart.level(), null, heart.getId());
            float bob = Mth.sin(age / 10.0f + heart.bobOffset) * 0.1f + 0.1f;
            float groundScale = model.getTransforms().getTransform(ItemDisplayContext.GROUND).scale.y();
            poseStack.translate(Mth.sin(age * 9.7f) * SHAKE, bob + 0.25f * groundScale, Mth.cos(age * 11.3f) * SHAKE);
            poseStack.mulPose(Axis.YP.rotation(age / 20.0f + heart.bobOffset));
            itemRenderer.render(stack, ItemDisplayContext.GROUND, false, poseStack, buffer, packedLight,
                    OverlayTexture.NO_OVERLAY, model);
            poseStack.popPose();
        }
        super.render(heart, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(DroppedHeartEntity heart) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
