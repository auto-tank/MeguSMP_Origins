package com.drigohhh.megusmporigins.fragmentado.client;

import com.drigohhh.megusmporigins.fragmentado.Arayashiki;
import com.drigohhh.megusmporigins.registry.fragmentado.FragmentadoRegistry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;

import javax.annotation.Nullable;

// A Arayashiki no lado esquerdo da cintura do Fragmentado Evoluído (como a Yamato e a Espada da Inveja), para todo mundo
// ver: o cabo para a frente e para cima, a bainha para trás e para baixo. Aparece num corpo tomado pela Errante e também
// na forma espectral (aí sempre na bainha, translúcida junto com ele, ver SpectralFormClient).
// - guardada (no espaço exclusivo): a katana inteira na bainha;
// - desembainhada (a lâmina na mão): só a bainha vazia (o modelo arayashiki_scabbard, pelo custom_model_data 1);
// - selada na mão: nada (ela inteira está na mão).
// Os modelos são verticais (o cabo embaixo), então aqui eles só são deitados, como em EnvySwordHipLayer.
public class ArayashikiHipLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final float HIP_X = 0.34f;
    private static final float HIP_Y = 0.62f;
    private static final float HIP_Z = 0.0f;
    // A inclinação na boca da bainha, em graus: a curva já leva a ponta mais para baixo, sem encostar no chão
    private static final float TILT = 14.0f;
    private static final float SCALE = 0.8f;
    // A cintura passa pela bainha logo depois da tsuba, na amarração vermelha (o modelo vai de y -11 a 28)
    private static final float GRIP_SHIFT = 0.42f;

    private final ItemRenderer itemRenderer;
    @Nullable
    private ItemStack sealed;
    @Nullable
    private ItemStack scabbard;

    public ArayashikiHipLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent,
                              ItemRenderer itemRenderer) {
        super(parent);
        this.itemRenderer = itemRenderer;
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, AbstractClientPlayer player,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw,
                       float headPitch) {
        if (player.isInvisible() || player.isSpectator() || !Arayashiki.isEvolved(player)) {
            return;
        }
        ItemStack shown;
        if (!Arayashiki.isDrawn(player)) {
            shown = sealedStack(player);
        } else if (Arayashiki.isUnsheathed(player)) {
            shown = scabbardStack();
        } else {
            return;
        }
        poseStack.pushPose();
        getParentModel().body.translateAndRotate(poseStack);
        poseStack.translate(HIP_X, HIP_Y, HIP_Z);
        poseStack.mulPose(Axis.XP.rotationDegrees(90.0f - TILT));
        poseStack.mulPose(Axis.YP.rotationDegrees(90.0f));
        poseStack.scale(SCALE, SCALE, SCALE);
        poseStack.translate(0.0f, GRIP_SHIFT, 0.0f);
        itemRenderer.renderStatic(shown, ItemDisplayContext.NONE, packedLight, OverlayTexture.NO_OVERLAY, poseStack,
                buffer, player.level(), player.getId());
        poseStack.popPose();
    }

    // A do próprio jogador vem do servidor (com os encantamentos); a dos outros é a padrão
    private ItemStack sealedStack(AbstractClientPlayer player) {
        if (player == Minecraft.getInstance().player) {
            ItemStack own = ArayashikiClient.blade();
            if (own != null) {
                return own;
            }
        }
        if (sealed == null) {
            sealed = new ItemStack(FragmentadoRegistry.ARAYASHIKI.get());
        }
        return sealed;
    }

    private ItemStack scabbardStack() {
        if (scabbard == null) {
            scabbard = new ItemStack(FragmentadoRegistry.ARAYASHIKI.get());
            scabbard.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(1));
        }
        return scabbard;
    }
}
