package com.drigohhh.megusmporigins.superiorum.client;

import com.drigohhh.megusmporigins.superiorum.EnvySword;
import com.drigohhh.megusmporigins.superiorum.SuperiorUm;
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

// A Espada da Inveja na bainha rosa, presa no lado esquerdo da cintura do Superior Um (para todo mundo ver): o cabo para
// a frente e para cima, a bainha para trás e para baixo, como uma katana de verdade. Some quando ela sai da bainha (aí ela
// está na mão). O modelo da bainha é vertical (o cabo embaixo, a ponta da bainha em cima, ver envy_sword_sheathed), então
// aqui ele só é deitado: o eixo dele vira o eixo frente-trás do corpo, com a lateral da bainha para fora.
public class EnvySwordHipLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    // O lado esquerdo da cintura, no espaço do corpo (x para a esquerda, y para baixo, z para trás), por fora da armadura
    private static final float HIP_X = 0.34f;
    private static final float HIP_Y = 0.62f;
    private static final float HIP_Z = 0.0f;
    // A inclinação da bainha (para trás e para baixo, em graus abaixo da horizontal)
    private static final float TILT = 25.0f;
    private static final float SCALE = 1.25f;
    // A cintura passa pela bainha logo depois da tsuba: o modelo (centrado) anda ao longo do próprio eixo
    private static final float GRIP_SHIFT = 0.2f;

    private final ItemRenderer itemRenderer;
    @Nullable
    private ItemStack sheathed;

    public EnvySwordHipLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent,
                             ItemRenderer itemRenderer) {
        super(parent);
        this.itemRenderer = itemRenderer;
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, AbstractClientPlayer player,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw,
                       float headPitch) {
        if (player.isInvisible() || player.isSpectator() || !SuperiorUm.isSuperiorUm(player) || EnvySword.isDrawn(player)) {
            return;
        }
        if (sheathed == null) {
            sheathed = EnvySword.createSword(true);
        }
        poseStack.pushPose();
        getParentModel().body.translateAndRotate(poseStack);
        poseStack.translate(HIP_X, HIP_Y, HIP_Z);
        // O eixo do modelo (para cima) vira "para trás e para baixo"; a face dele, para fora do corpo
        poseStack.mulPose(Axis.XP.rotationDegrees(90.0f - TILT));
        poseStack.mulPose(Axis.YP.rotationDegrees(90.0f));
        poseStack.scale(SCALE, SCALE, SCALE);
        poseStack.translate(0.0f, GRIP_SHIFT, 0.0f);
        itemRenderer.renderStatic(sheathed, ItemDisplayContext.NONE, packedLight, OverlayTexture.NO_OVERLAY, poseStack,
                buffer, player.level(), player.getId());
        poseStack.popPose();
    }
}
