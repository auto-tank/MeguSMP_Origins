package com.drigohhh.megusmporigins.monarca.client;

import com.drigohhh.megusmporigins.monarca.Mimicry;
import com.drigohhh.megusmporigins.registry.monarca.MonarcaRegistry;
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
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

// A Mimicry nas costas de quem está na forma do Spectral Mist com ela guardada no espaço exclusivo (como a Ignidraco):
// na diagonal, com o cabo acima do ombro direito e a lâmina para baixo, por fora do casaco. O modelo é vertical (o cabo
// embaixo), então aqui ele só é inclinado e encostado nas costas.
public class MimicryBackLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final float BACK_Y = 0.55f;
    private static final float BACK_Z = 0.38f;
    private static final float TILT = 32.0f;
    private static final float SCALE = 0.85f;

    private final ItemRenderer itemRenderer;
    @Nullable
    private ItemStack blade;

    public MimicryBackLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent,
                            ItemRenderer itemRenderer) {
        super(parent);
        this.itemRenderer = itemRenderer;
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, AbstractClientPlayer player,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw,
                       float headPitch) {
        if (!SpectralArmorClient.showsArmor(player) || Mimicry.isDrawn(player)) {
            return;
        }
        poseStack.pushPose();
        getParentModel().body.translateAndRotate(poseStack);
        poseStack.translate(0.0f, BACK_Y, BACK_Z);
        // O corpo tem y para baixo: sem virar, o cabo (embaixo no modelo) já fica para cima
        poseStack.mulPose(Axis.ZP.rotationDegrees(TILT));
        poseStack.scale(SCALE, SCALE, SCALE);
        itemRenderer.renderStatic(stack(player), ItemDisplayContext.NONE, packedLight, OverlayTexture.NO_OVERLAY, poseStack,
                buffer, player.level(), player.getId());
        poseStack.popPose();
    }

    // A do próprio jogador vem do servidor (com os encantamentos); a dos outros é a padrão
    private ItemStack stack(AbstractClientPlayer player) {
        if (player == Minecraft.getInstance().player && MimicryClient.blade() != null) {
            return MimicryClient.blade();
        }
        if (blade == null) {
            blade = new ItemStack(MonarcaRegistry.MIMICRY.get());
        }
        return blade;
    }
}
