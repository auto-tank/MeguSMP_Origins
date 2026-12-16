package com.drigohhh.megusmporigins.client;

import com.drigohhh.megusmporigins.entity.DroppedItemEntity;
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

// Desenha um DroppedItemEntity como um item no chão (sobe e desce e gira como no ItemEntityRenderer vanilla); com shake,
// também treme
public class DroppedItemRenderer<T extends DroppedItemEntity> extends EntityRenderer<T> {
    private final ItemRenderer itemRenderer;
    private final float shake;

    public DroppedItemRenderer(EntityRendererProvider.Context context) {
        this(context, 0.0f);
    }

    protected DroppedItemRenderer(EntityRendererProvider.Context context, float shake) {
        super(context);
        this.itemRenderer = context.getItemRenderer();
        this.shake = shake;
        this.shadowRadius = 0.15f;
        this.shadowStrength = 0.75f;
    }

    @Override
    public void render(T dropped, float entityYaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        ItemStack stack = dropped.getItem();
        if (!stack.isEmpty()) {
            poseStack.pushPose();
            float age = dropped.tickCount + partialTicks;
            BakedModel model = itemRenderer.getModel(stack, dropped.level(), null, dropped.getId());
            float bob = Mth.sin(age / 10.0f + dropped.bobOffset) * 0.1f + 0.1f;
            float groundScale = model.getTransforms().getTransform(ItemDisplayContext.GROUND).scale.y();
            poseStack.translate(Mth.sin(age * 9.7f) * shake, bob + 0.25f * groundScale, Mth.cos(age * 11.3f) * shake);
            poseStack.mulPose(Axis.YP.rotation(age / 20.0f + dropped.bobOffset));
            itemRenderer.render(stack, ItemDisplayContext.GROUND, false, poseStack, buffer, packedLight,
                    OverlayTexture.NO_OVERLAY, model);
            poseStack.popPose();
        }
        super.render(dropped, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(T dropped) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
