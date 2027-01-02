package com.drigohhh.megusmporigins.inkling.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.inkling.InkFusion;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

// Os Brincos de Tinta em quem está fundido e manda no corpo (InkFusion): um de cada lado da cabeça, balançando com o passo.
// O outro está dentro da sombra dele e não é desenhado.
public class InkEarringsLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final ResourceLocation TEXTURE = MeguSMPOrigins.id("textures/entity/inkling/earring.png");
    private static final float EAR_X = 4.4f / 16.0f;
    private static final float EAR_Y = -3.0f / 16.0f;
    private static final float WIDTH = 2.6f / 16.0f;
    private static final float LENGTH = 5.2f / 16.0f;

    public InkEarringsLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int light, AbstractClientPlayer player, float limbSwing,
                       float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        if (player.isInvisible() || player.isSpectator() || !InkFusion.isHost(player)) {
            return;
        }
        VertexConsumer vertices = buffer.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        for (int side = -1; side <= 1; side += 2) {
            poseStack.pushPose();
            getParentModel().head.translateAndRotate(poseStack);
            poseStack.translate(side * EAR_X, EAR_Y, 0.0f);
            // Pendurado: desce reto mesmo com a cabeça inclinada, e balança ao andar
            poseStack.mulPose(Axis.XP.rotationDegrees(-headPitch + 20.0f * limbSwingAmount * Mth.sin(limbSwing * 0.66f)
                    + 3.0f * Mth.sin(ageInTicks * 0.09f + side)));
            poseStack.mulPose(Axis.ZP.rotationDegrees(-side * 8.0f));
            // Duas faces cruzadas: dá para ver de frente e de lado
            face(poseStack.last(), vertices, light, true);
            face(poseStack.last(), vertices, light, false);
            poseStack.popPose();
        }
    }

    private static void face(PoseStack.Pose pose, VertexConsumer vertices, int light, boolean sideways) {
        float half = WIDTH / 2.0f;
        vertex(pose, vertices, -half, 0.0f, 0.0f, 0.0f, light, sideways);
        vertex(pose, vertices, -half, LENGTH, 0.0f, 1.0f, light, sideways);
        vertex(pose, vertices, half, LENGTH, 1.0f, 1.0f, light, sideways);
        vertex(pose, vertices, half, 0.0f, 1.0f, 0.0f, light, sideways);
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer vertices, float across, float y, float u, float v, int light,
                               boolean sideways) {
        vertices.addVertex(pose, sideways ? 0.0f : across, y, sideways ? across : 0.0f).setColor(255, 255, 255, 255).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0.0f, -1.0f, 0.0f);
    }
}
