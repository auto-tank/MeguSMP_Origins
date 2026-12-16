package com.drigohhh.megusmporigins.fragmentodragao.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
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
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;

// As garras do Me Dá a Mão? (Fragmento de Dragão): cinco garrinhas retas em cada mão, uma por dedo, como as do Wolverine
// (só que cinco): quatro saindo dos nós dos dedos, lado a lado, e a do polegar saindo da frente da mão, apontando para a
// frente e para baixo. Cada uma é uma lâmina fina, preta para roxa, com a ponta roxa clara (~5 pixels para fora da mão;
// a do polegar, menor). Ao sacar, deslizam de dentro do braço (escondidas nele) para fora; ao recolher, voltam para
// dentro. Desenhadas em todo jogador com as garras para fora (o bit FLAG_CLAWS, sincronizado), como uma camada a mais no
// desenho do jogador (EntityRenderersEvent.AddLayers), sem mixin; e na primeira pessoa, na mão vazia
// (DragonFragmentClient, RenderArmEvent). As pontas brilham no escuro (segunda passada com RenderType.eyes).
public class DragonClawsLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    public static final ResourceLocation TEXTURE = texture("dragon_claws");
    private static final ResourceLocation GLOW = texture("dragon_claws_glow");

    // Os quatro dedos: a base das garras um pouco para dentro da mão (que acaba em y 10), lado a lado de trás para a
    // frente, quase paralelas ao braço
    private static final float[] FINGER_Z = {1.35f, 0.45f, -0.45f, -1.35f};
    private static final float FINGER_Y = 9.5f;
    private static final float FINGER_TILT = -0.06f;
    private static final float FINGER_BLADE = 4.0f;
    // O polegar: na frente da mão, para o lado do corpo, apontando para a frente e para baixo
    private static final float THUMB_INWARD = 0.9f;
    private static final float THUMB_Y = 8.2f;
    private static final float THUMB_Z = -1.6f;
    private static final float THUMB_TILT = -0.55f;
    private static final float THUMB_BLADE = 2.5f;
    private static final float TIP = 1.5f;

    private static Claw[] claws;

    // socket: onde a garra nasce, já virada para onde aponta; blade: a lâmina (com a ponta), que desliza ao longo dela
    private record Claw(ModelPart socket, ModelPart blade, float length) {}

    public DragonClawsLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
    }

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "textures/entity/fragmento_do_dragao/" + name + ".png");
    }

    // Em pixels do braço do jogador: o ombro é a origem, o braço desce até y 10 (a mão) e -z é para a frente. A textura é
    // de 64x64 sobre um modelo de 16x16 (o fio das lâminas sai mais fino)
    private static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        for (int i = 0; i <= FINGER_Z.length; i++) {
            boolean thumb = i == FINGER_Z.length;
            float bladeLength = thumb ? THUMB_BLADE : FINGER_BLADE;
            float width = thumb ? 0.6f : 0.7f;
            PartDefinition socket = root.addOrReplaceChild("claw" + i, CubeListBuilder.create(), PartPose.ZERO);
            PartDefinition blade = socket.addOrReplaceChild("blade", CubeListBuilder.create().texOffs(0, thumb ? 6 : 0)
                    .addBox(-width / 2.0f, 0.0f, -0.15f, width, bladeLength, 0.3f), PartPose.ZERO);
            blade.addOrReplaceChild("tip", CubeListBuilder.create().texOffs(4, 0)
                    .addBox(-0.2f, 0.0f, -0.11f, 0.4f, TIP, 0.22f), PartPose.offset(0.0f, bladeLength, 0.0f));
        }
        return LayerDefinition.create(mesh, 16, 16);
    }

    private static Claw[] claws() {
        if (claws == null) {
            ModelPart root = createLayer().bakeRoot();
            claws = new Claw[FINGER_Z.length + 1];
            for (int i = 0; i < claws.length; i++) {
                ModelPart socket = root.getChild("claw" + i);
                float bladeLength = i == FINGER_Z.length ? THUMB_BLADE : FINGER_BLADE;
                claws[i] = new Claw(socket, socket.getChild("blade"), bladeLength + TIP);
            }
        }
        return claws;
    }

    public static boolean isSlim(AbstractClientPlayer player) {
        return player.getSkin().model() == PlayerSkin.Model.SLIM;
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, AbstractClientPlayer player,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
                       float netHeadYaw, float headPitch) {
        float growth = DragonFragmentClient.clawGrowth(player, partialTick);
        if (growth <= 0.0f || player.isInvisible() || player.isSpectator()) {
            return;
        }
        PlayerModel<AbstractClientPlayer> model = getParentModel();
        boolean slim = isSlim(player);
        int overlay = LivingEntityRenderer.getOverlayCoords(player, 0.0f);
        // Cada VertexConsumer é preenchido antes de pedir o próximo (pedir outro fecha o anterior)
        VertexConsumer base = buffer.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        renderBothArms(poseStack, base, model, packedLight, overlay, slim, growth);
        VertexConsumer glow = buffer.getBuffer(RenderType.eyes(GLOW));
        renderBothArms(poseStack, glow, model, LightTexture.FULL_BRIGHT, overlay, slim, growth);
    }

    private static void renderBothArms(PoseStack poseStack, VertexConsumer consumer, PlayerModel<AbstractClientPlayer> model,
                                       int light, int overlay, boolean slim, float growth) {
        for (boolean right : new boolean[]{true, false}) {
            poseStack.pushPose();
            (right ? model.rightArm : model.leftArm).translateAndRotate(poseStack);
            renderArm(poseStack, consumer, light, overlay, right, slim, growth);
            poseStack.popPose();
        }
    }

    // As garras de um braço, com a pose já no ombro dele
    public static void renderArm(PoseStack poseStack, VertexConsumer consumer, int light, int overlay, boolean right,
                                 boolean slim, float growth) {
        // O braço direito fica em -x e o esquerdo em +x (o corpo, e o polegar, do outro lado); o fino tem 3 pixels de
        // largura em vez de 4
        float side = right ? -1.0f : 1.0f;
        float center = side * (slim ? 0.5f : 1.0f);
        Claw[] all = claws();
        for (int i = 0; i < all.length; i++) {
            Claw claw = all[i];
            ModelPart socket = claw.socket();
            if (i < FINGER_Z.length) {
                socket.setPos(center, FINGER_Y, FINGER_Z[i]);
                socket.xRot = FINGER_TILT;
            } else {
                socket.setPos(center - side * THUMB_INWARD, THUMB_Y, THUMB_Z);
                socket.xRot = THUMB_TILT;
            }
            // Recolhida, a garra inteira fica para trás da base, dentro do braço
            claw.blade().y = -claw.length() * (1.0f - growth);
            socket.render(poseStack, consumer, light, overlay);
        }
    }
}
