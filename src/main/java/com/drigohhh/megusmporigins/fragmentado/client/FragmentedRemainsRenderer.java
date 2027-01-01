package com.drigohhh.megusmporigins.fragmentado.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.fragmentado.FragmentedRemainsEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;

import java.util.UUID;

// Os restos de quem foi fragmentado pela Arayashiki (FragmentedRemainsEntity), com a skin da vítima:
// 1) até CRACK_END o corpo fica de pé e as rachaduras acendem em branco-azulado (textura fragment_cracks, RenderType.eyes);
// 2) a cabeça, o tronco, os braços e as pernas se separam, voam para longe e giram, cada um para o seu lado;
// 3) a partir de DISSOLVE_START cada pedaço encolhe e some (o resto são as partículas da entidade).
public class FragmentedRemainsRenderer extends EntityRenderer<FragmentedRemainsEntity> {
    private static final ResourceLocation CRACKS =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "textures/entity/fragmentado/fragment_cracks.png");
    // Até onde cada pedaço voa (pixels do modelo) e o desenho do jogador, encolhido e descido como no LivingEntityRenderer
    private static final float FLY_DISTANCE = 18.0f;
    private static final float PLAYER_SCALE = 0.9375f;
    private static final float MODEL_OFFSET = 1.501f;

    // Um pedaço: as duas peças (a da skin e a da camada de fora), a direção para onde voa e o giro (graus) até o fim
    private record Piece(ModelPart base, ModelPart outer, float dx, float dy, float dz, float xSpin, float ySpin, float zSpin) {}

    private final Piece[] widePieces;
    private final Piece[] slimPieces;

    public FragmentedRemainsRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0f;
        this.widePieces = pieces(new PlayerModel<AbstractClientPlayer>(context.bakeLayer(ModelLayers.PLAYER), false));
        this.slimPieces = pieces(new PlayerModel<AbstractClientPlayer>(context.bakeLayer(ModelLayers.PLAYER_SLIM), true));
    }

    private static Piece[] pieces(PlayerModel<AbstractClientPlayer> model) {
        return new Piece[]{
                new Piece(model.head, model.hat, 0.1f, -1.3f, 0.3f, -70, 40, 15),
                new Piece(model.body, model.jacket, 0.0f, 0.1f, 1.0f, 25, -30, 0),
                new Piece(model.rightArm, model.rightSleeve, -1.2f, 0.2f, -0.2f, 40, 0, -110),
                new Piece(model.leftArm, model.leftSleeve, 1.2f, 0.1f, 0.3f, -30, 0, 110),
                new Piece(model.rightLeg, model.rightPants, -0.8f, 0.7f, -0.4f, 60, 0, -45),
                new Piece(model.leftLeg, model.leftPants, 0.8f, 0.7f, 0.4f, -60, 0, 45),
        };
    }

    @Override
    public ResourceLocation getTextureLocation(FragmentedRemainsEntity entity) {
        return skin(entity).texture();
    }

    private static PlayerSkin skin(FragmentedRemainsEntity entity) {
        UUID id = entity.victim().orElse(null);
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        PlayerInfo info = id == null || connection == null ? null : connection.getPlayerInfo(id);
        if (info != null) {
            return info.getSkin();
        }
        return DefaultPlayerSkin.get(id != null ? id : new UUID(0L, 0L));
    }

    @Override
    public void render(FragmentedRemainsEntity entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        PlayerSkin skin = skin(entity);
        Piece[] pieces = skin.model() == PlayerSkin.Model.SLIM ? slimPieces : widePieces;
        float progress = entity.progress(partialTick);
        float fly = progress < FragmentedRemainsEntity.CRACK_END ? 0.0f
                : (progress - FragmentedRemainsEntity.CRACK_END) / (1.0f - FragmentedRemainsEntity.CRACK_END);
        // Sai rápido e vai perdendo força
        fly = 1.0f - (1.0f - fly) * (1.0f - fly);
        float size = progress < FragmentedRemainsEntity.DISSOLVE_START ? 1.0f
                : 1.0f - (progress - FragmentedRemainsEntity.DISSOLVE_START) / (1.0f - FragmentedRemainsEntity.DISSOLVE_START);
        float glow = Mth.clamp(progress / FragmentedRemainsEntity.CRACK_END, 0.0f, 1.0f) * size;
        if (size <= 0.01f) {
            return;
        }

        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0f - entity.getYRot()));
        poseStack.scale(-PLAYER_SCALE, -PLAYER_SCALE, PLAYER_SCALE);
        poseStack.translate(0.0f, -MODEL_OFFSET, 0.0f);

        // Cada VertexConsumer é preenchido antes de pedir o próximo (pedir outro fecha o anterior)
        int skinColor = FastColor.ARGB32.color(Mth.clamp((int) (size * 255), 0, 255), 255, 255, 255);
        VertexConsumer skinBuffer = buffer.getBuffer(RenderType.entityTranslucent(skin.texture()));
        for (Piece piece : pieces) {
            renderPiece(poseStack, skinBuffer, piece, fly, size, packedLight, skinColor);
        }
        int c = Mth.clamp((int) (glow * 255), 0, 255);
        VertexConsumer crackBuffer = buffer.getBuffer(RenderType.eyes(CRACKS));
        for (Piece piece : pieces) {
            renderPiece(poseStack, crackBuffer, piece, fly, size, LightTexture.FULL_BRIGHT, FastColor.ARGB32.color(255, c, c, c));
        }
        poseStack.popPose();
        super.render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    // O pedaço voa na direção dele e gira em volta do próprio pivô, encolhendo no fim
    private static void renderPiece(PoseStack poseStack, VertexConsumer consumer, Piece piece, float fly, float size,
                                    int light, int color) {
        ModelPart base = piece.base();
        ModelPart outer = piece.outer();
        base.resetPose();
        outer.resetPose();
        poseStack.pushPose();
        poseStack.translate(piece.dx() * fly * FLY_DISTANCE / 16.0f, piece.dy() * fly * FLY_DISTANCE / 16.0f,
                piece.dz() * fly * FLY_DISTANCE / 16.0f);
        float px = base.x / 16.0f;
        float py = base.y / 16.0f;
        float pz = base.z / 16.0f;
        poseStack.translate(px, py, pz);
        poseStack.mulPose(new Quaternionf().rotationZYX(piece.zSpin() * fly * Mth.DEG_TO_RAD,
                piece.ySpin() * fly * Mth.DEG_TO_RAD, piece.xSpin() * fly * Mth.DEG_TO_RAD));
        poseStack.scale(size, size, size);
        poseStack.translate(-px, -py, -pz);
        boolean baseVisible = base.visible;
        boolean outerVisible = outer.visible;
        base.visible = true;
        outer.visible = true;
        base.render(poseStack, consumer, light, OverlayTexture.NO_OVERLAY, color);
        outer.render(poseStack, consumer, light, OverlayTexture.NO_OVERLAY, color);
        base.visible = baseVisible;
        outer.visible = outerVisible;
        poseStack.popPose();
    }
}
