package com.drigohhh.megusmporigins.maskeman.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.maskeman.Lasso;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

// O laço do Covarde, lado do cliente:
// - laçado, o próprio jogador não anda, não agacha nem ataca ou usa nada; só o espaço passa, para a fuga (Lasso). Ele é
//   puxado aqui mesmo, porque é o cliente que move o próprio jogador;
// - a corda é desenhada para todos como a do Laço vanilla (mesma largura, curva e luz), na cor âmbar, de quem foi
//   laçado (atributo megusmp_origins:lassoed_by) até a mão de quem segura. As partículas da mesma cor vêm do servidor.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class LassoClient {
    private static final float ROPE_WIDTH = 0.025F;
    private static final int ROPE_SEGMENTS = 24;
    // Os gomos da corda alternam entre a cor cheia e um tom mais escuro, como no Laço vanilla
    private static final float DARK_SHADE = 0.7F;
    private static final float RED = (Lasso.ROPE_COLOR >> 16 & 0xFF) / 255.0F;
    private static final float GREEN = (Lasso.ROPE_COLOR >> 8 & 0xFF) / 255.0F;
    private static final float BLUE = (Lasso.ROPE_COLOR & 0xFF) / 255.0F;

    private LassoClient() {}

    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!(event.getEntity() instanceof LocalPlayer me) || !Lasso.isLassoed(me)) {
            return;
        }
        Input input = event.getInput();
        input.forwardImpulse = 0;
        input.leftImpulse = 0;
        input.up = false;
        input.down = false;
        input.left = false;
        input.right = false;
        input.shiftKeyDown = false;
        Entity holder = me.level().getEntity(Lasso.holderId(me));
        if (holder != null) {
            double distance = me.distanceTo(holder);
            if (distance > Lasso.SLACK) {
                me.setDeltaMovement(Lasso.pull(me.getDeltaMovement(), me, holder, distance));
            }
        }
    }

    @SubscribeEvent
    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me != null && Lasso.isLassoed(me)) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    // ===== A corda =====

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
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
        boolean drew = false;
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof LivingEntity target && Lasso.isLassoed(target)) {
                Entity holder = level.getEntity(Lasso.holderId(target));
                if (holder != null) {
                    renderRope(level, poseStack, buffers, camera, target, holder, partialTick);
                    drew = true;
                }
            }
        }
        if (drew) {
            buffers.endBatch(RenderType.leash());
        }
    }

    // O mesmo desenho de EntityRenderer.renderLeash: duas fitas cruzadas de 24 gomos, do laçado até a mão de quem segura
    private static void renderRope(ClientLevel level, PoseStack poseStack, MultiBufferSource buffers, Vec3 camera,
                                   LivingEntity target, Entity holder, float partialTick) {
        Vec3 start = Lasso.ropeStart(target, partialTick);
        Vec3 end = holder.getRopeHoldPosition(partialTick);
        float dx = (float) (end.x - start.x);
        float dy = (float) (end.y - start.y);
        float dz = (float) (end.z - start.z);
        float horizontal = Math.max(dx * dx + dz * dz, 1.0E-6F);
        float side = Mth.invSqrt(horizontal) * ROPE_WIDTH / 2.0F;
        float sideX = dz * side;
        float sideZ = dx * side;

        BlockPos targetPos = BlockPos.containing(target.getEyePosition(partialTick));
        BlockPos holderPos = BlockPos.containing(holder.getEyePosition(partialTick));
        int targetBlock = target.isOnFire() ? 15 : level.getBrightness(LightLayer.BLOCK, targetPos);
        int holderBlock = holder.isOnFire() ? 15 : level.getBrightness(LightLayer.BLOCK, holderPos);
        int targetSky = level.getBrightness(LightLayer.SKY, targetPos);
        int holderSky = level.getBrightness(LightLayer.SKY, holderPos);

        poseStack.pushPose();
        poseStack.translate(start.x - camera.x, start.y - camera.y, start.z - camera.z);
        VertexConsumer consumer = buffers.getBuffer(RenderType.leash());
        Matrix4f pose = poseStack.last().pose();
        for (int i = 0; i <= ROPE_SEGMENTS; i++) {
            addVertexPair(consumer, pose, dx, dy, dz, targetBlock, holderBlock, targetSky, holderSky, ROPE_WIDTH, ROPE_WIDTH,
                    sideX, sideZ, i, false);
        }
        for (int i = ROPE_SEGMENTS; i >= 0; i--) {
            addVertexPair(consumer, pose, dx, dy, dz, targetBlock, holderBlock, targetSky, holderSky, ROPE_WIDTH, 0.0F,
                    sideX, sideZ, i, true);
        }
        poseStack.popPose();
    }

    private static void addVertexPair(VertexConsumer consumer, Matrix4f pose, float dx, float dy, float dz, int targetBlock,
                                      int holderBlock, int targetSky, int holderSky, float yOffset, float lift,
                                      float sideX, float sideZ, int index, boolean reverse) {
        float t = (float) index / ROPE_SEGMENTS;
        int light = LightTexture.pack((int) Mth.lerp(t, targetBlock, holderBlock), (int) Mth.lerp(t, targetSky, holderSky));
        float shade = index % 2 == (reverse ? 1 : 0) ? DARK_SHADE : 1.0F;
        float x = dx * t;
        float y = Lasso.sag(dy, t);
        float z = dz * t;
        consumer.addVertex(pose, x - sideX, y + lift, z + sideZ).setColor(RED * shade, GREEN * shade, BLUE * shade, 1.0F).setLight(light);
        consumer.addVertex(pose, x + sideX, y + yOffset - lift, z - sideZ).setColor(RED * shade, GREEN * shade, BLUE * shade, 1.0F).setLight(light);
    }
}
