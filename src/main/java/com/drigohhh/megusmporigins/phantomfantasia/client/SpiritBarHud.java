package com.drigohhh.megusmporigins.phantomfantasia.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.phantomfantasia.GhostlyComposition;
import com.drigohhh.megusmporigins.registry.phantomfantasia.PhantomFantasiaRegistry;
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
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

// A barra do espírito do Phantom Fantasia: 10 corações com os sprites vanilla dos corações congelados (azuis), sem
// textura nova. Na forma fantasmagórica ela fica no lugar dos corações vanilla (que somem); num corpo, logo acima deles.
// Tangível, os contornos piscam como os corações vanilla ao levar dano.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class SpiritBarHud {
    private static final ResourceLocation LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "spirit_bar");
    private static final ResourceLocation CONTAINER = ResourceLocation.withDefaultNamespace("hud/heart/container");
    private static final ResourceLocation CONTAINER_BLINKING = ResourceLocation.withDefaultNamespace("hud/heart/container_blinking");
    private static final ResourceLocation FULL = ResourceLocation.withDefaultNamespace("hud/heart/frozen_full");
    private static final ResourceLocation HALF = ResourceLocation.withDefaultNamespace("hud/heart/frozen_half");
    // Mesmo tamanho e espaçamento dos corações vanilla
    private static final int HEART_SIZE = 9;
    private static final int HEART_SPACING = 8;
    private static final int ROW_HEIGHT = 10;
    private static final int BLINK_TICKS = 4;

    private SpiritBarHud() {}

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.PLAYER_HEALTH, LAYER, SpiritBarHud::render);
    }

    // Na forma fantasmagórica, os corações vanilla não contam
    @SubscribeEvent
    public static void onRenderLayer(RenderGuiLayerEvent.Pre event) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me != null && event.getName().equals(VanillaGuiLayers.PLAYER_HEALTH) && GhostlyComposition.isGhost(me)) {
            event.setCanceled(true);
        }
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        // Mesmas condições dos corações vanilla: somem no criativo, no espectador, com F1 e montado num animal com vida
        if (me == null || !GhostlyComposition.isPhantom(me) || minecraft.options.hideGui || minecraft.gameMode == null
                || !minecraft.gameMode.canHurtPlayer()
                || (me.getVehicle() instanceof LivingEntity vehicle && vehicle.showVehicleHealth())) {
            return;
        }
        int spirit = Mth.ceil(GhostlyComposition.spirit(me));
        int hearts = Mth.ceil(PhantomFantasiaRegistry.MAX_SPIRIT_HEALTH / 2.0);
        boolean blinking = GhostlyComposition.isTangible(me) && (me.tickCount / BLINK_TICKS) % 2 == 0;
        int left = graphics.guiWidth() / 2 - 91;
        int top = graphics.guiHeight() - minecraft.gui.leftHeight;
        for (int i = 0; i < hearts; i++) {
            int x = left + i * HEART_SPACING;
            graphics.blitSprite(blinking ? CONTAINER_BLINKING : CONTAINER, x, top, HEART_SIZE, HEART_SIZE);
            if (spirit >= (i + 1) * 2) {
                graphics.blitSprite(FULL, x, top, HEART_SIZE, HEART_SIZE);
            } else if (spirit == i * 2 + 1) {
                graphics.blitSprite(HALF, x, top, HEART_SIZE, HEART_SIZE);
            }
        }
        minecraft.gui.leftHeight += ROW_HEIGHT;
    }
}
