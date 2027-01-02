package com.drigohhh.megusmporigins.monarca.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

// O modelo da armadura do Spectral Mist, nos moldes da imagem que o jogador mandou, em azul: a máscara de pétalas de aço
// com um olho só, a coroa de lâminas, o cabelo em chamas, as ombreiras com espinhos, o ventre aberto com o núcleo em
// crescente e o casaco rasgado. Veste o corpo inteiro: a skin e a armadura de verdade somem por baixo
// (SpectralArmorClient). As seis peças acompanham as do modelo do jogador; o cabelo, o casaco e as placas da cintura
// balançam com o passo. Os cubos foram gerados junto com a textura (128x128 no modelo, 4x isso no arquivo): para mudar
// um, a textura precisa mudar junto.
final class SpectralArmorModel {
    private static final int HAIR_LOCKS = 3;
    private static final int COAT_TAILS = 3;

    private final ModelPart head;
    private final ModelPart body;
    private final ModelPart rightArm;
    private final ModelPart leftArm;
    private final ModelPart rightLeg;
    private final ModelPart leftLeg;
    // Cada mecha do cabelo em 3 partes e cada pano do casaco em 2, da raiz para a ponta
    private final ModelPart[][] hair = new ModelPart[HAIR_LOCKS][3];
    private final ModelPart[][] coat = new ModelPart[COAT_TAILS][2];
    private final ModelPart rightCoat;
    private final ModelPart leftCoat;
    private final ModelPart rightTasset;
    private final ModelPart leftTasset;

    SpectralArmorModel() {
        ModelPart root = createLayer().bakeRoot();
        this.head = root.getChild("head");
        this.body = root.getChild("body");
        this.rightArm = root.getChild("right_arm");
        this.leftArm = root.getChild("left_arm");
        this.rightLeg = root.getChild("right_leg");
        this.leftLeg = root.getChild("left_leg");
        for (int i = 0; i < HAIR_LOCKS; i++) {
            this.hair[i][0] = this.head.getChild("hair" + i);
            this.hair[i][1] = this.hair[i][0].getChild("hair" + i + "_1");
            this.hair[i][2] = this.hair[i][1].getChild("hair" + i + "_2");
        }
        for (int i = 0; i < COAT_TAILS; i++) {
            this.coat[i][0] = this.body.getChild("coat" + i);
            this.coat[i][1] = this.coat[i][0].getChild("coat" + i + "_1");
        }
        this.rightCoat = this.body.getChild("right_coat");
        this.leftCoat = this.body.getChild("left_coat");
        this.rightTasset = this.body.getChild("right_tasset");
        this.leftTasset = this.body.getChild("left_tasset");
    }

    // Na pose do modelo do jogador neste quadro. moving: de 0 (parado) a 1 (correndo)
    void pose(PlayerModel<?> model, float age, float moving) {
        this.head.copyFrom(model.head);
        this.body.copyFrom(model.body);
        this.rightArm.copyFrom(model.rightArm);
        this.leftArm.copyFrom(model.leftArm);
        this.rightLeg.copyFrom(model.rightLeg);
        this.leftLeg.copyFrom(model.leftLeg);

        // O cabelo pende sozinho: olhar para cima ou para baixo não o leva junto inteiro
        float hang = -model.head.xRot * 0.7f;
        for (int i = 0; i < HAIR_LOCKS; i++) {
            ModelPart[] lock = this.hair[i];
            sway(lock[0], hang + 0.25f * moving + 0.05f * Mth.sin(age * 0.09f + i * 1.9f));
            sway(lock[1], 0.15f * moving + 0.08f * Mth.sin(age * 0.11f + i * 1.9f - 0.8f));
            sway(lock[2], 0.1f * moving + 0.13f * Mth.sin(age * 0.13f + i * 1.9f - 1.6f));
            lock[2].zRot = lock[2].getInitialPose().zRot + 0.08f * Mth.sin(age * 0.1f + i * 2.3f);
        }
        // O casaco sai da frente da perna que vai para trás e as placas, da que vai para a frente; agachado, o tronco
        // inclina para a frente e eles continuam pendendo para baixo
        float back = Math.max(0.0f, Math.max(model.rightLeg.xRot, model.leftLeg.xRot));
        float front = Math.min(0.0f, Math.min(model.rightLeg.xRot, model.leftLeg.xRot));
        float upright = model.crouching ? -model.body.xRot : 0.0f;
        for (int i = 0; i < COAT_TAILS; i++) {
            sway(this.coat[i][0], upright + back * 0.55f + 0.3f * moving + 0.03f * Mth.sin(age * 0.07f + i * 1.3f));
            sway(this.coat[i][1], 0.25f * moving + 0.06f * Mth.sin(age * 0.09f + i * 1.3f - 0.7f));
        }
        sway(this.rightCoat, upright + model.rightLeg.xRot * 0.5f);
        sway(this.leftCoat, upright + model.leftLeg.xRot * 0.5f);
        sway(this.rightTasset, upright + front * 0.6f);
        sway(this.leftTasset, upright + front * 0.6f);
    }

    private static void sway(ModelPart part, float amount) {
        part.xRot = part.getInitialPose().xRot + amount;
    }

    void render(PoseStack poseStack, VertexConsumer consumer, int light, int overlay, int color) {
        for (ModelPart part : new ModelPart[]{this.head, this.body, this.rightArm, this.leftArm, this.rightLeg, this.leftLeg}) {
            part.render(poseStack, consumer, light, overlay, color);
        }
    }

    // O braço na mão vazia em primeira pessoa, no lugar do braço do jogador (a pose do PlayerRenderer.renderHand)
    void renderHand(PoseStack poseStack, VertexConsumer consumer, boolean right, int light, int overlay, int color) {
        ModelPart arm = right ? this.rightArm : this.leftArm;
        arm.resetPose();
        arm.zRot = right ? 0.1f : -0.1f;
        arm.render(poseStack, consumer, light, overlay, color);
    }

    private static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-4.0f, -8.0f, -3.3f, 8.0f, 8.0f, 7.3f, new CubeDeformation(0.4f))
                .texOffs(109, 77).addBox(-2.2f, -1.4f, -4.6f, 4.4f, 2.0f, 2.4f)
                .texOffs(0, 32).addBox(-4.9f, -4.6f, -2.4f, 9.8f, 4.4f, 4.6f),
                PartPose.offset(0.0f, 0.0f, 0.0f));
        head.addOrReplaceChild("crown0", CubeListBuilder.create()
                .texOffs(16, 17).addBox(-2.3f, -10.4f, -0.25f, 4.6f, 9.8f, 0.5f),
                PartPose.offsetAndRotation(0.0f, -4.4f, -4.3f, -0.2f, 0.0f, -0.332f));
        head.addOrReplaceChild("crown1", CubeListBuilder.create()
                .texOffs(27, 17).addBox(-2.3f, -10.4f, -0.25f, 4.6f, 9.8f, 0.5f),
                PartPose.offsetAndRotation(0.0f, -4.4f, -4.3f, -0.2f, 0.0f, 0.332f));
        head.addOrReplaceChild("crown2", CubeListBuilder.create()
                .texOffs(29, 32).addBox(-2.3f, -8.6f, -0.25f, 4.6f, 8.0f, 0.5f),
                PartPose.offsetAndRotation(0.0f, -4.4f, -4.3f, -0.2f, 0.0f, -0.96f));
        head.addOrReplaceChild("crown3", CubeListBuilder.create()
                .texOffs(40, 32).addBox(-2.3f, -8.6f, -0.25f, 4.6f, 8.0f, 0.5f),
                PartPose.offsetAndRotation(0.0f, -4.4f, -4.3f, -0.2f, 0.0f, 0.96f));
        head.addOrReplaceChild("crown4", CubeListBuilder.create()
                .texOffs(54, 61).addBox(-2.3f, -6.9f, -0.25f, 4.6f, 6.3f, 0.5f),
                PartPose.offsetAndRotation(0.0f, -4.4f, -4.3f, -0.2f, 0.0f, -1.658f));
        head.addOrReplaceChild("crown5", CubeListBuilder.create()
                .texOffs(65, 61).addBox(-2.3f, -6.9f, -0.25f, 4.6f, 6.3f, 0.5f),
                PartPose.offsetAndRotation(0.0f, -4.4f, -4.3f, -0.2f, 0.0f, 1.658f));
        head.addOrReplaceChild("crown6", CubeListBuilder.create()
                .texOffs(72, 69).addBox(-2.3f, -5.2f, -0.25f, 4.6f, 4.6f, 0.5f),
                PartPose.offsetAndRotation(0.0f, -4.4f, -4.3f, -0.2f, 0.0f, -2.443f));
        head.addOrReplaceChild("crown7", CubeListBuilder.create()
                .texOffs(83, 69).addBox(-2.3f, -5.2f, -0.25f, 4.6f, 4.6f, 0.5f),
                PartPose.offsetAndRotation(0.0f, -4.4f, -4.3f, -0.2f, 0.0f, 2.443f));
        head.addOrReplaceChild("mask0", CubeListBuilder.create()
                .texOffs(51, 32).addBox(-2.15f, -9.0f, -0.25f, 4.3f, 8.4f, 0.5f),
                PartPose.offsetAndRotation(0.0f, -4.4f, -4.85f, -0.26f, 0.0f, 0.0f));
        head.addOrReplaceChild("mask1", CubeListBuilder.create()
                .texOffs(79, 42).addBox(-2.15f, -7.9f, -0.25f, 4.3f, 7.3f, 0.5f),
                PartPose.offsetAndRotation(0.0f, -4.4f, -4.85f, -0.26f, 0.0f, -0.663f));
        head.addOrReplaceChild("mask2", CubeListBuilder.create()
                .texOffs(89, 42).addBox(-2.15f, -7.9f, -0.25f, 4.3f, 7.3f, 0.5f),
                PartPose.offsetAndRotation(0.0f, -4.4f, -4.85f, -0.26f, 0.0f, 0.663f));
        head.addOrReplaceChild("mask3", CubeListBuilder.create()
                .texOffs(76, 61).addBox(-2.15f, -6.5f, -0.25f, 4.3f, 5.9f, 0.5f),
                PartPose.offsetAndRotation(0.0f, -4.4f, -4.85f, -0.26f, 0.0f, -1.326f));
        head.addOrReplaceChild("mask4", CubeListBuilder.create()
                .texOffs(86, 61).addBox(-2.15f, -6.5f, -0.25f, 4.3f, 5.9f, 0.5f),
                PartPose.offsetAndRotation(0.0f, -4.4f, -4.85f, -0.26f, 0.0f, 1.326f));
        head.addOrReplaceChild("mask5", CubeListBuilder.create()
                .texOffs(94, 69).addBox(-2.15f, -5.3f, -0.25f, 4.3f, 4.7f, 0.5f),
                PartPose.offsetAndRotation(0.0f, -4.4f, -4.85f, -0.26f, 0.0f, -2.025f));
        head.addOrReplaceChild("mask6", CubeListBuilder.create()
                .texOffs(104, 69).addBox(-2.15f, -5.3f, -0.25f, 4.3f, 4.7f, 0.5f),
                PartPose.offsetAndRotation(0.0f, -4.4f, -4.85f, -0.26f, 0.0f, 2.025f));
        head.addOrReplaceChild("mask7", CubeListBuilder.create()
                .texOffs(0, 84).addBox(-1.9f, -4.9f, -0.25f, 3.8f, 4.3f, 0.5f),
                PartPose.offsetAndRotation(0.0f, -4.4f, -4.85f, -0.2f, 0.0f, 3.142f));
        head.addOrReplaceChild("eye", CubeListBuilder.create()
                .texOffs(59, 84).addBox(-1.75f, -1.75f, -0.45f, 3.5f, 3.5f, 0.5f),
                PartPose.offset(0.0f, -4.4f, -5.35f));
        PartDefinition hair0 = head.addOrReplaceChild("hair0", CubeListBuilder.create()
                .texOffs(0, 77).addBox(-4.0f, 0.0f, 0.0f, 8.0f, 6.0f, 0.0f),
                PartPose.offsetAndRotation(0.0f, -7.6f, 3.6f, 1.15f, 0.0f, 0.0f));
        PartDefinition hair01 = hair0.addOrReplaceChild("hair0_1", CubeListBuilder.create()
                .texOffs(96, 61).addBox(-4.0f, 0.0f, 0.0f, 8.0f, 7.0f, 0.0f),
                PartPose.offsetAndRotation(0.0f, 5.7f, 0.0f, -0.55f, 0.0f, 0.0f));
        hair01.addOrReplaceChild("hair0_2", CubeListBuilder.create()
                .texOffs(99, 42).addBox(-4.5f, 0.0f, 0.0f, 9.0f, 8.0f, 0.0f),
                PartPose.offsetAndRotation(0.0f, 6.7f, 0.0f, -0.35f, 0.0f, 0.0f));
        PartDefinition hair1 = head.addOrReplaceChild("hair1", CubeListBuilder.create()
                .texOffs(17, 77).addBox(-3.0f, 0.0f, 0.0f, 6.0f, 6.0f, 0.0f),
                PartPose.offsetAndRotation(-2.6f, -7.6f, 3.1f, 0.9f, 0.0f, 0.28f));
        PartDefinition hair11 = hair1.addOrReplaceChild("hair1_1", CubeListBuilder.create()
                .texOffs(113, 61).addBox(-3.0f, 0.0f, 0.0f, 6.0f, 7.0f, 0.0f),
                PartPose.offsetAndRotation(0.0f, 5.7f, 0.0f, -0.55f, 0.0f, 0.0f));
        hair11.addOrReplaceChild("hair1_2", CubeListBuilder.create()
                .texOffs(0, 52).addBox(-3.5f, 0.0f, 0.0f, 7.0f, 8.0f, 0.0f),
                PartPose.offsetAndRotation(0.0f, 6.7f, 0.0f, -0.35f, 0.0f, 0.0f));
        PartDefinition hair2 = head.addOrReplaceChild("hair2", CubeListBuilder.create()
                .texOffs(30, 77).addBox(-3.0f, 0.0f, 0.0f, 6.0f, 6.0f, 0.0f),
                PartPose.offsetAndRotation(2.6f, -7.6f, 3.1f, 0.9f, 0.0f, -0.28f));
        PartDefinition hair21 = hair2.addOrReplaceChild("hair2_1", CubeListBuilder.create()
                .texOffs(0, 69).addBox(-3.0f, 0.0f, 0.0f, 6.0f, 7.0f, 0.0f),
                PartPose.offsetAndRotation(0.0f, 5.7f, 0.0f, -0.55f, 0.0f, 0.0f));
        hair21.addOrReplaceChild("hair2_2", CubeListBuilder.create()
                .texOffs(15, 52).addBox(-3.5f, 0.0f, 0.0f, 7.0f, 8.0f, 0.0f),
                PartPose.offsetAndRotation(0.0f, 6.7f, 0.0f, -0.35f, 0.0f, 0.0f));
        PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(31, 0).addBox(-4.0f, 0.0f, -2.0f, 8.0f, 12.0f, 4.0f, new CubeDeformation(0.3f))
                .texOffs(62, 89).addBox(-0.6f, 2.7f, -3.7f, 1.2f, 2.0f, 0.6f)
                .texOffs(9, 84).addBox(-2.0f, 6.3f, -2.95f, 4.0f, 4.0f, 0.7f)
                .texOffs(61, 32).addBox(-4.1f, 0.4f, 2.0f, 8.2f, 7.6f, 1.0f)
                .texOffs(30, 52).addBox(-4.5f, 10.3f, -2.6f, 9.0f, 1.9f, 5.2f)
                .texOffs(68, 84).addBox(-1.3f, 10.0f, -3.2f, 2.6f, 2.5f, 0.8f),
                PartPose.offset(0.0f, 0.0f, 0.0f));
        body.addOrReplaceChild("right_chest", CubeListBuilder.create()
                .texOffs(43, 77).addBox(-2.3f, -2.2f, -0.7f, 4.6f, 4.2f, 1.2f)
                .texOffs(42, 89).addBox(-1.9f, 1.6f, -0.6f, 3.6f, 1.1f, 1.0f),
                PartPose.offsetAndRotation(-2.2f, 2.7f, -2.5f, 0.1f, -0.16f, 0.1f));
        body.addOrReplaceChild("right_rib0", CubeListBuilder.create()
                .texOffs(7, 93).addBox(0.0f, -0.45f, -0.95f, 3.1f, 0.9f, 0.9f)
                .texOffs(16, 93).addBox(2.7f, -0.35f, -1.1f, 1.4f, 0.7f, 0.7f),
                PartPose.offsetAndRotation(-4.5f, 6.1f, -2.1f, 0.0f, -0.2f, -0.16f));
        body.addOrReplaceChild("right_rib1", CubeListBuilder.create()
                .texOffs(21, 93).addBox(0.0f, -0.45f, -0.95f, 3.1f, 0.9f, 0.9f)
                .texOffs(30, 93).addBox(2.7f, -0.35f, -1.1f, 1.4f, 0.7f, 0.7f),
                PartPose.offsetAndRotation(-4.5f, 7.65f, -2.1f, 0.0f, -0.2f, 0.06f));
        body.addOrReplaceChild("right_rib2", CubeListBuilder.create()
                .texOffs(35, 93).addBox(0.0f, -0.45f, -0.95f, 3.1f, 0.9f, 0.9f)
                .texOffs(44, 93).addBox(2.7f, -0.35f, -1.1f, 1.4f, 0.7f, 0.7f),
                PartPose.offsetAndRotation(-4.5f, 9.2f, -2.1f, 0.0f, -0.2f, 0.28f));
        body.addOrReplaceChild("left_chest", CubeListBuilder.create()
                .texOffs(55, 77).addBox(-2.3f, -2.2f, -0.7f, 4.6f, 4.2f, 1.2f)
                .texOffs(52, 89).addBox(-1.9f, 1.6f, -0.6f, 3.6f, 1.1f, 1.0f),
                PartPose.offsetAndRotation(2.2f, 2.7f, -2.5f, 0.1f, 0.16f, -0.1f));
        body.addOrReplaceChild("left_rib0", CubeListBuilder.create()
                .texOffs(49, 93).addBox(-3.1f, -0.45f, -0.95f, 3.1f, 0.9f, 0.9f)
                .texOffs(58, 93).addBox(-4.1f, -0.35f, -1.1f, 1.4f, 0.7f, 0.7f),
                PartPose.offsetAndRotation(4.5f, 6.1f, -2.1f, 0.0f, 0.2f, 0.16f));
        body.addOrReplaceChild("left_rib1", CubeListBuilder.create()
                .texOffs(63, 93).addBox(-3.1f, -0.45f, -0.95f, 3.1f, 0.9f, 0.9f)
                .texOffs(72, 93).addBox(-4.1f, -0.35f, -1.1f, 1.4f, 0.7f, 0.7f),
                PartPose.offsetAndRotation(4.5f, 7.65f, -2.1f, 0.0f, 0.2f, -0.06f));
        body.addOrReplaceChild("left_rib2", CubeListBuilder.create()
                .texOffs(77, 93).addBox(-3.1f, -0.45f, -0.95f, 3.1f, 0.9f, 0.9f)
                .texOffs(86, 93).addBox(-4.1f, -0.35f, -1.1f, 1.4f, 0.7f, 0.7f),
                PartPose.offsetAndRotation(4.5f, 9.2f, -2.1f, 0.0f, 0.2f, -0.28f));
        body.addOrReplaceChild("collar", CubeListBuilder.create()
                .texOffs(19, 84).addBox(-4.4f, -3.2f, -0.4f, 8.8f, 3.8f, 0.9f),
                PartPose.offsetAndRotation(0.0f, 0.3f, 2.2f, -0.3f, 0.0f, 0.0f));
        body.addOrReplaceChild("right_collar", CubeListBuilder.create()
                .texOffs(59, 52).addBox(-0.45f, -2.5f, -2.2f, 0.9f, 2.9f, 4.6f),
                PartPose.offsetAndRotation(-4.0f, 0.2f, 0.0f, 0.0f, 0.0f, -0.32f));
        body.addOrReplaceChild("left_collar", CubeListBuilder.create()
                .texOffs(71, 52).addBox(-0.45f, -2.5f, -2.2f, 0.9f, 2.9f, 4.6f),
                PartPose.offsetAndRotation(4.0f, 0.2f, 0.0f, 0.0f, 0.0f, 0.32f));
        body.addOrReplaceChild("right_tasset", CubeListBuilder.create()
                .texOffs(67, 77).addBox(-2.2f, 0.0f, -0.5f, 4.4f, 4.2f, 0.9f)
                .texOffs(66, 89).addBox(-1.5f, 4.0f, -0.45f, 3.0f, 1.5f, 0.8f)
                .texOffs(91, 93).addBox(-0.7f, 5.3f, -0.4f, 1.4f, 1.2f, 0.7f),
                PartPose.offsetAndRotation(-2.5f, 11.6f, -2.3f, -0.3f, 0.0f, 0.16f));
        body.addOrReplaceChild("right_hip", CubeListBuilder.create()
                .texOffs(38, 17).addBox(-0.5f, 0.0f, -2.9f, 1.0f, 4.6f, 5.8f)
                .texOffs(78, 77).addBox(-0.45f, 4.4f, -2.0f, 0.9f, 1.9f, 4.0f)
                .texOffs(75, 84).addBox(-0.4f, 6.1f, -1.0f, 0.8f, 1.5f, 2.0f),
                PartPose.offsetAndRotation(-4.3f, 11.0f, 0.0f, 0.0f, 0.0f, 0.42f));
        body.addOrReplaceChild("left_tasset", CubeListBuilder.create()
                .texOffs(88, 77).addBox(-2.2f, 0.0f, -0.5f, 4.4f, 4.2f, 0.9f)
                .texOffs(74, 89).addBox(-1.5f, 4.0f, -0.45f, 3.0f, 1.5f, 0.8f)
                .texOffs(96, 93).addBox(-0.7f, 5.3f, -0.4f, 1.4f, 1.2f, 0.7f),
                PartPose.offsetAndRotation(2.5f, 11.6f, -2.3f, -0.3f, 0.0f, -0.16f));
        body.addOrReplaceChild("left_hip", CubeListBuilder.create()
                .texOffs(52, 17).addBox(-0.5f, 0.0f, -2.9f, 1.0f, 4.6f, 5.8f)
                .texOffs(99, 77).addBox(-0.45f, 4.4f, -2.0f, 0.9f, 1.9f, 4.0f)
                .texOffs(81, 84).addBox(-0.4f, 6.1f, -1.0f, 0.8f, 1.5f, 2.0f),
                PartPose.offsetAndRotation(4.3f, 11.0f, 0.0f, 0.0f, 0.0f, -0.42f));
        PartDefinition coat0 = body.addOrReplaceChild("coat0", CubeListBuilder.create()
                .texOffs(13, 69).addBox(-2.0f, 0.0f, -0.15f, 4.0f, 6.0f, 0.4f),
                PartPose.offsetAndRotation(-3.1f, 11.4f, 2.5f, 0.14f, 0.0f, 0.07f));
        coat0.addOrReplaceChild("coat0_1", CubeListBuilder.create()
                .texOffs(22, 69).addBox(-2.3f, 0.0f, -0.1f, 4.6f, 6.5f, 0.3f),
                PartPose.offsetAndRotation(0.0f, 5.9f, 0.0f, 0.1f, 0.0f, 0.0f));
        PartDefinition coat1 = body.addOrReplaceChild("coat1", CubeListBuilder.create()
                .texOffs(32, 69).addBox(-2.1f, 0.0f, -0.15f, 4.2f, 6.0f, 0.4f),
                PartPose.offsetAndRotation(0.0f, 11.4f, 2.5f, 0.2f, 0.0f, 0.0f));
        coat1.addOrReplaceChild("coat1_1", CubeListBuilder.create()
                .texOffs(42, 69).addBox(-2.4f, 0.0f, -0.1f, 4.8f, 6.5f, 0.3f),
                PartPose.offsetAndRotation(0.0f, 5.9f, 0.0f, 0.1f, 0.0f, 0.0f));
        PartDefinition coat2 = body.addOrReplaceChild("coat2", CubeListBuilder.create()
                .texOffs(53, 69).addBox(-2.0f, 0.0f, -0.15f, 4.0f, 6.0f, 0.4f),
                PartPose.offsetAndRotation(3.1f, 11.4f, 2.5f, 0.14f, 0.0f, -0.07f));
        coat2.addOrReplaceChild("coat2_1", CubeListBuilder.create()
                .texOffs(62, 69).addBox(-2.3f, 0.0f, -0.1f, 4.6f, 6.5f, 0.3f),
                PartPose.offsetAndRotation(0.0f, 5.9f, 0.0f, 0.1f, 0.0f, 0.0f));
        body.addOrReplaceChild("right_coat", CubeListBuilder.create()
                .texOffs(0, 17).addBox(-0.15f, 0.0f, -1.6f, 0.3f, 11.5f, 3.4f),
                PartPose.offsetAndRotation(-4.4f, 11.4f, 1.0f, 0.0f, 0.0f, 0.14f));
        body.addOrReplaceChild("left_coat", CubeListBuilder.create()
                .texOffs(8, 17).addBox(-0.15f, 0.0f, -1.6f, 0.3f, 11.5f, 3.4f),
                PartPose.offsetAndRotation(4.4f, 11.4f, 1.0f, 0.0f, 0.0f, -0.14f));
        PartDefinition rightArm = root.addOrReplaceChild("right_arm", CubeListBuilder.create()
                .texOffs(56, 0).addBox(-3.0f, -2.0f, -2.0f, 4.0f, 12.0f, 4.0f, new CubeDeformation(0.15f))
                .texOffs(66, 17).addBox(-3.45f, 4.1f, -2.45f, 4.9f, 4.4f, 4.9f)
                .texOffs(83, 52).addBox(-3.6f, 2.6f, -1.5f, 1.0f, 4.2f, 3.0f)
                .texOffs(87, 84).addBox(-2.55f, 9.3f, -1.95f, 0.9f, 2.3f, 0.85f)
                .texOffs(91, 84).addBox(-2.55f, 9.3f, -0.93f, 0.9f, 2.3f, 0.85f)
                .texOffs(95, 84).addBox(-2.55f, 9.3f, 0.09f, 0.9f, 2.3f, 0.85f)
                .texOffs(82, 89).addBox(-2.55f, 9.3f, 1.11f, 0.9f, 1.8f, 0.85f)
                .texOffs(86, 89).addBox(0.1f, 8.8f, -1.9f, 0.8f, 1.9f, 0.9f),
                PartPose.offset(-5.0f, 2.0f, 0.0f));
        PartDefinition rightPauldron = rightArm.addOrReplaceChild("right_pauldron", CubeListBuilder.create()
                .texOffs(80, 32).addBox(-2.9f, -1.5f, -3.1f, 5.8f, 2.6f, 6.2f)
                .texOffs(105, 32).addBox(-4.1f, -0.6f, -2.9f, 1.8f, 3.2f, 5.8f),
                PartPose.offsetAndRotation(-1.0f, -1.6f, 0.0f, 0.0f, 0.0f, -0.22f));
        rightPauldron.addOrReplaceChild("right_pauldron_low", CubeListBuilder.create()
                .texOffs(92, 52).addBox(-1.5f, 0.0f, -2.6f, 1.7f, 2.2f, 5.2f)
                .texOffs(39, 84).addBox(-1.3f, 2.0f, -1.6f, 1.4f, 1.3f, 3.2f),
                PartPose.offsetAndRotation(-3.1f, 2.2f, 0.0f, 0.0f, 0.0f, -0.14f));
        rightPauldron.addOrReplaceChild("right_spike", CubeListBuilder.create()
                .texOffs(99, 84).addBox(-0.95f, -0.9f, -1.4f, 1.9f, 0.9f, 2.8f)
                .texOffs(109, 84).addBox(-0.88f, -1.75f, -1.11f, 1.52f, 0.9f, 2.22f)
                .texOffs(90, 89).addBox(-0.81f, -2.6f, -0.82f, 1.14f, 0.9f, 1.64f)
                .texOffs(101, 93).addBox(-0.74f, -3.45f, -0.53f, 0.76f, 0.9f, 1.06f)
                .texOffs(105, 93).addBox(-0.67f, -4.3f, -0.24f, 0.38f, 0.9f, 0.48f),
                PartPose.offsetAndRotation(-2.6f, -1.3f, 0.0f, 0.0f, 0.0f, -0.5f));
        PartDefinition leftArm = root.addOrReplaceChild("left_arm", CubeListBuilder.create()
                .texOffs(73, 0).addBox(-1.0f, -2.0f, -2.0f, 4.0f, 12.0f, 4.0f, new CubeDeformation(0.15f))
                .texOffs(86, 17).addBox(-1.45f, 4.1f, -2.45f, 4.9f, 4.4f, 4.9f)
                .texOffs(106, 52).addBox(2.6f, 2.6f, -1.5f, 1.0f, 4.2f, 3.0f)
                .texOffs(117, 84).addBox(1.65f, 9.3f, -1.95f, 0.9f, 2.3f, 0.85f)
                .texOffs(121, 84).addBox(1.65f, 9.3f, -0.93f, 0.9f, 2.3f, 0.85f)
                .texOffs(0, 89).addBox(1.65f, 9.3f, 0.09f, 0.9f, 2.3f, 0.85f)
                .texOffs(96, 89).addBox(1.65f, 9.3f, 1.11f, 0.9f, 1.8f, 0.85f)
                .texOffs(100, 89).addBox(-0.9f, 8.8f, -1.9f, 0.8f, 1.9f, 0.9f),
                PartPose.offset(5.0f, 2.0f, 0.0f));
        PartDefinition leftPauldron = leftArm.addOrReplaceChild("left_pauldron", CubeListBuilder.create()
                .texOffs(0, 42).addBox(-2.9f, -1.5f, -3.1f, 5.8f, 2.6f, 6.2f)
                .texOffs(25, 42).addBox(2.3f, -0.6f, -2.9f, 1.8f, 3.2f, 5.8f),
                PartPose.offsetAndRotation(1.0f, -1.6f, 0.0f, 0.0f, 0.0f, 0.22f));
        leftPauldron.addOrReplaceChild("left_pauldron_low", CubeListBuilder.create()
                .texOffs(0, 61).addBox(-0.2f, 0.0f, -2.6f, 1.7f, 2.2f, 5.2f)
                .texOffs(49, 84).addBox(-0.1f, 2.0f, -1.6f, 1.4f, 1.3f, 3.2f),
                PartPose.offsetAndRotation(3.1f, 2.2f, 0.0f, 0.0f, 0.0f, 0.14f));
        leftPauldron.addOrReplaceChild("left_spike", CubeListBuilder.create()
                .texOffs(4, 89).addBox(-0.95f, -0.9f, -1.4f, 1.9f, 0.9f, 2.8f)
                .texOffs(14, 89).addBox(-0.64f, -1.75f, -1.11f, 1.52f, 0.9f, 2.22f)
                .texOffs(104, 89).addBox(-0.33f, -2.6f, -0.82f, 1.14f, 0.9f, 1.64f)
                .texOffs(107, 93).addBox(-0.02f, -3.45f, -0.53f, 0.76f, 0.9f, 1.06f)
                .texOffs(111, 93).addBox(0.29f, -4.3f, -0.24f, 0.38f, 0.9f, 0.48f),
                PartPose.offsetAndRotation(2.6f, -1.3f, 0.0f, 0.0f, 0.0f, 0.5f));
        root.addOrReplaceChild("right_leg", CubeListBuilder.create()
                .texOffs(90, 0).addBox(-2.0f, 0.0f, -2.0f, 4.0f, 12.0f, 4.0f, new CubeDeformation(0.1f))
                .texOffs(22, 89).addBox(-1.7f, 3.9f, -2.9f, 3.4f, 2.6f, 1.2f)
                .texOffs(110, 89).addBox(-0.6f, 2.8f, -2.8f, 1.2f, 1.4f, 0.9f)
                .texOffs(41, 42).addBox(-2.25f, 6.7f, -2.4f, 4.5f, 3.9f, 4.8f)
                .texOffs(14, 61).addBox(-2.05f, 10.0f, -3.5f, 4.1f, 2.0f, 5.6f)
                .texOffs(115, 89).addBox(-1.1f, 10.6f, -4.3f, 2.2f, 1.4f, 1.0f),
                PartPose.offset(-1.9f, 12.0f, 0.0f));
        root.addOrReplaceChild("left_leg", CubeListBuilder.create()
                .texOffs(107, 0).addBox(-2.0f, 0.0f, -2.0f, 4.0f, 12.0f, 4.0f, new CubeDeformation(0.1f))
                .texOffs(32, 89).addBox(-1.7f, 3.9f, -2.9f, 3.4f, 2.6f, 1.2f)
                .texOffs(122, 89).addBox(-0.6f, 2.8f, -2.8f, 1.2f, 1.4f, 0.9f)
                .texOffs(60, 42).addBox(-2.25f, 6.7f, -2.4f, 4.5f, 3.9f, 4.8f)
                .texOffs(34, 61).addBox(-2.05f, 10.0f, -3.5f, 4.1f, 2.0f, 5.6f)
                .texOffs(0, 93).addBox(-1.1f, 10.6f, -4.3f, 2.2f, 1.4f, 1.0f),
                PartPose.offset(1.9f, 12.0f, 0.0f));
        return LayerDefinition.create(mesh, 128, 128);
    }
}
