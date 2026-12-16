package com.drigohhh.megusmporigins.mediador.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.client.HudBars;
import com.drigohhh.megusmporigins.mediador.HiggsMeter;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

// Mediador Fundamental, lado do cliente (o estado vem dos atributos sincronizados, ver HiggsMeter): a barra de Higgs
// em cima da fileira de fome, roxo profundo. Na criticalidade ela pulsa num roxo mais vivo; estabilizando (caindo sem
// poder encher), fica apagada
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class HiggsClient {
    private static final ResourceLocation BAR_LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "higgs_bar");
    private static final int COLOR = 0xFF3A145E;
    private static final int SHINE = 0xFF6B3A9E;
    private static final int CRITICAL_COLOR = 0xFF8A3FD6;
    private static final int CRITICAL_SHINE = 0xFFC9A0F2;
    private static final int STABILIZING_COLOR = 0xFF2B2433;
    private static final int STABILIZING_SHINE = 0xFF4C4458;
    private static final int LABEL_COLOR = 0xFFAD8FD1;
    // Uma pulsada a cada ~0,9s
    private static final float PULSE_SPEED = 0.35f;

    private HiggsClient() {}

    // Logo depois da fome, como a barra de Piche (cada origem só tem uma das duas)
    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.FOOD_LEVEL, BAR_LAYER, HiggsClient::renderBar);
    }

    private static void renderBar(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (me == null || minecraft.options.hideGui || !HiggsMeter.isMediador(me)) {
            return;
        }
        double higgs = HiggsMeter.higgs(me);
        int color = COLOR;
        int shine = SHINE;
        switch (HiggsMeter.state(me)) {
            case HiggsMeter.CRITICAL -> {
                float time = me.tickCount + deltaTracker.getGameTimeDeltaPartialTick(true);
                float pulse = (Mth.sin(time * PULSE_SPEED) + 1.0f) / 2.0f;
                color = HudBars.mix(COLOR, CRITICAL_COLOR, pulse);
                shine = HudBars.mix(SHINE, CRITICAL_SHINE, pulse);
            }
            case HiggsMeter.STABILIZING -> {
                color = STABILIZING_COLOR;
                shine = STABILIZING_SHINE;
            }
            default -> {}
        }
        HudBars.drawAboveFood(graphics, higgs / HiggsMeter.MAX, color, shine, (int) higgs + "%", LABEL_COLOR);
    }
}
