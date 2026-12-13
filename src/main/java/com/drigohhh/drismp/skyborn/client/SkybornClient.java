package com.drigohhh.drismp.skyborn.client;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.aversaozelo.client.AversionZealClient;
import com.drigohhh.drismp.entity.skyborn.SkyLanceEntity;
import com.drigohhh.drismp.phantomfantasia.client.MindlessDungeonClient;
import com.drigohhh.drismp.registry.skyborn.SkybornRegistry;
import com.drigohhh.drismp.skyborn.WhiteFire;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.FlameParticle;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.Material;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Vector3f;

// Skyborn, lado do cliente:
// - os desenhos do sol (SunOrbRenderer), da lança branca (SkyLanceRenderer) e da bolha do Ultimato
//   (UltimatumBubbleRenderer), e a chama branca (o FlameParticle vanilla com a textura particle/white_flame);
// - os braços erguidos enquanto canaliza o Segundo Sol (a mesma pose do Mindless Dungeon do Phantom Fantasia);
// - a corrente branca do Paradeiro dos Sonhos, da mão dela até a lança (o mesmo desenho das correntes do Aversão e Zelo,
//   com a textura branca lisa do vanilla), com faíscas douradas de leve;
// - a chama branca de quem queima com fogo branco (WhiteFire): no corpo, para todos (a mesma conta da chama vanilla,
//   EntityRenderDispatcher.renderFlame, com as texturas block/white_fire_0 e _1), e na tela dele em primeira pessoa;
// - atordoado (Stun): os comandos de movimento, ataque e uso ficam presos.
@EventBusSubscriber(modid = DriSMP.MODID, value = Dist.CLIENT)
public final class SkybornClient {
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    private static final Material FIRE_0 = new Material(InventoryMenu.BLOCK_ATLAS,
            ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "block/white_fire_0"));
    private static final Material FIRE_1 = new Material(InventoryMenu.BLOCK_ATLAS,
            ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "block/white_fire_1"));
    private static final ResourceLocation FIRE_OVERLAY = ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "white_fire_overlay");
    private static final int CHAIN_TINT = 0xFFFFFF;
    private static final DustParticleOptions GOLD = new DustParticleOptions(new Vector3f(1.0f, 0.82f, 0.32f), 0.6f);

    private SkybornClient() {}

    // ===== Registros =====

    @SubscribeEvent
    public static void registerEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(SkybornRegistry.SUN_ORB.get(), SunOrbRenderer::new);
        event.registerEntityRenderer(SkybornRegistry.SKY_LANCE.get(), SkyLanceRenderer::new);
        event.registerEntityRenderer(SkybornRegistry.ULTIMATUM_BUBBLE.get(), UltimatumBubbleRenderer::new);
    }

    // O modelo da lança não tem item: é carregado avulso
    @SubscribeEvent
    public static void registerModels(ModelEvent.RegisterAdditional event) {
        event.register(SkyLanceRenderer.MODEL);
    }

    @SubscribeEvent
    public static void registerParticles(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(SkybornRegistry.WHITE_FLAME.get(), FlameParticle.Provider::new);
    }

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, FIRE_OVERLAY, SkybornClient::renderFireOverlay);
    }

    // ===== Os braços erguidos do Segundo Sol =====

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        Player player = event.getEntity();
        if (player.getAttributeValue(SkybornRegistry.SUN_CASTING) <= 0) {
            return;
        }
        PlayerModel<AbstractClientPlayer> model = event.getRenderer().getModel();
        HumanoidModel.ArmPose pose = MindlessDungeonClient.SPELLCASTING_POSE.getValue();
        model.rightArmPose = pose;
        model.leftArmPose = pose;
    }

    // ===== A corrente do Paradeiro dos Sonhos =====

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
        Camera camera = event.getCamera();
        Vec3 cameraPos = camera.getPosition();
        PoseStack poseStack = event.getPoseStack() != null ? event.getPoseStack() : new PoseStack();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        RenderType type = RenderType.entityCutoutNoCull(WHITE);
        VertexConsumer consumer = null;
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof SkyLanceEntity lance) || lance.state() == SkyLanceEntity.VISUAL
                    || !(lance.getOwner() instanceof Player owner)) {
                continue;
            }
            consumer = consumer != null ? consumer : buffers.getBuffer(type);
            Vec3 hand = AversionZealClient.handPos(owner, 1, partialTick, camera);
            AversionZealClient.segment(consumer, poseStack.last(), hand.subtract(cameraPos),
                    tip(lance, partialTick).subtract(cameraPos), CHAIN_TINT, 0f);
        }
        if (consumer != null) {
            buffers.endBatch(type);
        }
    }

    // A ponta da corrente: o meio do corpo de quem está preso, ou a própria lança voando
    private static Vec3 tip(SkyLanceEntity lance, float partialTick) {
        Entity target = lance.latchedTarget();
        if (target != null) {
            return target.getPosition(partialTick).add(0.0, target.getBbHeight() * 0.5, 0.0);
        }
        return lance.getPosition(partialTick).add(0.0, lance.getBbHeight() * 0.5, 0.0);
    }

    // As faíscas douradas ao longo da corrente
    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.isPaused()) {
            return;
        }
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof SkyLanceEntity lance && lance.state() != SkyLanceEntity.VISUAL
                    && lance.getOwner() instanceof Player owner && level.random.nextInt(3) == 0) {
                Vec3 from = owner.position().add(0.0, owner.getBbHeight() * 0.6, 0.0);
                Vec3 at = from.lerp(tip(lance, 1.0f), level.random.nextDouble());
                level.addParticle(GOLD, at.x, at.y, at.z, 0.0, 0.0, 0.0);
            }
        }
    }

    // ===== A chama branca =====

    // No corpo de quem queima com fogo branco (fora a própria pessoa em primeira pessoa, que não vê o próprio corpo)
    @SubscribeEvent
    public static void onRenderLiving(RenderLivingEvent.Post<?, ?> event) {
        LivingEntity entity = event.getEntity();
        if (!WhiteFire.clientView().contains(entity.getId()) || entity.isSpectator()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (entity == minecraft.player && minecraft.options.getCameraType().isFirstPerson()) {
            return;
        }
        renderFlame(event.getPoseStack(), event.getMultiBufferSource(), entity,
                minecraft.gameRenderer.getMainCamera().getYRot());
    }

    // A mesma conta do EntityRenderDispatcher.renderFlame do vanilla, com as texturas do fogo branco
    private static void renderFlame(PoseStack poseStack, MultiBufferSource buffer, Entity entity, float cameraYaw) {
        TextureAtlasSprite sprite0 = FIRE_0.sprite();
        TextureAtlasSprite sprite1 = FIRE_1.sprite();
        poseStack.pushPose();
        float scale = entity.getBbWidth() * 1.4f;
        poseStack.scale(scale, scale, scale);
        float half = 0.5f;
        float height = entity.getBbHeight() / scale;
        float lowered = 0.0f;
        poseStack.mulPose(Axis.YP.rotationDegrees(-cameraYaw));
        poseStack.translate(0.0f, 0.0f, 0.3f - (float) ((int) height) * 0.02f);
        float depth = 0.0f;
        int layer = 0;
        VertexConsumer consumer = buffer.getBuffer(Sheets.cutoutBlockSheet());
        PoseStack.Pose pose = poseStack.last();
        while (height > 0.0f) {
            TextureAtlasSprite sprite = layer % 2 == 0 ? sprite0 : sprite1;
            float u0 = sprite.getU0();
            float v0 = sprite.getV0();
            float u1 = sprite.getU1();
            float v1 = sprite.getV1();
            if (layer / 2 % 2 == 0) {
                float swap = u1;
                u1 = u0;
                u0 = swap;
            }
            fireVertex(pose, consumer, half, -lowered, depth, u1, v1);
            fireVertex(pose, consumer, -half, -lowered, depth, u0, v1);
            fireVertex(pose, consumer, -half, 1.4f - lowered, depth, u0, v0);
            fireVertex(pose, consumer, half, 1.4f - lowered, depth, u1, v0);
            height -= 0.45f;
            lowered -= 0.45f;
            half *= 0.9f;
            depth += 0.03f;
            layer++;
        }
        poseStack.popPose();
    }

    private static void fireVertex(PoseStack.Pose pose, VertexConsumer consumer, float x, float y, float z, float u, float v) {
        consumer.addVertex(pose, x, y, z)
                .setColor(-1)
                .setUv(u, v)
                .setUv1(0, 10)
                .setLight(240)
                .setNormal(pose, 0.0f, 1.0f, 0.0f);
    }

    // Na tela de quem queima, em primeira pessoa: as chamas brancas subindo dos cantos de baixo (no lugar do fogo vanilla,
    // que fica apagado para ele)
    private static void renderFireOverlay(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (me == null || me.isSpectator() || !minecraft.options.getCameraType().isFirstPerson()
                || !WhiteFire.clientView().contains(me.getId())) {
            return;
        }
        TextureAtlasSprite sprite = FIRE_1.sprite();
        int size = graphics.guiHeight() / 2;
        int y = graphics.guiHeight() - size + size / 6;
        RenderSystem.enableBlend();
        graphics.setColor(1.0f, 1.0f, 1.0f, 0.9f);
        graphics.blit(graphics.guiWidth() / 2 - size - size / 4, y, 0, size, size, sprite);
        graphics.blit(graphics.guiWidth() / 2 + size / 4, y, 0, size, size, sprite);
        graphics.setColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.disableBlend();
    }

    // ===== Atordoado =====

    private static boolean isStunned(LocalPlayer me) {
        return me.getAttributeValue(SkybornRegistry.STUNNED) > 0;
    }

    // LOWEST: depois de quem mexe nos comandos (o WASD embaralhado do Clown Town), zera tudo
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!(event.getEntity() instanceof LocalPlayer me) || me != Minecraft.getInstance().player || !isStunned(me)) {
            return;
        }
        Input input = event.getInput();
        input.up = false;
        input.down = false;
        input.left = false;
        input.right = false;
        input.jumping = false;
        input.shiftKeyDown = false;
        input.forwardImpulse = 0.0f;
        input.leftImpulse = 0.0f;
    }

    @SubscribeEvent
    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me != null && isStunned(me)) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        WhiteFire.clearClient();
    }
}
