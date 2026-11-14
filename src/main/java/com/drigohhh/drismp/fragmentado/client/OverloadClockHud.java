package com.drigohhh.drismp.fragmentado.client;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.fragmentado.OverloadClock;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Matrix4f;

// Relógio do Além do Limite, logo acima da barra de fome (centralizado nela), enquanto o corpo está acima do limite.
// Como o relógio da antiga Possessão: um anel cheio ao meio-dia que vai se esvaziando no sentido do relógio, como um
// ponteiro, até voltar ao meio-dia, quando o corpo vira pó. Cada aperto começa um estágio novo (o anel volta cheio com
// o tempo que sobrou), e a cor do tempo fica mais quente a cada nível.
@EventBusSubscriber(modid = DriSMP.MODID, value = Dist.CLIENT)
public final class OverloadClockHud {
    private static final ResourceLocation LAYER = ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "overload_clock");
    private static final float OUTER_RADIUS = 8f;
    private static final float INNER_RADIUS = 4.5f;
    private static final float BORDER = 1f;
    private static final int SEGMENTS = 60;
    private static final int HUNGER_WIDTH = 81;
    private static final int ICON_HEIGHT = 9;
    private static final int ROW_HEIGHT = 20;
    private static final int BORDER_COLOR = 0xFF000000;
    private static final int EMPTY_COLOR = 0xFF1C2328;
    // Nível 1, 2 e 3
    private static final int[] TIME_COLORS = {0xFFCFE6EE, 0xFFE0A050, 0xFFC02828};

    private OverloadClockHud() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().getConnection() == null) {
            OverloadClock.reset();
        }
    }

    // Logo depois da fome: ela já subiu o rightHeight, então o relógio fica acima dela (e as bolhas de ar, acima dele)
    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.FOOD_LEVEL, LAYER, OverloadClockHud::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        // Mesmas condições da fome vanilla: some no criativo, no espectador, com F1 e montado num animal com vida
        if (me == null || minecraft.level == null || minecraft.options.hideGui || minecraft.gameMode == null
                || !minecraft.gameMode.canHurtPlayer()
                || (me.getVehicle() instanceof LivingEntity vehicle && vehicle.showVehicleHealth())) {
            return;
        }
        float remaining = OverloadClock.remaining(minecraft.level.getGameTime(),
                deltaTracker.getGameTimeDeltaPartialTick(false));
        int level = OverloadClock.level();
        if (remaining <= 0 || level <= 0) {
            return;
        }

        float centerX = graphics.guiWidth() / 2f + 91 - HUNGER_WIDTH / 2f;
        // A base do relógio fica na base da fileira de ícones
        float centerY = graphics.guiHeight() - minecraft.gui.rightHeight + ICON_HEIGHT - OUTER_RADIUS - BORDER;
        Matrix4f matrix = graphics.pose().last().pose();
        VertexConsumer buffer = graphics.bufferSource().getBuffer(RenderType.gui());

        ring(buffer, matrix, centerX, centerY, INNER_RADIUS - BORDER, OUTER_RADIUS + BORDER, 0, 1, BORDER_COLOR);
        ring(buffer, matrix, centerX, centerY, INNER_RADIUS, OUTER_RADIUS, 0, 1, EMPTY_COLOR);
        // O que já passou vai do meio-dia até o ponteiro; o que falta, do ponteiro até voltar ao meio-dia
        int color = TIME_COLORS[Math.min(level, TIME_COLORS.length) - 1];
        ring(buffer, matrix, centerX, centerY, INNER_RADIUS, OUTER_RADIUS, 1 - remaining, 1, color);
        graphics.flush();
        minecraft.gui.rightHeight += ROW_HEIGHT;
    }

    // Pedaço do anel entre duas posições do ponteiro (0 = meio-dia, 0,5 = 6h, 1 = meio-dia de novo), no sentido do relógio
    private static void ring(VertexConsumer buffer, Matrix4f matrix, float centerX, float centerY, float inner,
                             float outer, float from, float to, int color) {
        int steps = Math.max(1, Mth.ceil((to - from) * SEGMENTS));
        for (int i = 0; i < steps; i++) {
            float angle0 = Mth.TWO_PI * Mth.lerp(i / (float) steps, from, to);
            float angle1 = Mth.TWO_PI * Mth.lerp((i + 1) / (float) steps, from, to);
            // Mesmo sentido de vértices do GuiGraphics.fill
            vertex(buffer, matrix, centerX, centerY, outer, angle0, color);
            vertex(buffer, matrix, centerX, centerY, inner, angle0, color);
            vertex(buffer, matrix, centerX, centerY, inner, angle1, color);
            vertex(buffer, matrix, centerX, centerY, outer, angle1, color);
        }
    }

    private static void vertex(VertexConsumer buffer, Matrix4f matrix, float centerX, float centerY, float radius,
                               float angle, int color) {
        buffer.addVertex(matrix, centerX + Mth.sin(angle) * radius, centerY - Mth.cos(angle) * radius, 0).setColor(color);
    }
}
