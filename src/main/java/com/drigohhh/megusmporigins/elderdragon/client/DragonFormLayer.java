package com.drigohhh.megusmporigins.elderdragon.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.elderdragon.ElderDragonRegistry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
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

// A forma dracônica da Burning Requiem: cauda (5 segmentos com placas nas costas e a ponta em brasa), dois chifres para
// trás e escamas na camada de fora da skin (antebraços, canelas, laterais do tronco, coluna e queixo). Desenhada em todo
// jogador com o atributo megusmp_origins:dragon_form (sincronizado, então todos os clientes veem), como uma camada a mais no
// desenho do jogador (EntityRenderersEvent.AddLayers), sem mixin. As rachaduras de lava brilham no escuro (segunda
// passada com RenderType.eyes, como os olhos da aranha). A armadura cobre as escamas; a cauda e os chifres ficam por fora.
public class DragonFormLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final ResourceLocation PARTS = texture("dragon_parts");
    private static final ResourceLocation PARTS_GLOW = texture("dragon_parts_glow");
    private static final ResourceLocation SCALES = texture("dragon_scales");
    private static final ResourceLocation SCALES_GLOW = texture("dragon_scales_glow");

    private static final int SEGMENTS = 5;
    private static final float[] WIDTH = {4.0f, 3.4f, 2.8f, 2.2f, 1.6f};
    private static final float[] LENGTH = {6.0f, 5.0f, 5.0f, 4.0f, 4.0f};
    private static final int[] TEX_V = {0, 12, 22, 31, 39};
    // Inclinação de cada segmento sobre o anterior: a raiz desce das costas e o resto vai se erguendo, até a ponta
    // quase rente ao chão
    private static final float[] BASE_X = {-0.75f, 0.15f, 0.15f, 0.2f, 0.25f};
    private static final float CROUCH_LIFT = 0.45f;

    private final ModelPart[] tail = new ModelPart[SEGMENTS];
    private final ModelPart rightHorn;
    private final ModelPart leftHorn;

    public DragonFormLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
        ModelPart root = createLayer().bakeRoot();
        ModelPart part = root.getChild("tail0");
        tail[0] = part;
        for (int i = 1; i < SEGMENTS; i++) {
            part = part.getChild("tail" + i);
            tail[i] = part;
        }
        this.rightHorn = root.getChild("right_horn");
        this.leftHorn = root.getChild("left_horn");
    }

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "textures/entity/elder_dragon/" + name + ".png");
    }

    // Em pixels do modelo do jogador: o tronco vai de y 0 (ombros) a 12 (cintura), e +z é para trás
    private static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition parent = root;
        for (int i = 0; i < SEGMENTS; i++) {
            float w = WIDTH[i];
            float len = LENGTH[i];
            CubeListBuilder cubes = CubeListBuilder.create()
                    .texOffs(0, TEX_V[i]).addBox(-w / 2, -w / 2, 0.0f, w, w, len)
                    // Placa nas costas do segmento
                    .texOffs(24, 0).addBox(-0.4f, -w / 2 - 1.6f, len * 0.25f, 0.8f, 2.0f, len * 0.5f);
            if (i == SEGMENTS - 1) {
                // Ponta em brasa, achatada como a ponta das asas da Ignidraco
                cubes.texOffs(0, 46).addBox(-2.5f, -0.4f, len - 0.5f, 5.0f, 0.8f, 3.0f)
                        .texOffs(0, 51).addBox(-1.5f, -0.4f, len + 2.5f, 3.0f, 0.8f, 2.0f);
            }
            // Cada segmento sai do fim do anterior, um pouco por dentro para não abrir fresta ao dobrar
            PartPose pose = i == 0 ? PartPose.offset(0.0f, 10.5f, 1.2f) : PartPose.offset(0.0f, 0.0f, LENGTH[i - 1] - 0.4f);
            parent = parent.addOrReplaceChild("tail" + i, cubes, pose);
        }

        // Chifres: saem do alto da cabeça, para trás e para cima, e a ponta se curva mais para trás
        CubeListBuilder hornBase = CubeListBuilder.create().texOffs(32, 0).addBox(-1.0f, -1.0f, 0.0f, 2.0f, 2.0f, 3.2f);
        CubeListBuilder hornTip = CubeListBuilder.create().texOffs(32, 6).addBox(-0.6f, -0.6f, 0.0f, 1.2f, 1.2f, 3.4f);
        PartDefinition right = root.addOrReplaceChild("right_horn", hornBase,
                PartPose.offsetAndRotation(-2.6f, -7.0f, 0.5f, 0.6f, -0.35f, 0.0f));
        right.addOrReplaceChild("tip", hornTip, PartPose.offsetAndRotation(0.0f, 0.0f, 2.8f, -0.45f, 0.0f, 0.0f));
        PartDefinition left = root.addOrReplaceChild("left_horn", hornBase,
                PartPose.offsetAndRotation(2.6f, -7.0f, 0.5f, 0.6f, 0.35f, 0.0f));
        left.addOrReplaceChild("tip", hornTip, PartPose.offsetAndRotation(0.0f, 0.0f, 2.8f, -0.45f, 0.0f, 0.0f));
        return LayerDefinition.create(mesh, 64, 64);
    }

    public static boolean isDragon(AbstractClientPlayer player) {
        return player.getAttributes().hasAttribute(ElderDragonRegistry.DRAGON_FORM)
                && player.getAttributeValue(ElderDragonRegistry.DRAGON_FORM) >= 1;
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, AbstractClientPlayer player,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
                       float netHeadYaw, float headPitch) {
        if (!isDragon(player) || player.isInvisible() || player.isSpectator()) {
            return;
        }
        PlayerModel<AbstractClientPlayer> model = getParentModel();
        animateTail(model, ageInTicks, limbSwing, limbSwingAmount);
        int overlay = LivingEntityRenderer.getOverlayCoords(player, 0.0f);

        // Cada VertexConsumer é preenchido antes de pedir o próximo (pedir outro fecha o anterior)
        renderParts(poseStack, buffer.getBuffer(RenderType.entityCutoutNoCull(PARTS)), model, packedLight, overlay);
        renderScales(poseStack, buffer.getBuffer(RenderType.entityCutoutNoCull(SCALES)), model, packedLight, overlay);
        renderParts(poseStack, buffer.getBuffer(RenderType.eyes(PARTS_GLOW)), model, LightTexture.FULL_BRIGHT, overlay);
        renderScales(poseStack, buffer.getBuffer(RenderType.eyes(SCALES_GLOW)), model, LightTexture.FULL_BRIGHT, overlay);
    }

    // A cauda balança devagar parada e acompanha o passo ao andar; agachado, a raiz desce para não apontar para cima
    private void animateTail(PlayerModel<AbstractClientPlayer> model, float age, float limbSwing, float limbSwingAmount) {
        for (int i = 0; i < SEGMENTS; i++) {
            float phase = i * 0.6f;
            float idle = Mth.sin(age * 0.09f - phase) * (0.05f + 0.025f * i);
            float walk = Mth.sin(limbSwing * 0.6662f - phase) * 0.12f * limbSwingAmount;
            tail[i].yRot = idle + walk;
            tail[i].xRot = BASE_X[i] + Mth.sin(age * 0.07f - i * 0.5f) * 0.03f;
        }
        if (model.crouching) {
            tail[0].xRot -= CROUCH_LIFT;
        }
    }

    private void renderParts(PoseStack poseStack, VertexConsumer consumer, PlayerModel<AbstractClientPlayer> model,
                             int light, int overlay) {
        poseStack.pushPose();
        model.body.translateAndRotate(poseStack);
        tail[0].render(poseStack, consumer, light, overlay);
        poseStack.popPose();
        poseStack.pushPose();
        model.head.translateAndRotate(poseStack);
        rightHorn.render(poseStack, consumer, light, overlay);
        leftHorn.render(poseStack, consumer, light, overlay);
        poseStack.popPose();
    }

    // As escamas usam as mesmas peças da camada de fora da skin (já na pose deste quadro), com a textura de escamas no
    // lugar da skin. Elas aparecem mesmo com essas camadas desligadas nas opções de skin do jogador.
    private static void renderScales(PoseStack poseStack, VertexConsumer consumer, PlayerModel<AbstractClientPlayer> model,
                                     int light, int overlay) {
        ModelPart[] parts = {model.hat, model.jacket, model.leftSleeve, model.rightSleeve, model.leftPants, model.rightPants};
        for (ModelPart part : parts) {
            boolean visible = part.visible;
            part.visible = true;
            part.render(poseStack, consumer, light, overlay);
            part.visible = visible;
        }
    }
}
