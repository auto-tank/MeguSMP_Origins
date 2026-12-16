package com.drigohhh.megusmporigins.darkslayer.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.network.AfterimagePayload;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

// A imagem residual do Dark Slayer (AfterimagePayload): o jogador como ele estava, parado no lugar de onde saiu, em
// azul translúcido e brilhante (com a pele dele tingida), num passo de corrida, se apagando em meio segundo
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class Afterimages {
    private static final int LIFETIME = 10;
    private static final int MAX_GHOSTS = 32;
    private static final float ALPHA = 0.6f;

    private record Ghost(int entityId, double x, double y, double z, float bodyYaw, float headYaw, float pitch,
                         long start) {}

    private static final List<Ghost> GHOSTS = new ArrayList<>();

    private Afterimages() {}

    public static void add(AfterimagePayload payload) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        if (GHOSTS.size() >= MAX_GHOSTS) {
            GHOSTS.removeFirst();
        }
        GHOSTS.add(new Ghost(payload.entityId(), payload.x(), payload.y(), payload.z(), payload.bodyYaw(),
                payload.headYaw(), payload.pitch(), level.getGameTime()));
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().level == null) {
            GHOSTS.clear();
        }
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || GHOSTS.isEmpty()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) {
            return;
        }
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack() != null ? event.getPoseStack() : new PoseStack();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        long now = level.getGameTime();
        for (Iterator<Ghost> it = GHOSTS.iterator(); it.hasNext(); ) {
            Ghost ghost = it.next();
            float age = now - ghost.start() + partialTick;
            Entity entity = level.getEntity(ghost.entityId());
            if (age > LIFETIME || age < -1.0f || !(entity instanceof AbstractClientPlayer player)) {
                it.remove();
                continue;
            }
            EntityRenderer<? super AbstractClientPlayer> renderer = minecraft.getEntityRenderDispatcher().getRenderer(player);
            if (!(renderer instanceof PlayerRenderer playerRenderer)) {
                continue;
            }
            // Na primeira pessoa, a própria imagem só aparece depois que a câmera sai de dentro dela
            if (player == minecraft.player && minecraft.options.getCameraType().isFirstPerson()
                    && camera.distanceToSqr(ghost.x(), ghost.y() + player.getEyeHeight(), ghost.z()) < 1.0) {
                continue;
            }
            float fade = 1.0f - Mth.clamp(age / LIFETIME, 0.0f, 1.0f);
            render(poseStack, buffers, playerRenderer.getModel(), player, ghost, camera, fade * fade);
        }
    }

    private static void render(PoseStack poseStack, MultiBufferSource.BufferSource buffers,
                               PlayerModel<AbstractClientPlayer> model, AbstractClientPlayer player, Ghost ghost,
                               Vec3 camera, float fade) {
        pose(model, player, ghost);
        RenderType type = RenderType.entityTranslucentEmissive(player.getSkin().texture());
        VertexConsumer buffer = buffers.getBuffer(type);
        int color = FastColor.ARGB32.color(Math.round(ALPHA * fade * 255), 120, 210, 255);
        float scale = player.getScale() * 0.9375f;
        poseStack.pushPose();
        poseStack.translate(ghost.x() - camera.x, ghost.y() - camera.y, ghost.z() - camera.z);
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0f - ghost.bodyYaw()));
        poseStack.scale(-scale, -scale, scale);
        poseStack.translate(0.0f, -1.501f, 0.0f);
        model.renderToBuffer(poseStack, buffer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, color);
        poseStack.popPose();
        buffers.endBatch(type);
    }

    // Um passo de corrida, com os braços para trás e a cabeça como estava. O modelo é o mesmo do desenho do jogador
    // (PlayerRenderer), que refaz tudo antes de cada desenho normal.
    private static void pose(PlayerModel<AbstractClientPlayer> model, AbstractClientPlayer player, Ghost ghost) {
        model.setAllVisible(true);
        model.hat.visible = player.isModelPartShown(PlayerModelPart.HAT);
        model.jacket.visible = player.isModelPartShown(PlayerModelPart.JACKET);
        model.leftPants.visible = player.isModelPartShown(PlayerModelPart.LEFT_PANTS_LEG);
        model.rightPants.visible = player.isModelPartShown(PlayerModelPart.RIGHT_PANTS_LEG);
        model.leftSleeve.visible = player.isModelPartShown(PlayerModelPart.LEFT_SLEEVE);
        model.rightSleeve.visible = player.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE);
        model.young = false;
        model.crouching = false;
        model.riding = false;
        model.attackTime = 0.0f;
        model.swimAmount = 0.0f;
        model.leftArmPose = HumanoidModel.ArmPose.EMPTY;
        model.rightArmPose = HumanoidModel.ArmPose.EMPTY;
        for (ModelPart part : new ModelPart[]{model.head, model.hat, model.body, model.rightArm, model.leftArm,
                model.rightLeg, model.leftLeg}) {
            part.resetPose();
        }
        model.head.xRot = ghost.pitch() * Mth.DEG_TO_RAD;
        model.head.yRot = Mth.wrapDegrees(ghost.headYaw() - ghost.bodyYaw()) * Mth.DEG_TO_RAD;
        model.body.xRot = 0.15f;
        model.rightArm.xRot = 0.55f;
        model.rightArm.zRot = 0.18f;
        model.leftArm.xRot = 0.45f;
        model.leftArm.zRot = -0.18f;
        model.rightLeg.xRot = -0.55f;
        model.leftLeg.xRot = 0.6f;
        model.hat.copyFrom(model.head);
        model.jacket.copyFrom(model.body);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightPants.copyFrom(model.rightLeg);
        model.leftPants.copyFrom(model.leftLeg);
    }
}
