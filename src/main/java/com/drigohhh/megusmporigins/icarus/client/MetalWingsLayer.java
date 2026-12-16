package com.drigohhh.megusmporigins.icarus.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.icarus.IcarusRegistry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.WeakHashMap;

// Asas de metal da Réplica de Ícarus: o modelo da elytra vanilla com uma textura de metal própria, desenhado em todo
// jogador com o atributo megusmp_origins:metal_wings (sincronizado, então todos os clientes veem). É uma camada a mais no
// desenho do jogador (EntityRenderersEvent.AddLayers), sem mixin.
// - 1 (só a origem): dobradas nas costas, na pose da elytra parada.
// - 2 (Alcançar os céus? ativo): abertas, respirando de leve; ao planar seguem a pose de voo da elytra vanilla.
// A troca entre as poses é suave. Quem veste uma elytra de verdade mostra só ela (a camada vanilla a desenha).
public class MetalWingsLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    public static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "textures/entity/replica_icarus/metal_wings.png");

    // Pose da elytra vanilla parada (ElytraModel.setupAnim)
    private static final float CLOSED_X = 0.2617994f;
    private static final float CLOSED_Z = -0.2617994f;
    // Abertas no chão: bem afastadas do corpo e um pouco erguidas
    private static final float OPEN_X = 0.35f;
    private static final float OPEN_Z = -1.15f;
    private static final float OPEN_CROUCH_Z = -1.0f;
    // Respiração das asas abertas
    private static final float BREATH_SPEED = 0.08f;
    private static final float BREATH_AMOUNT = 0.05f;
    // Quanto do caminho até a pose nova é andado por tick
    private static final float POSE_SPEED = 0.2f;

    private final ModelPart leftWing;
    private final ModelPart rightWing;

    // Pose atual de cada jogador desenhado (some sozinha quando o jogador deixa de existir no cliente)
    private static final Map<AbstractClientPlayer, Pose> POSES = new WeakHashMap<>();

    private static final class Pose {
        float xRot = CLOSED_X;
        float yRot;
        float zRot = CLOSED_Z;
        float y;
        float lastAge = Float.NaN;
    }

    public MetalWingsLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent,
                           EntityModelSet models) {
        super(parent);
        ModelPart root = models.bakeLayer(ModelLayers.ELYTRA);
        this.leftWing = root.getChild("left_wing");
        this.rightWing = root.getChild("right_wing");
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, AbstractClientPlayer player,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
                       float netHeadYaw, float headPitch) {
        if (!player.getAttributes().hasAttribute(IcarusRegistry.METAL_WINGS)) {
            return;
        }
        double wings = player.getAttributeValue(IcarusRegistry.METAL_WINGS);
        if (wings < 1) {
            POSES.remove(player);
            return;
        }
        if (player.isInvisible() || player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) {
            return;
        }

        Pose pose = POSES.computeIfAbsent(player, p -> new Pose());
        animate(pose, player, wings >= 2, ageInTicks);

        // O bater de asas (IcarusFlapClient): por cima da pose, direto, sem a suavização
        float beat = IcarusFlapClient.beatSpread(player, ageInTicks);
        float xRot = Mth.lerp(beat, pose.xRot, OPEN_X) + IcarusFlapClient.beatAngle(player, ageInTicks);
        float zRot = Mth.lerp(beat, pose.zRot, -Mth.HALF_PI);

        leftWing.xRot = xRot;
        leftWing.yRot = pose.yRot;
        leftWing.zRot = zRot;
        leftWing.y = pose.y;
        rightWing.xRot = xRot;
        rightWing.yRot = -pose.yRot;
        rightWing.zRot = -zRot;
        rightWing.y = pose.y;

        // Mesmo encaixe nas costas da camada da elytra vanilla
        poseStack.pushPose();
        poseStack.translate(0.0f, 0.0f, 0.125f);
        VertexConsumer consumer = buffer.getBuffer(RenderType.armorCutoutNoCull(TEXTURE));
        leftWing.render(poseStack, consumer, packedLight, OverlayTexture.NO_OVERLAY);
        rightWing.render(poseStack, consumer, packedLight, OverlayTexture.NO_OVERLAY);
        poseStack.popPose();
    }

    private static void animate(Pose pose, AbstractClientPlayer player, boolean open, float age) {
        float targetX;
        float targetYRot = 0.0f;
        float targetZ;
        float targetY = 0.0f;
        if (player.isFallFlying()) {
            // Pose de voo da elytra vanilla: mais aberta quanto menos ele mergulha
            float spread = 1.0f;
            Vec3 motion = player.getDeltaMovement();
            if (motion.y < 0.0) {
                spread = 1.0f - (float) Math.pow(-motion.normalize().y, 1.5);
            }
            targetX = spread * 0.34906584f + (1.0f - spread) * CLOSED_X;
            targetZ = spread * (-Mth.HALF_PI) + (1.0f - spread) * CLOSED_Z;
        } else if (player.isCrouching()) {
            // Pose agachada da elytra vanilla
            targetX = 0.6981317f;
            targetYRot = 0.08726646f;
            targetY = 3.0f;
            targetZ = open ? OPEN_CROUCH_Z : -Mth.PI / 4.0f;
        } else if (open) {
            targetX = OPEN_X;
            targetZ = OPEN_Z + Mth.sin(age * BREATH_SPEED) * BREATH_AMOUNT;
        } else {
            targetX = CLOSED_X;
            targetZ = CLOSED_Z;
        }

        // Anda pelo tempo que passou (e não por quadro), para abrir e fechar no mesmo ritmo em qualquer FPS
        float elapsed = age - pose.lastAge;
        pose.lastAge = age;
        float step = (Float.isNaN(elapsed) || elapsed < 0.0f || elapsed > 20.0f)
                ? 1.0f
                : 1.0f - (float) Math.pow(1.0f - POSE_SPEED, elapsed);
        pose.xRot += (targetX - pose.xRot) * step;
        pose.yRot += (targetYRot - pose.yRot) * step;
        pose.zRot += (targetZ - pose.zRot) * step;
        pose.y += (targetY - pose.y) * step;
    }
}
