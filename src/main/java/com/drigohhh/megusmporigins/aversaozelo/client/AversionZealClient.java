package com.drigohhh.megusmporigins.aversaozelo.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.aversaozelo.AversionZeal;
import com.drigohhh.megusmporigins.aversaozelo.StoredHearts;
import com.drigohhh.megusmporigins.client.HudBars;
import com.drigohhh.megusmporigins.entity.aversaozelo.ChainEntity;
import com.drigohhh.megusmporigins.network.AversionFlingPayload;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;

// Aversão e Zelo, lado do cliente:
// - as correntes, desenhadas para todos com a textura da corrente de bloco tingida (a Aversão vermelho-sangue, o Zelo
//   dourado) e brilhando no escuro: do braço do dono (o direito para a Aversão, o esquerdo para o Zelo, como a linha da
//   vara de pesca) até a ponta ou até o alvo preso. O Zelo preso no próprio dono e as duas na Proteção de Corrente
//   (FLAG_GUARD) aparecem enroladas no corpo;
// - a barra de corações guardados acima da fome (vermelha; pulsando na sede de sangue), com "guardados/limite" à
//   direita dela (à esquerda, o texto comprido ficava em cima da vida);
// - a barra de carga embaixo da mira enquanto uma corrente carrega, com o alcance atual;
// - com a Aversão presa, o clique de ataque não ataca: arremessa o alvo (AversionFlingPayload).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class AversionZealClient {
    private static final ResourceLocation CHAIN_TEXTURE = ResourceLocation.withDefaultNamespace("textures/block/chain.png");
    // Cada fita da corrente tem 3 pixels da textura de largura; uma repetição da textura (16 pixels) na mesma escala
    private static final float WIDTH = 0.24f;
    private static final float TEXTURE_LENGTH = WIDTH / 3f * 16f;
    private static final float PLANE_A_U0 = 0f;
    private static final float PLANE_A_U1 = 3f / 16f;
    private static final float PLANE_B_U0 = 3f / 16f;
    private static final float PLANE_B_U1 = 6f / 16f;
    // A textura é cinza: o tom multiplica por ela
    private static final int AVERSION_TINT = 0xFF4A58;
    private static final int ZEAL_TINT = 0xFFD86B;
    // O braço (fora da primeira pessoa): de lado, um pouco à frente e abaixo dos olhos
    private static final double ARM_SIDE = 0.36;
    private static final double ARM_FORWARD = 0.25;
    private static final double ARM_DOWN = 0.7;
    // Enrolada no corpo: voltas, pontos por volta e o giro
    private static final float SELF_TURNS = 2.0f;
    private static final float GUARD_TURNS = 2.5f;
    private static final int POINTS_PER_TURN = 14;
    private static final float SPIN_SPEED = 0.12f;
    private static final float WRAP_MARGIN = 0.18f;

    private static final ResourceLocation HEARTS_LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "stored_hearts");
    private static final ResourceLocation CHARGE_LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "chain_charge");
    private static final int BAR_COLOR = 0xFF9E1328;
    private static final int BAR_SHINE = 0xFFE0475C;
    private static final int THIRST_COLOR = 0xFFFF1F3A;
    private static final int THIRST_SHINE = 0xFFFF8A96;
    private static final int LABEL_COLOR = 0xFFE36A7A;
    private static final float PULSE_SPEED = 0.45f;
    private static final int CHARGE_WIDTH = 60;
    private static final int CHARGE_HEIGHT = 3;
    private static final int AVERSION_CHARGE_COLOR = 0xFFD12A44;
    private static final int ZEAL_CHARGE_COLOR = 0xFFFFC94A;

    // gameTime em que a carga atual começou (-1 = sem carga)
    private static long chargeStart = -1L;

    private AversionZealClient() {}

    // ===== O clique de ataque com a Aversão presa =====

    @SubscribeEvent
    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (!event.isAttack() || me == null || !AversionZeal.isAversaoZelo(me) || !aversionLatched(me)) {
            return;
        }
        event.setCanceled(true);
        event.setSwingHand(true);
        PacketDistributor.sendToServer(AversionFlingPayload.INSTANCE);
    }

    private static boolean aversionLatched(LocalPlayer me) {
        for (Entity entity : me.clientLevel.entitiesForRendering()) {
            if (entity instanceof ChainEntity chain && chain.kind() == ChainEntity.AVERSION && chain.isLatched()
                    && chain.ownerNetworkId() == me.getId()) {
                return true;
            }
        }
        return false;
    }

    // ===== As correntes =====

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
        RenderType type = RenderType.entityCutoutNoCull(CHAIN_TEXTURE);
        VertexConsumer consumer = null;
        PoseStack.Pose pose = poseStack.last();
        float time = level.getGameTime() + partialTick;
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof ChainEntity chain) {
                if (!(level.getEntity(chain.ownerNetworkId()) instanceof Player owner)) {
                    continue;
                }
                consumer = consumer != null ? consumer : buffers.getBuffer(type);
                renderChain(consumer, pose, cameraPos, camera, chain, owner, partialTick, time);
            } else if (entity instanceof Player player && AversionZeal.hasFlag(player, AversionZeal.FLAG_GUARD)) {
                consumer = consumer != null ? consumer : buffers.getBuffer(type);
                wrap(consumer, pose, cameraPos, player, partialTick, time, 0f, GUARD_TURNS, AVERSION_TINT);
                wrap(consumer, pose, cameraPos, player, partialTick, time, Mth.PI, GUARD_TURNS, ZEAL_TINT);
            }
        }
        if (consumer != null) {
            buffers.endBatch(type);
        }
    }

    private static void renderChain(VertexConsumer consumer, PoseStack.Pose pose, Vec3 cameraPos, Camera camera,
                                    ChainEntity chain, Player owner, float partialTick, float time) {
        boolean aversion = chain.kind() == ChainEntity.AVERSION;
        int tint = aversion ? AVERSION_TINT : ZEAL_TINT;
        Entity target = chain.isLatched() ? owner.level().getEntity(chain.targetNetworkId()) : null;
        if (target == owner) {
            wrap(consumer, pose, cameraPos, owner, partialTick, time, 0f, SELF_TURNS, tint);
            return;
        }
        Vec3 hand = handPos(owner, aversion ? 1 : -1, partialTick, camera);
        Vec3 tip = target != null
                ? target.getPosition(partialTick).add(0, target.getBbHeight() * 0.5, 0)
                : chain.getPosition(partialTick);
        segment(consumer, pose, hand.subtract(cameraPos), tip.subtract(cameraPos), tint, 0f);
    }

    // Onde a corrente sai do braço (side 1 = direito, -1 = esquerdo); na primeira pessoa, do canto da tela, como a linha
    // da vara de pesca
    public static Vec3 handPos(Player player, int side, float partialTick, Camera camera) {
        Minecraft minecraft = Minecraft.getInstance();
        if (player == minecraft.player && minecraft.options.getCameraType().isFirstPerson()) {
            double fovScale = 960.0 / minecraft.options.fov().get().intValue();
            Vec3 offset = camera.getNearPlane().getPointOnPlane(side * 0.525f, -0.1f).scale(fovScale);
            return player.getEyePosition(partialTick).add(offset);
        }
        float yaw = Mth.lerp(partialTick, player.yBodyRotO, player.yBodyRot) * Mth.DEG_TO_RAD;
        double sin = Mth.sin(yaw);
        double cos = Mth.cos(yaw);
        float scale = player.getScale();
        double sideways = side * ARM_SIDE * scale;
        double forward = ARM_FORWARD * scale;
        double down = (ARM_DOWN + (player.isCrouching() ? 0.2 : 0.0)) * scale;
        return player.getEyePosition(partialTick).add(-cos * sideways - sin * forward, -down, -sin * sideways + cos * forward);
    }

    // A corrente enrolada no corpo, da cintura para baixo até a altura do peito, girando devagar (também o alvo amarrado
    // pelo Paradeiro dos Sonhos da Skyborn, com a corrente branca, SkybornClient)
    public static void wrap(VertexConsumer consumer, PoseStack.Pose pose, Vec3 cameraPos, Entity around,
                             float partialTick, float time, float phase, float turns, int tint) {
        Vec3 base = around.getPosition(partialTick).subtract(cameraPos);
        float radius = around.getBbWidth() * 0.5f + WRAP_MARGIN;
        float bottom = 0.15f;
        float top = around.getBbHeight() * 0.75f;
        int points = Math.round(turns * POINTS_PER_TURN);
        Vec3 previous = null;
        float v = 0f;
        for (int i = 0; i <= points; i++) {
            float t = (float) i / points;
            float angle = phase + t * turns * Mth.TWO_PI + time * SPIN_SPEED;
            Vec3 point = base.add(Mth.cos(angle) * radius, Mth.lerp(t, bottom, top), Mth.sin(angle) * radius);
            if (previous != null) {
                v = segment(consumer, pose, previous, point, tint, v);
            }
            previous = point;
        }
    }

    // Um trecho reto de corrente (posições relativas à câmera): duas fitas cruzadas, como a corrente de bloco, com a
    // textura repetindo ao longo do trecho. Devolve onde a textura parou, para o próximo trecho continuar dali.
    public static float segment(VertexConsumer consumer, PoseStack.Pose pose, Vec3 from, Vec3 to, int tint, float vStart) {
        Vec3 delta = to.subtract(from);
        double length = delta.length();
        if (length < 1.0E-4) {
            return vStart;
        }
        Vec3 dir = delta.scale(1.0 / length);
        Vec3 sideA = (Math.abs(dir.y) < 0.99 ? dir.cross(new Vec3(0, 1, 0)) : dir.cross(new Vec3(1, 0, 0))).normalize();
        Vec3 sideB = dir.cross(sideA).normalize();
        int red = tint >> 16 & 0xFF;
        int green = tint >> 8 & 0xFF;
        int blue = tint & 0xFF;
        double done = 0.0;
        float v = vStart;
        while (done < length - 1.0E-4) {
            double piece = Math.min(length - done, (1.0f - v) * TEXTURE_LENGTH);
            Vec3 a = from.add(dir.scale(done));
            Vec3 b = from.add(dir.scale(done + piece));
            float v2 = v + (float) (piece / TEXTURE_LENGTH);
            quad(consumer, pose, a, b, sideA, sideB, PLANE_A_U0, PLANE_A_U1, v, v2, red, green, blue);
            quad(consumer, pose, a, b, sideB, sideA, PLANE_B_U0, PLANE_B_U1, v, v2, red, green, blue);
            done += piece;
            v = v2 >= 1.0f - 1.0E-4f ? 0f : v2;
        }
        return v;
    }

    private static void quad(VertexConsumer consumer, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 side, Vec3 normal,
                             float u0, float u1, float v0, float v1, int red, int green, int blue) {
        Vec3 half = side.scale(WIDTH / 2.0);
        vertex(consumer, pose, a.subtract(half), u0, v0, normal, red, green, blue);
        vertex(consumer, pose, a.add(half), u1, v0, normal, red, green, blue);
        vertex(consumer, pose, b.add(half), u1, v1, normal, red, green, blue);
        vertex(consumer, pose, b.subtract(half), u0, v1, normal, red, green, blue);
    }

    private static void vertex(VertexConsumer consumer, PoseStack.Pose pose, Vec3 position, float u, float v, Vec3 normal,
                               int red, int green, int blue) {
        consumer.addVertex(pose, (float) position.x, (float) position.y, (float) position.z)
                .setColor(red, green, blue, 255)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
    }

    // ===== As barras =====

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        boolean charging = me != null && minecraft.level != null && (AversionZeal.hasFlag(me, AversionZeal.FLAG_CHARGING_AVERSION)
                || AversionZeal.hasFlag(me, AversionZeal.FLAG_CHARGING_ZEAL));
        if (!charging) {
            chargeStart = -1L;
        } else if (chargeStart < 0L) {
            chargeStart = minecraft.level.getGameTime();
        }
    }

    // Os corações guardados logo depois da fome, como as barras de Piche e de Higgs (cada origem só tem uma delas)
    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.FOOD_LEVEL, HEARTS_LAYER, AversionZealClient::renderHearts);
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, CHARGE_LAYER, AversionZealClient::renderCharge);
    }

    private static void renderHearts(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (me == null || minecraft.options.hideGui || !AversionZeal.isAversaoZelo(me)) {
            return;
        }
        double stored = StoredHearts.stored(me);
        double limit = Math.max(1.0, StoredHearts.limit(me));
        int color = BAR_COLOR;
        int shine = BAR_SHINE;
        if (AversionZeal.hasFlag(me, AversionZeal.FLAG_THIRSTY)) {
            float time = me.tickCount + deltaTracker.getGameTimeDeltaPartialTick(true);
            float pulse = (Mth.sin(time * PULSE_SPEED) + 1.0f) / 2.0f;
            color = HudBars.mix(BAR_COLOR, THIRST_COLOR, pulse);
            shine = HudBars.mix(BAR_SHINE, THIRST_SHINE, pulse);
        }
        String label = StoredHearts.formatNumber(stored / 2.0) + "/" + StoredHearts.formatNumber(limit / 2.0);
        HudBars.drawAboveFood(graphics, stored / limit, color, shine, label, LABEL_COLOR, true);
    }

    // Embaixo da mira: enche em 1,5s, com o alcance que a corrente vai ter
    private static void renderCharge(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (me == null || minecraft.level == null || minecraft.options.hideGui || chargeStart < 0L) {
            return;
        }
        boolean aversion = AversionZeal.hasFlag(me, AversionZeal.FLAG_CHARGING_AVERSION);
        float elapsed = minecraft.level.getGameTime() - chargeStart + deltaTracker.getGameTimeDeltaPartialTick(false);
        float progress = Math.clamp(elapsed / AversionZeal.CHARGE_TICKS, 0f, 1f);
        double range = aversion
                ? Mth.lerp(progress, AversionZeal.AVERSION_MIN_RANGE, AversionZeal.AVERSION_MAX_RANGE)
                : Mth.lerp(progress, AversionZeal.ZEAL_MIN_RANGE, AversionZeal.ZEAL_MAX_RANGE);
        int color = aversion ? AVERSION_CHARGE_COLOR : ZEAL_CHARGE_COLOR;
        int x = graphics.guiWidth() / 2 - CHARGE_WIDTH / 2;
        int y = graphics.guiHeight() / 2 + 12;
        graphics.fill(x - 1, y - 1, x + CHARGE_WIDTH + 1, y + CHARGE_HEIGHT + 1, 0xAA000000);
        graphics.fill(x, y, x + Math.round(CHARGE_WIDTH * progress), y + CHARGE_HEIGHT, color);
        graphics.drawCenteredString(minecraft.font, (int) Math.round(range) + " blocos", graphics.guiWidth() / 2,
                y + CHARGE_HEIGHT + 3, progress >= 1f ? 0xFFFFFFFF : color);
    }
}
