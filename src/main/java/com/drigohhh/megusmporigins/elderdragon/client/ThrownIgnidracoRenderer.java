package com.drigohhh.megusmporigins.elderdragon.client;

import com.drigohhh.megusmporigins.entity.elderdragon.ThrownIgnidracoEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;

// Desenha a Ignidraco arremessada com o modelo do próprio item: a ponta segue a direção do voo, sem girar (é uma lança);
// cravada, fica presa pela ponta no ponto do impacto, como o tridente
public class ThrownIgnidracoRenderer extends EntityRenderer<ThrownIgnidracoEntity> {
    private static final float SCALE = 2.0f;
    // Do centro do modelo até a ponta, em pixels do modelo (o topo de models/item/ignidraco.json é 15,75; menos 8): ao
    // trocar o modelo, conferir aqui
    private static final double TIP_HEIGHT = 7.75;
    // Quanto da ponta entra no bloco ou no alvo, em pixels do modelo
    private static final double TIP_DEPTH = 1.5;

    private final ItemRenderer itemRenderer;

    public ThrownIgnidracoRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.itemRenderer = context.getItemRenderer();
    }

    @Override
    public void render(ThrownIgnidracoEntity spear, float entityYaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTicks, spear.yRotO, spear.getYRot()) - 90.0f));
        poseStack.mulPose(Axis.ZP.rotationDegrees(Mth.lerp(partialTicks, spear.xRotO, spear.getXRot())));
        // O modelo fica em pé, com a ponta para cima: -90° a deixa apontada para a frente
        poseStack.mulPose(Axis.ZP.rotationDegrees(-90.0f));
        poseStack.scale(SCALE, SCALE, SCALE);
        if (spear.isStuck() && (spear.isNoPhysics() || spear.isStuckInBlock())) {
            poseStack.translate(0.0, -(TIP_HEIGHT - TIP_DEPTH) / 16.0, 0.0);
        }
        itemRenderer.renderStatic(spear.displayStack(), ItemDisplayContext.NONE, packedLight, OverlayTexture.NO_OVERLAY,
                poseStack, buffer, spear.level(), spear.getId());
        poseStack.popPose();
        super.render(spear, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(ThrownIgnidracoEntity spear) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
