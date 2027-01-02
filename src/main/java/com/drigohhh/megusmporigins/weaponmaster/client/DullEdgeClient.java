package com.drigohhh.megusmporigins.weaponmaster.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.weaponmaster.WeaponMasterRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.weaponmaster.Arsenal;
import com.drigohhh.megusmporigins.weaponmaster.DullEdge;
import com.drigohhh.megusmporigins.weaponmaster.Rendezvous;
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
// - o medidor do dano guardado, embaixo da mira e do indicador de ataque (e da barra da Insanidade do Third Eye Tango, que
//   fica logo abaixo da mira): verde a partir de 4 corações, amarelo a partir de 6 e vermelho cheio (10). Depois do primeiro
//   golpe do Severing Requiem, ele esvazia com os 5s dele. Na forma do Magnum Opus: Rendezvous ele fica embaixo da barra da
//   forma (VaultbreakerHud);
// - as lâminas girando em volta de quem está protegido, com o modelo de cada arma, para todos verem (inclusive ele mesmo
//   em primeira pessoa, olhando para baixo).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class DullEdgeClient {
    private static final ResourceLocation BAR_LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "dull_edge_meter");
    private static final int BAR_WIDTH = 60;
    private static final int BAR_HEIGHT = 3;
    // O indicador de ataque vai até o 15º pixel abaixo do centro: não o cobre
    private static final int BELOW_CENTER = 18;
    private static final double MAX = WeaponMasterRegistry.DULL_EDGE_MAX_STORED;
    // Em pontos de vida: 4 corações, 6 corações e cheio (10)
    private static final double GREEN_FROM = DullEdge.GREEN;
    private static final double YELLOW_FROM = 12.0;
    private static final int EMPTY_TIER_COLOR = 0xFFE0E0E0;
    private static final int GREEN = 0xFF55DD55;
    private static final int YELLOW = 0xFFFFDD44;
    private static final int RED = 0xFFE03030;

    private static final double ORBIT_RADIUS = 1.1;
    private static final double ORBIT_HEIGHT = 1.0;
    private static final float ORBIT_SPEED = 0.15f;

    // O medidor está esvaziando (a janela do Severing Requiem)
    private static boolean draining;

    private DullEdgeClient() {}

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, BAR_LAYER, DullEdgeClient::renderBar);
    }

    // ===== O medidor =====

    private static void renderBar(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (me == null) {
            return;
        }
        double stored = DullEdge.stored(me);
        int blades = DullEdge.blades(me);
        // No mesmo relógio, a canalização e a proteção (o 1º Ato) têm outra duração
        SkillClocks.State clock = SkillClocks.clientClocks().get(SkillClock.DULL_EDGE);
        boolean window = clock != null && clock.phase() == SkillClocks.ACTIVE && clock.totalTicks() == DullEdge.WINDOW_TICKS;
        // O relógio some um instante antes de o medidor zerar: até lá, ele continua vazio na tela
        draining = window || draining && stored > 0 && blades == 0;
        if (minecraft.options.hideGui || stored <= 0 && blades == 0) {
            return;
        }
        int x = graphics.guiWidth() / 2 - BAR_WIDTH / 2;
        int y = graphics.guiHeight() / 2 + (Rendezvous.isInForm(me) ? VaultbreakerHud.NEXT_BELOW_CENTER : BELOW_CENTER);
        graphics.fill(x - 1, y - 1, x + BAR_WIDTH + 1, y + BAR_HEIGHT + 1, 0xAA000000);
        // A regra do vermelho pode passar do medidor cheio: a barra só enche
        double filled = Math.min(stored, MAX) / MAX;
        if (draining) {
            filled *= window ? clock.remaining(me.level().getGameTime(), deltaTracker.getGameTimeDeltaPartialTick(false)) : 0.0;
        }
        graphics.fill(x, y, x + (int) Math.round(BAR_WIDTH * filled), y + BAR_HEIGHT, color(stored));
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
            // De lado para quem está no centro, com a ponta para cima (os modelos das armas já ficam em pé). Sem
            // transformação de exibição: a do modo FIXED (a das molduras) deita a arma
            poseStack.mulPose(Axis.YP.rotation(-angle));
            minecraft.getItemRenderer().renderStatic(new ItemStack(blades.get(i).item()), ItemDisplayContext.NONE, light,
                    OverlayTexture.NO_OVERLAY, poseStack, buffers, level, player.getId() * 8 + i);
            poseStack.popPose();
        }
    }
}
