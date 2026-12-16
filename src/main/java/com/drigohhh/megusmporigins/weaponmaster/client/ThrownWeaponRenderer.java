package com.drigohhh.megusmporigins.weaponmaster.client;

import com.drigohhh.megusmporigins.entity.weaponmaster.ThrownWeaponEntity;
import com.drigohhh.megusmporigins.weaponmaster.Arsenal;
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

// Desenha a arma do Non-ending Arsenal arremessada com o modelo do próprio item: a ponta segue a direção do voo, como
// uma flecha, e ela gira no ar até acertar algo; presa, fica cravada pela ponta
public class ThrownWeaponRenderer extends EntityRenderer<ThrownWeaponEntity> {
    private static final float SCALE = 1.25f;
    private static final float SPIN_DEGREES_PER_TICK = 40.0f;
    // Quanto da ponta entra no bloco ou no alvo, em pixels do modelo
    private static final double TIP_DEPTH = 3.0;

    private final ItemRenderer itemRenderer;

    public ThrownWeaponRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.itemRenderer = context.getItemRenderer();
    }

    @Override
    public void render(ThrownWeaponEntity weapon, float entityYaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTicks, weapon.yRotO, weapon.getYRot()) - 90.0f));
        poseStack.mulPose(Axis.ZP.rotationDegrees(Mth.lerp(partialTicks, weapon.xRotO, weapon.getXRot())));
        // Os modelos das armas ficam em pé, com a ponta para cima: -90° a deixa apontada para a frente. Sem transformação
        // de exibição (a do modo FIXED, a das molduras, deita a arma)
        boolean stuck = weapon.isStuckInTarget() || weapon.isStuckInBlock();
        float spin = stuck || weapon.getDeltaMovement().lengthSqr() < 0.01
                ? 0.0f : (weapon.tickCount + partialTicks) * SPIN_DEGREES_PER_TICK;
        poseStack.mulPose(Axis.ZP.rotationDegrees(-90.0f - spin));
        poseStack.scale(SCALE, SCALE, SCALE);
        if (stuck) {
            // Presa num bloco ou num alvo, como o tridente: a ponta no ponto do impacto, entrando um pouco
            poseStack.translate(0.0, -(tipHeight(weapon.weapon()) - TIP_DEPTH) / 16.0, 0.0);
        }
        itemRenderer.renderStatic(weapon.displayStack(), ItemDisplayContext.NONE, packedLight, OverlayTexture.NO_OVERLAY,
                poseStack, buffer, weapon.level(), weapon.getId());
        poseStack.popPose();
        super.render(weapon, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    // Do centro do modelo até a ponta, em pixels do modelo (o ponto mais alto de cada .json em models/item, menos 8):
    // ao trocar um modelo, conferir aqui
    private static double tipHeight(Arsenal weapon) {
        return switch (weapon) {
            case VIPERIDAE -> 10.5;
            case OBSCURA -> 9.875;
            case IGNA -> 8.375;
            case ARASHI -> 8.5;
            case NEREID -> 8.0;
        };
    }

    @Override
    public ResourceLocation getTextureLocation(ThrownWeaponEntity weapon) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
