package com.drigohhh.megusmporigins.minhoca.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.minhoca.CosmicWorm;
import com.drigohhh.megusmporigins.minhoca.WormForm;
import com.drigohhh.megusmporigins.registry.minhoca.MinhocaRegistry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

// A cauda da Minhoca Cósmica: dois gomos e a ponta de escorpião, e mais um gomo por estágio (5 níveis de XP, ver
// WormStage), até dez. Desenhada em todo jogador com a marca da origem, com a textura da forma dele, como mais uma camada
// no desenho do jogador (sem mixin).
// Os gomos são as mesmas duas peças (alternadas), cada um menor que o anterior e dobrado sobre ele: de pé, a cauda sai das
// costas e se ergue como a de um escorpião; deitado (nadando, se rastejando, escavando), ela segue o corpo.
public class WormTailLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final int FIRST_SEGMENTS = 2;
    private static final float PIXEL = 1.0f / 16.0f;
    // O comprimento de um gomo (um pouco menos que o desenho, para não abrir fresta ao dobrar)
    private static final float STEP = 4.2f;
    private static final float ROOT_SIZE = 0.95f;
    private static final float TIP_SIZE = 0.5f;

    private final ModelPart ring;
    private final ModelPart plate;
    private final ModelPart sting;

    public WormTailLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
        ModelPart root = createLayer().bakeRoot();
        this.ring = root.getChild("ring");
        this.plate = root.getChild("plate");
        this.sting = root.getChild("sting");
    }

    // Em pixels, com a peça crescendo para +z (para trás do jogador)
    private static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("ring", CubeListBuilder.create().texOffs(0, 0).addBox(-3.0f, -3.0f, 0.0f, 6.0f, 6.0f, 5.0f),
                PartPose.ZERO);
        // Um gomo sim, um não: a placa nas costas e os espinhos dos lados
        root.addOrReplaceChild("plate", CubeListBuilder.create().texOffs(0, 11).addBox(-3.0f, -3.0f, 0.0f, 6.0f, 6.0f, 5.0f)
                .texOffs(22, 0).addBox(-1.5f, -4.4f, 1.0f, 3.0f, 1.5f, 3.0f)
                .texOffs(22, 5).addBox(-4.4f, -0.8f, 1.5f, 1.5f, 1.6f, 2.0f)
                .texOffs(22, 5).addBox(2.9f, -0.8f, 1.5f, 1.5f, 1.6f, 2.0f), PartPose.ZERO);
        // O ferrão: o bulbo e as duas partes da agulha, curvada para a frente
        PartDefinition sting = root.addOrReplaceChild("sting", CubeListBuilder.create().texOffs(0, 22)
                .addBox(-2.5f, -2.5f, 0.0f, 5.0f, 5.0f, 5.0f), PartPose.ZERO);
        PartDefinition needle = sting.addOrReplaceChild("needle", CubeListBuilder.create().texOffs(20, 22)
                .addBox(-1.0f, -1.0f, 0.0f, 2.0f, 2.0f, 4.0f), PartPose.offsetAndRotation(0.0f, -0.6f, 4.4f, 0.55f, 0.0f, 0.0f));
        needle.addOrReplaceChild("point", CubeListBuilder.create().texOffs(32, 22)
                .addBox(-0.5f, -0.5f, 0.0f, 1.0f, 1.0f, 3.0f), PartPose.offsetAndRotation(0.0f, 0.0f, 3.6f, 0.5f, 0.0f, 0.0f));
        return LayerDefinition.create(mesh, 64, 32);
    }

    private static ResourceLocation texture(String name) {
        return MeguSMPOrigins.id("textures/entity/minhoca_cosmica/" + name + ".png");
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, AbstractClientPlayer player,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
                       float netHeadYaw, float headPitch) {
        if (!CosmicWorm.isWorm(player) || player.isInvisible()) {
            return;
        }
        WormForm form = CosmicWorm.form(player);
        boolean cold = form == WormForm.INFERNAL && CosmicWorm.power(player) < 1;
        String name = "tail_" + form.id + (cold ? "_fria" : "");
        int overlay = LivingEntityRenderer.getOverlayCoords(player, 0.0f);
        // Cada VertexConsumer é preenchido antes de pedir o próximo (pedir outro fecha o anterior)
        draw(poseStack, buffer.getBuffer(RenderType.entityCutoutNoCull(texture(name))), player, limbSwing, limbSwingAmount,
                partialTick, ageInTicks, packedLight, overlay);
        draw(poseStack, buffer.getBuffer(RenderType.eyes(texture(name + "_glow"))), player, limbSwing, limbSwingAmount,
                partialTick, ageInTicks, LightTexture.FULL_BRIGHT, overlay);
    }

    private void draw(PoseStack poseStack, VertexConsumer consumer, AbstractClientPlayer player, float limbSwing,
                      float limbSwingAmount, float partialTick, float age, int light, int overlay) {
        int segments = FIRST_SEGMENTS + (int) player.getAttributeValue(MinhocaRegistry.WORM_TAIL);
        // 1 = deitado
        float lying = player.getSwimAmount(partialTick);
        float pace = Math.min(1.0f, limbSwingAmount);
        // De pé: desce um pouco das costas e se dobra para cima até a ponta olhar para a frente, mais aberta quanto maior.
        // Deitado: reta ao longo das pernas, com a ponta só um pouco erguida
        float root = Mth.lerp(lying, -0.55f - 0.25f * pace, -Mth.HALF_PI + 0.12f);
        float curl = Mth.lerp(lying, 1.7f + 0.11f * segments, 0.5f) / segments;
        poseStack.pushPose();
        getParentModel().body.translateAndRotate(poseStack);
        poseStack.translate(0.0f, 10.5f * PIXEL, 1.0f * PIXEL);
        if (getParentModel().crouching) {
            root -= 0.45f;
        }
        poseStack.mulPose(Axis.XP.rotation(root));
        for (int i = 0; i < segments; i++) {
            float along = (float) i / segments;
            float size = Mth.lerp(along, ROOT_SIZE, TIP_SIZE);
            float sway = Mth.sin(age * 0.08f - i * 0.55f) * (0.02f + 0.03f * along)
                    + Mth.sin(limbSwing * 0.6662f - i * 0.5f) * 0.1f * pace * (lying > 0.5f ? 1.6f : 1.0f);
            if (i > 0) {
                poseStack.mulPose(Axis.XP.rotation(curl * (0.6f + 0.8f * along) + Mth.sin(age * 0.06f - i * 0.4f) * 0.015f));
            }
            poseStack.mulPose(Axis.YP.rotation(sway));
            part(poseStack, consumer, i % 2 == 0 ? this.ring : this.plate, size, light, overlay);
            poseStack.translate(0.0f, 0.0f, STEP * (0.6f + 0.4f * size) * PIXEL);
        }
        poseStack.mulPose(Axis.XP.rotation(Mth.lerp(lying, 0.3f, 0.15f)));
        part(poseStack, consumer, this.sting, TIP_SIZE + 0.12f, light, overlay);
        poseStack.popPose();
    }

    private static void part(PoseStack poseStack, VertexConsumer consumer, ModelPart part, float size, int light, int overlay) {
        poseStack.pushPose();
        poseStack.scale(size, size, 0.6f + 0.4f * size);
        part.render(poseStack, consumer, light, overlay);
        poseStack.popPose();
    }
}
