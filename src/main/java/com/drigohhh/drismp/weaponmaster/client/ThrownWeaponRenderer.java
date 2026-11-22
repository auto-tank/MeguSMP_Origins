package com.drigohhh.drismp.weaponmaster.client;

import com.drigohhh.drismp.entity.weaponmaster.ThrownWeaponEntity;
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
// uma flecha, e ela gira no ar até acertar algo
public class ThrownWeaponRenderer extends EntityRenderer<ThrownWeaponEntity> {
    private static final float SCALE = 1.25f;
    private static final float SPIN_DEGREES_PER_TICK = 40.0f;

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
        // O desenho do item tem a ponta na diagonal: -45° a deixa apontada para a frente. Sem transformação de exibição:
        // a do modo FIXED (a das molduras) gira o modelo 180° e desalinhava a ponta
        float spin = weapon.isStuckInTarget() || weapon.getDeltaMovement().lengthSqr() < 0.01
                ? 0.0f : (weapon.tickCount + partialTicks) * SPIN_DEGREES_PER_TICK;
        poseStack.mulPose(Axis.ZP.rotationDegrees(-45.0f - spin));
        poseStack.scale(SCALE, SCALE, SCALE);
        itemRenderer.renderStatic(weapon.displayStack(), ItemDisplayContext.NONE, packedLight, OverlayTexture.NO_OVERLAY,
                poseStack, buffer, weapon.level(), weapon.getId());
        poseStack.popPose();
        super.render(weapon, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(ThrownWeaponEntity weapon) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
