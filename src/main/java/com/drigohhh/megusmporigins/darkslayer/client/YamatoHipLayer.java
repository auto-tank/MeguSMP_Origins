package com.drigohhh.megusmporigins.darkslayer.client;

import com.drigohhh.megusmporigins.darkslayer.DarkSlayer;
import com.drigohhh.megusmporigins.darkslayer.Yamato;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

// A Yamato na bainha, presa no lado esquerdo da cintura do Dark Slayer (para todo mundo ver): o cabo para a frente e
// para cima, a bainha para trás e para baixo, como uma katana de verdade. Some quando ela sai da bainha (aí ela está
// na mão).
public class YamatoHipLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    // O lado esquerdo da cintura, no espaço do corpo (x para a esquerda, y para baixo, z para trás), por fora da armadura
    private static final float HIP_X = 0.33f;
    private static final float HIP_Y = 0.6f;
    private static final float HIP_Z = -0.04f;
    // A inclinação da bainha (para trás e para baixo)
    private static final float TILT = 25.0f;
    private static final float SCALE = 1.0f;
    // A bainha passa pela cintura perto da tsuba: o item (centrado) anda para trás ao longo dela
    private static final float GRIP_SHIFT = 0.22f;

    private final ItemRenderer itemRenderer;
    @Nullable
    private ItemStack sheathed;

    public YamatoHipLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent,
                          ItemRenderer itemRenderer) {
        super(parent);
        this.itemRenderer = itemRenderer;
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, AbstractClientPlayer player,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw,
                       float headPitch) {
        if (player.isInvisible() || player.isSpectator() || !DarkSlayer.isDarkSlayer(player) || Yamato.isDrawn(player)) {
            return;
        }
        if (sheathed == null) {
            sheathed = Yamato.createYamato(true);
        }
        poseStack.pushPose();
        getParentModel().body.translateAndRotate(poseStack);
        poseStack.translate(HIP_X, HIP_Y, HIP_Z);
        // O desenho do item é uma diagonal (cabo embaixo à esquerda, ponta em cima à direita): ela vira o eixo
        // frente-trás do corpo, com a lateral da bainha para fora, e desce para trás
        poseStack.mulPose(Axis.XP.rotationDegrees(-TILT));
        poseStack.mulPose(Axis.YP.rotationDegrees(-90.0f));
        poseStack.mulPose(Axis.ZP.rotationDegrees(-45.0f));
        poseStack.scale(SCALE, SCALE, SCALE);
        poseStack.translate(GRIP_SHIFT, GRIP_SHIFT, 0.0f);
        itemRenderer.renderStatic(sheathed, ItemDisplayContext.NONE, packedLight, OverlayTexture.NO_OVERLAY, poseStack,
                buffer, player.level(), player.getId());
        poseStack.popPose();
    }
}
