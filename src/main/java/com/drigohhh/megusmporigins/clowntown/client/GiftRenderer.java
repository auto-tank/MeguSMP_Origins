package com.drigohhh.megusmporigins.clowntown.client;

import com.drigohhh.megusmporigins.entity.clowntown.GiftVisual;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

// Desenha os presentes do Delusion's Gift com o modelo e a textura natalina do próprio baú do Minecraft (as mesmas
// peças do ChestRenderer vanilla), 10% menores: o grande como baú duplo (as metades direita e esquerda lado a lado) e os
// pequenos como baú simples. A frente (o fecho) fica para onde a entidade olha; a tampa abre como a do baú e o grande
// sacode antes de explodir.
public class GiftRenderer<T extends Entity & GiftVisual> extends EntityRenderer<T> {
    private static final float SCALE = 0.9f;
    private static final float SHAKE_ROLL = 7.0f;
    private static final float SHAKE_PITCH = 3.5f;

    private final ModelPart lid;
    private final ModelPart lock;
    private final ModelPart bottom;
    private final ModelPart leftLid;
    private final ModelPart leftLock;
    private final ModelPart leftBottom;
    private final ModelPart rightLid;
    private final ModelPart rightLock;
    private final ModelPart rightBottom;

    public GiftRenderer(EntityRendererProvider.Context context, float shadowRadius) {
        super(context);
        this.shadowRadius = shadowRadius;
        ModelPart single = context.bakeLayer(ModelLayers.CHEST);
        this.bottom = single.getChild("bottom");
        this.lid = single.getChild("lid");
        this.lock = single.getChild("lock");
        ModelPart left = context.bakeLayer(ModelLayers.DOUBLE_CHEST_LEFT);
        this.leftBottom = left.getChild("bottom");
        this.leftLid = left.getChild("lid");
        this.leftLock = left.getChild("lock");
        ModelPart right = context.bakeLayer(ModelLayers.DOUBLE_CHEST_RIGHT);
        this.rightBottom = right.getChild("bottom");
        this.rightLid = right.getChild("lid");
        this.rightLock = right.getChild("lock");
    }

    @Override
    public void render(T gift, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource buffer,
                       int packedLight) {
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partialTicks, gift.yRotO, gift.getYRot())));
        float shake = gift.shake(partialTicks);
        if (shake > 0.0f) {
            float time = gift.tickCount + partialTicks;
            poseStack.mulPose(Axis.ZP.rotationDegrees(Mth.sin(time * 2.2f) * SHAKE_ROLL * shake));
            poseStack.mulPose(Axis.XP.rotationDegrees(Mth.cos(time * 1.7f) * SHAKE_PITCH * shake));
        }
        poseStack.scale(SCALE, SCALE, SCALE);
        // A mesma curva da tampa do baú vanilla
        float open = 1.0f - gift.lidOpenness(partialTicks);
        open = 1.0f - open * open * open;
        if (gift.isDouble()) {
            // Metade direita a oeste e esquerda a leste, como um baú duplo virado para o sul
            poseStack.translate(-1.0f, 0.0f, -0.5f);
            VertexConsumer right = Sheets.CHEST_XMAS_LOCATION_RIGHT.buffer(buffer, RenderType::entityCutout);
            renderParts(poseStack, right, rightLid, rightLock, rightBottom, open, packedLight);
            poseStack.translate(1.0f, 0.0f, 0.0f);
            VertexConsumer left = Sheets.CHEST_XMAS_LOCATION_LEFT.buffer(buffer, RenderType::entityCutout);
            renderParts(poseStack, left, leftLid, leftLock, leftBottom, open, packedLight);
        } else {
            poseStack.translate(-0.5f, 0.0f, -0.5f);
            VertexConsumer single = Sheets.CHEST_XMAS_LOCATION.buffer(buffer, RenderType::entityCutout);
            renderParts(poseStack, single, lid, lock, bottom, open, packedLight);
        }
        poseStack.popPose();
        super.render(gift, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    private static void renderParts(PoseStack poseStack, VertexConsumer consumer, ModelPart lidPart, ModelPart lockPart,
                                    ModelPart bottomPart, float open, int packedLight) {
        lidPart.xRot = -(open * (float) (Math.PI / 2));
        lockPart.xRot = lidPart.xRot;
        lidPart.render(poseStack, consumer, packedLight, OverlayTexture.NO_OVERLAY);
        lockPart.render(poseStack, consumer, packedLight, OverlayTexture.NO_OVERLAY);
        bottomPart.render(poseStack, consumer, packedLight, OverlayTexture.NO_OVERLAY);
    }

    @Override
    public ResourceLocation getTextureLocation(T gift) {
        return Sheets.CHEST_SHEET;
    }
}
