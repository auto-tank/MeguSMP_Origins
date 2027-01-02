package com.drigohhh.megusmporigins.monarca.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;

// A armadura do Spectral Mist (SpectralArmorModel) em quem está na forma, para todo mundo ver (o atributo
// megusmp_origins:spectral_armor é sincronizado). Três passadas: o aço, as linhas e os olhos acesos no escuro, pulsando
// (RenderType.eyes, só soma luz), e as chamas azuis atrás dele, nos ombros e nos pés, em planos com 8 quadros.
// A luz aumenta um pouco com as bestas absorvidas.
public class SpectralArmorLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final ResourceLocation ARMOR = texture("spectral_armor");
    private static final ResourceLocation GLOW = texture("spectral_armor_glow");
    private static final ResourceLocation FLAMES = texture("spectral_flames");
    private static final int FLAME_FRAMES = 8;
    private static final float FLAME_TICKS = 2.0f;

    // Um plano de chamas preso ao tronco, em pixels do modelo (y para baixo, z para trás): o meio da base, a largura, a
    // altura, se é de lado (no plano YZ), a força e o quadro em que começa
    private record Flame(float x, float y, float z, float width, float height, boolean sideways, float strength, int start) {}

    private static final Flame[] FLAME_PLANES = {
            new Flame(0.0f, 11.0f, 5.0f, 20.0f, 30.0f, false, 0.55f, 0),
            new Flame(0.0f, 12.0f, 5.5f, 11.0f, 24.0f, true, 0.4f, 5),
            new Flame(-8.0f, 2.0f, 1.5f, 8.0f, 13.0f, false, 0.55f, 3),
            new Flame(8.0f, 2.0f, 1.5f, 8.0f, 13.0f, false, 0.55f, 6),
            new Flame(0.0f, 23.5f, 4.0f, 15.0f, 14.0f, false, 0.4f, 2),
    };

    // Um modelo só para todos os jogadores (os dois tipos de skin e a mão em primeira pessoa): a pose é refeita a cada uso
    private static SpectralArmorModel model;

    public SpectralArmorLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
    }

    private static ResourceLocation texture(String name) {
        return MeguSMPOrigins.id("textures/entity/monarca/" + name + ".png");
    }

    private static SpectralArmorModel model() {
        if (model == null) {
            model = new SpectralArmorModel();
        }
        return model;
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, AbstractClientPlayer player,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw,
                       float headPitch) {
        if (!SpectralArmorClient.showsArmor(player)) {
            return;
        }
        int overlay = LivingEntityRenderer.getOverlayCoords(player, 0.0f);
        SpectralArmorModel armor = model();
        armor.pose(getParentModel(), ageInTicks, Math.min(1.0f, limbSwingAmount));
        // Cada VertexConsumer é preenchido antes de pedir o próximo (pedir outro fecha o anterior)
        armor.render(poseStack, buffer.getBuffer(RenderType.entityCutoutNoCull(ARMOR)), packedLight, overlay, -1);
        armor.render(poseStack, buffer.getBuffer(RenderType.eyes(GLOW)), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                gray(glow(player, ageInTicks)));
        renderFlames(poseStack, buffer.getBuffer(RenderType.eyes(FLAMES)), getParentModel().body, ageInTicks);
    }

    static void renderHand(PoseStack poseStack, MultiBufferSource buffer, int packedLight, AbstractClientPlayer player,
                           boolean right, float age) {
        SpectralArmorModel armor = model();
        armor.renderHand(poseStack, buffer.getBuffer(RenderType.entityCutoutNoCull(ARMOR)), right, packedLight,
                OverlayTexture.NO_OVERLAY, -1);
        armor.renderHand(poseStack, buffer.getBuffer(RenderType.eyes(GLOW)), right, LightTexture.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY, gray(glow(player, age)));
    }

    // De 0,65 a 1, pulsando devagar
    private static float glow(AbstractClientPlayer player, float age) {
        float beasts = Math.min(1.0f, SpectralArmorClient.absorbed(player) / 6.0f);
        return Math.min(1.0f, 0.75f + 0.15f * beasts + 0.1f * Mth.sin(age * 0.12f));
    }

    // O RenderType.eyes soma a cor: mais escuro = brilho mais fraco
    private static int gray(float strength) {
        int c = Mth.clamp((int) (strength * 255), 0, 255);
        return FastColor.ARGB32.color(255, c, c, c);
    }

    private static void renderFlames(PoseStack poseStack, VertexConsumer consumer, ModelPart body, float age) {
        poseStack.pushPose();
        // Presas ao tronco, mas sempre subindo: agachado, elas não inclinam com ele
        poseStack.translate(body.x / 16.0f, body.y / 16.0f, body.z / 16.0f);
        PoseStack.Pose pose = poseStack.last();
        for (Flame flame : FLAME_PLANES) {
            int frame = Math.floorMod((int) (age / FLAME_TICKS) + flame.start(), FLAME_FRAMES);
            float u0 = (float) frame / FLAME_FRAMES;
            float u1 = (float) (frame + 1) / FLAME_FRAMES;
            float half = flame.width() / 32.0f;
            float dx = flame.sideways() ? 0.0f : half;
            float dz = flame.sideways() ? half : 0.0f;
            float x = flame.x() / 16.0f;
            float z = flame.z() / 16.0f;
            float bottom = flame.y() / 16.0f;
            float top = (flame.y() - flame.height()) / 16.0f;
            int color = gray(flame.strength());
            // Dos dois lados: o RenderType.eyes esconde as faces viradas para trás
            corner(pose, consumer, x - dx, bottom, z - dz, u0, 1.0f, color);
            corner(pose, consumer, x + dx, bottom, z + dz, u1, 1.0f, color);
            corner(pose, consumer, x + dx, top, z + dz, u1, 0.0f, color);
            corner(pose, consumer, x - dx, top, z - dz, u0, 0.0f, color);
            corner(pose, consumer, x - dx, top, z - dz, u0, 0.0f, color);
            corner(pose, consumer, x + dx, top, z + dz, u1, 0.0f, color);
            corner(pose, consumer, x + dx, bottom, z + dz, u1, 1.0f, color);
            corner(pose, consumer, x - dx, bottom, z - dz, u0, 1.0f, color);
        }
        poseStack.popPose();
    }

    private static void corner(PoseStack.Pose pose, VertexConsumer consumer, float x, float y, float z, float u, float v,
                               int color) {
        consumer.addVertex(pose, x, y, z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT).setNormal(pose, 0.0f, -1.0f, 0.0f);
    }
}
