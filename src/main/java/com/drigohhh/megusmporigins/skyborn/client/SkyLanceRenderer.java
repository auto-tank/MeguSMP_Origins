package com.drigohhh.megusmporigins.skyborn.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.darkslayer.client.DarkSlayerRender;
import com.drigohhh.megusmporigins.entity.skyborn.SkyLanceEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

// A lança branca da Skyborn: o modelo da partisana (models/item/sky_lance.json, convertido do
// phantomguard_partisan.bbmodel; não tem item, é carregado avulso, ver SkybornClient.registerModels), desenhado inteiro
// com a textura branca lisa do vanilla (misc/white.png) e sempre aceso: fica toda branca.
// - Se formando (MANIFEST): acima do ombro direito da dona, apontada para onde ela olha, aparecendo aos poucos enquanto
//   uma luz dourada corre da ponta ao cabo.
// - Voando: a ponta segue a direção do voo, com um rastro de luz atrás.
// - Presa (ou cravada, as do Ultimato): atravessada no torso do alvo, com o meio do modelo no meio do corpo dele, girando junto com o corpo; no
//   whiplash, o alvo deixa um rastro de luz no ar.
public class SkyLanceRenderer extends EntityRenderer<SkyLanceEntity> {
    public static final ModelResourceLocation MODEL = ModelResourceLocation.standalone(
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "item/sky_lance"));
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    private static final RenderType SOLID = RenderType.entityCutoutNoCull(WHITE);
    private static final RenderType FADING = RenderType.entityTranslucentEmissive(WHITE);
    // O comprimento do modelo é de 20,75 pixels (a ponta para cima): nessa escala, uns 3 blocos (vezes a escala da
    // própria lança: a gigante do Ultimato é maior)
    private static final float SCALE = 2.4f;
    // O meio do modelo, a ponta e o fim do cabo, em pixels (do bbmodel)
    private static final float CENTER_X = 8.0f;
    private static final float CENTER_Y = 9.375f;
    private static final float CENTER_Z = 8.0f;
    private static final float TIP_Y = 19.75f;
    private static final float BUTT_Y = -1.0f;
    private static final float TRAIL_WIDTH = 0.7f;
    private static final float WHIP_TRAIL_WIDTH = 1.2f;

    public SkyLanceRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0f;
    }

    @Override
    public void render(SkyLanceEntity lance, float entityYaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        Vec3 lancePos = lance.getPosition(partialTicks);
        Vec3 cameraPos = this.entityRenderDispatcher.camera.getPosition();
        Vector3f eye = new Vector3f((float) (cameraPos.x - lancePos.x), (float) (cameraPos.y - lancePos.y),
                (float) (cameraPos.z - lancePos.z));
        if (lance.trail.size() > 1) {
            trail(poseStack.last().pose(), buffer.getBuffer(DarkSlayerRender.glowType()), lance.trail, lancePos, eye,
                    lance.isWhipping() ? WHIP_TRAIL_WIDTH : TRAIL_WIDTH);
        }

        poseStack.pushPose();
        float yaw = Mth.lerp(partialTicks, lance.yRotO, lance.getYRot());
        float pitch = Mth.lerp(partialTicks, lance.xRotO, lance.getXRot());
        float forming = -1.0f;
        if ((lance.state() == SkyLanceEntity.LATCHED || lance.state() == SkyLanceEntity.PINNED)
                && lance.latchedTarget() instanceof LivingEntity target) {
            // Presa: no meio do corpo do alvo como ele está neste quadro, girando junto com o corpo dele
            Vec3 center = target.getPosition(partialTicks).add(0.0, target.getBbHeight() * 0.5, 0.0);
            translate(poseStack, center.subtract(lancePos));
            yaw = lance.relativeYaw() - Mth.rotLerp(partialTicks, target.yBodyRotO, target.yBodyRot);
            pitch = lance.getXRot();
        } else if (lance.state() == SkyLanceEntity.MANIFEST && lance.getOwner() instanceof Player owner) {
            // Se formando: acima do ombro dela como ela está neste quadro, apontada para onde ela olha
            float ownerYaw = owner.getViewYRot(partialTicks);
            Vec3 hand = SkyLanceEntity.handAbove(owner.getEyePosition(partialTicks), ownerYaw);
            translate(poseStack, hand.subtract(lancePos));
            yaw = -ownerYaw;
            pitch = -owner.getViewXRot(partialTicks);
            forming = Math.min(1.0f, (lance.tickCount + partialTicks) / SkyLanceEntity.MANIFEST_TICKS);
        } else {
            poseStack.translate(0.0, lance.getBbHeight() / 2.0, 0.0);
        }
        poseStack.mulPose(Axis.YP.rotationDegrees(yaw - 90.0f));
        poseStack.mulPose(Axis.ZP.rotationDegrees(pitch));
        // O modelo fica em pé, com a ponta para cima: -90° a deixa apontada para a frente
        poseStack.mulPose(Axis.ZP.rotationDegrees(-90.0f));
        float scale = SCALE * lance.scale();
        poseStack.scale(scale, scale, scale);
        poseStack.translate(-CENTER_X / 16.0f, -CENTER_Y / 16.0f, -CENTER_Z / 16.0f);
        BakedModel model = Minecraft.getInstance().getModelManager().getModel(MODEL);
        if (forming < 0.0f) {
            drawModel(model, poseStack.last(), buffer.getBuffer(SOLID), 1.0f);
        } else {
            drawModel(model, poseStack.last(), buffer.getBuffer(FADING), forming);
            runningLight(poseStack.last().pose(), buffer.getBuffer(DarkSlayerRender.glowType()), forming);
        }
        poseStack.popPose();
        super.render(lance, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    private static void translate(PoseStack poseStack, Vec3 offset) {
        poseStack.translate(offset.x, offset.y, offset.z);
    }

    private static void drawModel(BakedModel model, PoseStack.Pose pose, VertexConsumer consumer, float alpha) {
        RandomSource random = RandomSource.create(42L);
        for (Direction direction : Direction.values()) {
            random.setSeed(42L);
            for (BakedQuad quad : model.getQuads(null, direction, random)) {
                consumer.putBulkData(pose, quad, 1.0f, 1.0f, 1.0f, alpha, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
            }
        }
        random.setSeed(42L);
        for (BakedQuad quad : model.getQuads(null, null, random)) {
            consumer.putBulkData(pose, quad, 1.0f, 1.0f, 1.0f, alpha, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        }
    }

    // A luz dourada correndo da ponta ao cabo (no espaço do modelo, em pixels / 16): um ponto forte onde ela está e um
    // brilho mais fraco no trecho que ela já percorreu
    private static void runningLight(Matrix4f pose, VertexConsumer glow, float progress) {
        float x = CENTER_X / 16.0f;
        float z = CENTER_Z / 16.0f;
        float top = TIP_Y / 16.0f;
        float head = Mth.lerp(progress, top, BUTT_Y / 16.0f);
        DarkSlayerRender.sphere(pose, glow, new Vector3f(x, head, z), 0.16f, 6, 10, SkybornFx.WARM, 0.9f);
        DarkSlayerRender.sphere(pose, glow, new Vector3f(x, head, z), 0.3f, 6, 10, SkybornFx.GOLD, 0.35f);
        for (float y = top; y > head; y -= 0.1f) {
            DarkSlayerRender.sphere(pose, glow, new Vector3f(x, y, z), 0.07f, 4, 6, SkybornFx.GOLD, 0.25f);
        }
    }

    // O rastro de luz (as posições ficam na própria lança, só no cliente), afinando e se apagando para trás
    private static void trail(Matrix4f pose, VertexConsumer glow, List<Vec3> trail, Vec3 lancePos, Vector3f eye,
                              float width) {
        int count = trail.size();
        for (int i = 0; i + 1 < count; i++) {
            Vec3 a = trail.get(i).subtract(lancePos);
            Vec3 b = trail.get(i + 1).subtract(lancePos);
            float near = 1.0f - (float) i / count;
            float far = 1.0f - (float) (i + 1) / count;
            DarkSlayerRender.ribbon(pose, glow, new Vector3f((float) a.x, (float) a.y, (float) a.z),
                    new Vector3f((float) b.x, (float) b.y, (float) b.z), eye, width * near, width * far,
                    SkybornFx.WARM, 0.6f * near, SkybornFx.GOLD, 0.6f * far);
        }
    }

    @Override
    public boolean shouldRender(SkyLanceEntity lance, Frustum frustum, double x, double y, double z) {
        return true;
    }

    @Override
    public ResourceLocation getTextureLocation(SkyLanceEntity lance) {
        return WHITE;
    }
}
