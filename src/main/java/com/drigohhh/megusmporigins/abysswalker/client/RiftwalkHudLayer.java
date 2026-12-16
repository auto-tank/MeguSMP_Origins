package com.drigohhh.megusmporigins.abysswalker.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.abysswalker.Riftwalk;
import com.drigohhh.megusmporigins.abysswalker.RiftwalkHud;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

// HUD do Riftwalk, logo abaixo da mira (no mesmo lugar e tamanho da barra da Posse do Absurdo):
// a barra enche nos 5s mínimos de canalização; cheia, aparece embaixo quanto tempo já foi canalizado,
// que é o tempo que a fenda vai ficar aberta (até 60s).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class RiftwalkHudLayer {
    private static final ResourceLocation LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "riftwalk_hud");
    private static final int BAR_WIDTH = 60;
    private static final int BAR_HEIGHT = 3;
    private static final int FILLING_COLOR = 0xFF8C3FD9;
    private static final int READY_COLOR = 0xFFC77DFF;
    private static final int TEXT_COLOR = 0xFFC9A6FF;

    private RiftwalkHudLayer() {}

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, LAYER, RiftwalkHudLayer::render);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().getConnection() == null) {
            RiftwalkHud.reset();
        } else {
            RiftwalkHud.tick();
        }
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!RiftwalkHud.isChanneling() || minecraft.options.hideGui) {
            return;
        }

        float ticks = RiftwalkHud.channelTicks(deltaTracker.getGameTimeDeltaPartialTick(false));
        boolean ready = ticks >= Riftwalk.MIN_CHANNEL_TICKS;
        float progress = Math.min(1, ticks / Riftwalk.MIN_CHANNEL_TICKS);
        int x = graphics.guiWidth() / 2 - BAR_WIDTH / 2;
        int y = graphics.guiHeight() / 2 + 12;
        int filled = Math.round(BAR_WIDTH * progress);

        graphics.fill(x - 1, y - 1, x + BAR_WIDTH + 1, y + BAR_HEIGHT + 1, 0xAA000000);
        graphics.fill(x, y, x + filled, y + BAR_HEIGHT, ready ? READY_COLOR : FILLING_COLOR);

        if (ready) {
            String text = (int) ticks / 20 + "s";
            graphics.drawCenteredString(minecraft.font, text, graphics.guiWidth() / 2, y + BAR_HEIGHT + 3, TEXT_COLOR);
        }
    }
}
