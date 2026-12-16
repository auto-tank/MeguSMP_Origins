package com.drigohhh.megusmporigins.skyborn.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.skyborn.SkybornRegistry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.ElytraModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;

// As asas da Skyborn brilhando em dourado enquanto ela usa uma skill (o atributo megusmp_origins:wings_glow, Skyborn.setGlow): as
// mesmas asas brancas (a elytra do Pássaro Divino) desenhadas de novo por cima, somadas à luz (RenderType.eyes, como os
// olhos da aranha), tingidas de dourado e pulsando. Na mesma posição da elytra vanilla (ElytraLayer).
public class WingsGlowLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final ResourceLocation WINGS = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID,
            "textures/entity/white_elytra.png");
    private final ElytraModel<AbstractClientPlayer> elytraModel;

    public WingsGlowLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent,
                          EntityModelSet models) {
        super(parent);
        this.elytraModel = new ElytraModel<>(models.bakeLayer(ModelLayers.ELYTRA));
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, AbstractClientPlayer player,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw,
                       float headPitch) {
        if (player.getAttributeValue(SkybornRegistry.WINGS_GLOW) <= 0 || player.isInvisible()) {
            return;
        }
        float pulse = 0.75f + 0.25f * Mth.sin(ageInTicks * 0.3f);
        int color = FastColor.ARGB32.color(255, Math.round(255 * pulse), Math.round(200 * pulse), Math.round(90 * pulse));
        poseStack.pushPose();
        poseStack.translate(0.0f, 0.0f, 0.125f);
        this.getParentModel().copyPropertiesTo(this.elytraModel);
        this.elytraModel.setupAnim(player, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch);
        VertexConsumer consumer = buffer.getBuffer(RenderType.eyes(WINGS));
        this.elytraModel.renderToBuffer(poseStack, consumer, packedLight, OverlayTexture.NO_OVERLAY, color);
        poseStack.popPose();
    }
}
