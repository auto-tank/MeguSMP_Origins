package com.drigohhh.megusmporigins.fragmentado.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.fragmentado.Arayashiki;
import com.drigohhh.megusmporigins.registry.fragmentado.FragmentadoRegistry;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

// A barra de Muga (無我) do Fragmentado Evoluído, acima da fome: enche de 0 a 100 conforme ele vai sendo apagado, em
// cinza-azulado, com o ícone que o jogador mandou (textures/gui/muga_icon.png, 16x16, no lugar do Fragmento de Eco);
// acima de 85 ela pisca.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class MugaBarHud {
    private static final ResourceLocation LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "muga_bar");
    private static final ResourceLocation ICON = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "textures/gui/muga_icon.png");
    private static final int ICON_TEXTURE_SIZE = 16;
    private static final int ROW_WIDTH = 81;
    private static final int ROW_HEIGHT = 10;
    private static final int ICON_SIZE = 9;
    private static final int BAR_GAP = 1;
    private static final int BAR_HEIGHT = 5;
    private static final int FRAME_COLOR = 0xFF0C1014;
    private static final int EMPTY_COLOR = 0xFF1E252E;
    private static final int MUGA_COLOR = 0xFF7A8FA8;
    private static final int WARNING_COLOR = 0xFFE8F4FF;
    private static final float WARNING_FRACTION = 0.85f;

    private MugaBarHud() {}

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.FOOD_LEVEL, LAYER, MugaBarHud::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (me == null || !Arayashiki.isEvolved(me) || minecraft.options.hideGui || minecraft.gameMode == null
                || !minecraft.gameMode.canHurtPlayer()
                || (me.getVehicle() instanceof LivingEntity vehicle && vehicle.showVehicleHealth())) {
            return;
        }
        int left = graphics.guiWidth() / 2 + 91 - ROW_WIDTH;
        int top = graphics.guiHeight() - minecraft.gui.rightHeight;
        // O ícone (16x16) encolhido para o tamanho de um ícone da fome
        RenderSystem.enableBlend();
        graphics.blit(ICON, left, top, ICON_SIZE, ICON_SIZE, 0.0f, 0.0f, ICON_TEXTURE_SIZE, ICON_TEXTURE_SIZE,
                ICON_TEXTURE_SIZE, ICON_TEXTURE_SIZE);
        RenderSystem.disableBlend();
        int barLeft = left + ICON_SIZE + BAR_GAP;
        int barTop = top + (ICON_SIZE - BAR_HEIGHT) / 2;

        float fraction = (float) Mth.clamp(Arayashiki.muga(me) / FragmentadoRegistry.MAX_MUGA, 0.0, 1.0);
        int barRight = left + ROW_WIDTH;
        int barBottom = barTop + BAR_HEIGHT;
        graphics.fill(barLeft, barTop, barRight, barBottom, FRAME_COLOR);
        graphics.fill(barLeft + 1, barTop + 1, barRight - 1, barBottom - 1, EMPTY_COLOR);
        int filled = Math.round((barRight - barLeft - 2) * fraction);
        if (filled > 0) {
            int color = MUGA_COLOR;
            if (fraction >= WARNING_FRACTION) {
                float time = me.tickCount + deltaTracker.getGameTimeDeltaPartialTick(false);
                color = lerpColor(0.5f + 0.5f * Mth.sin(time * 0.3f), MUGA_COLOR, WARNING_COLOR);
            }
            graphics.fill(barLeft + 1, barTop + 1, barLeft + 1 + filled, barBottom - 1, color);
        }
        minecraft.gui.rightHeight += ROW_HEIGHT;
    }

    private static int lerpColor(float delta, int from, int to) {
        int a = Mth.lerpInt(delta, from >>> 24, to >>> 24);
        int r = Mth.lerpInt(delta, (from >> 16) & 0xFF, (to >> 16) & 0xFF);
        int g = Mth.lerpInt(delta, (from >> 8) & 0xFF, (to >> 8) & 0xFF);
        int b = Mth.lerpInt(delta, from & 0xFF, to & 0xFF);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
