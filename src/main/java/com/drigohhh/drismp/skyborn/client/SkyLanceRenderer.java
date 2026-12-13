package com.drigohhh.drismp.skyborn.client;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.entity.skyborn.SkyLanceEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

// A lança branca da Skyborn: o modelo da partisana (models/item/sky_lance.json, convertido do
// phantomguard_partisan.bbmodel; não tem item, é carregado avulso, ver SkybornClient.registerModels), desenhado inteiro
// com a textura branca lisa do vanilla (misc/white.png) e sempre aceso: fica toda branca. A ponta segue a direção do voo,
// como a Ignidraco arremessada; presa no alvo, a lança fica atravessada no torso, com o meio do modelo no meio do corpo dele.
public class SkyLanceRenderer extends EntityRenderer<SkyLanceEntity> {
    public static final ModelResourceLocation MODEL = ModelResourceLocation.standalone(
            ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "item/sky_lance"));
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    private static final RenderType RENDER_TYPE = RenderType.entityCutoutNoCull(WHITE);
    // O comprimento do modelo é de 20,75 pixels (a ponta para cima): nessa escala, uns 2 blocos
    private static final float SCALE = 1.6f;
    // O meio do modelo, em pixels (do bbmodel): fica no meio da caixa da lança
    private static final float CENTER_X = 8.0f;
    private static final float CENTER_Y = 9.375f;
    private static final float CENTER_Z = 8.0f;

    public SkyLanceRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0f;
    }

    @Override
    public void render(SkyLanceEntity lance, float entityYaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        BakedModel model = Minecraft.getInstance().getModelManager().getModel(MODEL);
        poseStack.pushPose();
        poseStack.translate(0.0, lance.getBbHeight() / 2.0, 0.0);
        poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(partialTicks, lance.yRotO, lance.getYRot()) - 90.0f));
        poseStack.mulPose(Axis.ZP.rotationDegrees(Mth.lerp(partialTicks, lance.xRotO, lance.getXRot())));
        // O modelo fica em pé, com a ponta para cima: -90° a deixa apontada para a frente
        poseStack.mulPose(Axis.ZP.rotationDegrees(-90.0f));
        poseStack.scale(SCALE, SCALE, SCALE);
        poseStack.translate(-CENTER_X / 16.0f, -CENTER_Y / 16.0f, -CENTER_Z / 16.0f);
        VertexConsumer consumer = buffer.getBuffer(RENDER_TYPE);
        PoseStack.Pose pose = poseStack.last();
        RandomSource random = RandomSource.create(42L);
        for (Direction direction : Direction.values()) {
            random.setSeed(42L);
            for (BakedQuad quad : model.getQuads(null, direction, random)) {
                consumer.putBulkData(pose, quad, 1.0f, 1.0f, 1.0f, 1.0f, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            }
        }
        random.setSeed(42L);
        for (BakedQuad quad : model.getQuads(null, null, random)) {
            consumer.putBulkData(pose, quad, 1.0f, 1.0f, 1.0f, 1.0f, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        }
        poseStack.popPose();
        super.render(lance, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(SkyLanceEntity lance) {
        return WHITE;
    }
}
