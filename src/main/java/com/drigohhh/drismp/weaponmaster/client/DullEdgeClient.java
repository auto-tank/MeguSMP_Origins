package com.drigohhh.drismp.weaponmaster.client;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.phantomfantasia.InsanityView;
import com.drigohhh.drismp.registry.weaponmaster.WeaponMasterRegistry;
import com.drigohhh.drismp.weaponmaster.Arsenal;
import com.drigohhh.drismp.weaponmaster.DullEdge;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

import java.util.ArrayList;
import java.util.List;

// Dull Edge, lado do cliente (o estado vem dos atributos sincronizados, ver DullEdge):
// - o medidor do dano guardado, logo abaixo da mira (como a barra da Insanidade do Third Eye Tango; se as duas
//   aparecerem juntas, esta fica embaixo): verde a partir de 4 corações, amarelo a partir de 6 e vermelho cheio (10);
// - as lâminas girando em volta de quem está protegido, com o modelo de cada arma, para todos verem (inclusive ele mesmo
//   em primeira pessoa, olhando para baixo).
@EventBusSubscriber(modid = DriSMP.MODID, value = Dist.CLIENT)
public final class DullEdgeClient {
    private static final ResourceLocation BAR_LAYER = ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "dull_edge_meter");
    private static final int BAR_WIDTH = 60;
    private static final int BAR_HEIGHT = 3;
    // A barra da Insanidade ocupa o mesmo lugar: com ela na tela, esta desce
    private static final int INSANITY_BAR_OFFSET = 6;
    private static final double MAX = WeaponMasterRegistry.DULL_EDGE_MAX_STORED;
    // Em pontos de vida: 4 corações, 6 corações e cheio (10)
    private static final double GREEN_FROM = 8.0;
    private static final double YELLOW_FROM = 12.0;
    private static final int EMPTY_TIER_COLOR = 0xFFE0E0E0;
    private static final int GREEN = 0xFF55DD55;
    private static final int YELLOW = 0xFFFFDD44;
    private static final int RED = 0xFFE03030;

    private static final double ORBIT_RADIUS = 1.1;
    private static final double ORBIT_HEIGHT = 1.0;
    private static final float ORBIT_SPEED = 0.15f;

    private DullEdgeClient() {}

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, BAR_LAYER, DullEdgeClient::renderBar);
    }

    // ===== O medidor =====

    private static void renderBar(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (me == null || minecraft.options.hideGui) {
            return;
        }
        double stored = DullEdge.stored(me);
        if (stored <= 0 && DullEdge.blades(me) == 0) {
            return;
        }
        int x = graphics.guiWidth() / 2 - BAR_WIDTH / 2;
        int y = graphics.guiHeight() / 2 + 12 + (InsanityView.value() > 0 ? INSANITY_BAR_OFFSET : 0);
        graphics.fill(x - 1, y - 1, x + BAR_WIDTH + 1, y + BAR_HEIGHT + 1, 0xAA000000);
        // A regra do vermelho pode passar do medidor cheio: a barra só enche
        graphics.fill(x, y, x + (int) Math.round(BAR_WIDTH * Math.min(stored, MAX) / MAX), y + BAR_HEIGHT, color(stored));
        // Marcas dos 4 e dos 6 corações
        for (double mark : new double[] {GREEN_FROM, YELLOW_FROM}) {
            int markX = x + (int) Math.round(BAR_WIDTH * mark / MAX);
            graphics.fill(markX, y, markX + 1, y + BAR_HEIGHT, 0x66000000);
        }
    }

    private static int color(double stored) {
        if (stored >= MAX) {
            return RED;
        }
        if (stored >= YELLOW_FROM) {
            return YELLOW;
        }
        return stored >= GREEN_FROM ? GREEN : EMPTY_TIER_COLOR;
    }

    // ===== As lâminas em volta =====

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
        for (AbstractClientPlayer player : level.players()) {
            int mask = DullEdge.blades(player);
            if (mask != 0) {
                renderBlades(minecraft, level, poseStack, buffers, camera, player, mask, partialTick);
                drew = true;
            }
        }
        if (drew) {
            buffers.endBatch();
        }
    }

    private static void renderBlades(Minecraft minecraft, ClientLevel level, PoseStack poseStack, MultiBufferSource buffers,
                                     Vec3 camera, AbstractClientPlayer player, int mask, float partialTick) {
        List<Arsenal> blades = new ArrayList<>();
        for (Arsenal weapon : Arsenal.values()) {
            if ((mask & weapon.bit()) != 0) {
                blades.add(weapon);
            }
        }
        double x = Mth.lerp(partialTick, player.xo, player.getX()) - camera.x;
        double y = Mth.lerp(partialTick, player.yo, player.getY()) - camera.y + ORBIT_HEIGHT;
        double z = Mth.lerp(partialTick, player.zo, player.getZ()) - camera.z;
        float time = player.tickCount + partialTick;
        int light = LevelRenderer.getLightColor(level, BlockPos.containing(player.getX(), player.getY() + ORBIT_HEIGHT, player.getZ()));
        for (int i = 0; i < blades.size(); i++) {
            float angle = time * ORBIT_SPEED + i * Mth.TWO_PI / blades.size();
            poseStack.pushPose();
            poseStack.translate(x + Mth.cos(angle) * ORBIT_RADIUS, y + Mth.sin(time * 0.1f + i) * 0.05, z + Mth.sin(angle) * ORBIT_RADIUS);
            // De lado para quem está no centro, com a ponta para cima (o desenho do item tem a ponta na diagonal). Sem
            // transformação de exibição: a do modo FIXED (a das molduras) gira o modelo 180° e a arma ficava invertida
            poseStack.mulPose(Axis.YP.rotation(-angle));
            poseStack.mulPose(Axis.ZP.rotationDegrees(45.0f));
            minecraft.getItemRenderer().renderStatic(new ItemStack(blades.get(i).item()), ItemDisplayContext.NONE, light,
                    OverlayTexture.NO_OVERLAY, poseStack, buffers, level, player.getId() * 8 + i);
            poseStack.popPose();
        }
    }
}
