package com.drigohhh.megusmporigins.oraculo.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.client.HudBars;
import com.drigohhh.megusmporigins.oraculo.Shin;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Vector3f;

// Shin do Oráculo do Indicador, lado do cliente (o estado vem dos atributos sincronizados, ver Shin):
// - a barra dourada em cima da fileira de fome, com uma marquinha nos 50% (a partir dali o Shin pode ser ligado). Ligado,
//   ela pulsa num dourado mais vivo; no cansaço, fica apagada;
// - a aura: poeira dourada girando em volta de quem está com o Shin ligado (de qualquer jogador, para todos verem).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class ShinClient {
    private static final ResourceLocation BAR_LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "shin_bar");
    private static final int COLOR = 0xFFB07A10;
    private static final int SHINE = 0xFFE8C45A;
    private static final int ACTIVE_COLOR = 0xFFF2C230;
    private static final int ACTIVE_SHINE = 0xFFFFF3B0;
    private static final int TIRED_COLOR = 0xFF4A4436;
    private static final int TIRED_SHINE = 0xFF6B6450;
    private static final int LABEL_COLOR = 0xFFE8C45A;
    private static final int MARK_COLOR = 0xCCFFFFFF;
    // Uma pulsada a cada ~0,9s
    private static final float PULSE_SPEED = 0.35f;
    // A mesma conta da fileira de fome do HudBars: 81 de largura, alinhada à direita, a barra 3 pixels abaixo do topo
    private static final int BAR_WIDTH = 81;
    private static final int BAR_TOP_OFFSET = 3;
    private static final int BAR_HEIGHT = 3;

    // A aura: duas espirais de poeira dourada em volta do corpo
    private static final DustParticleOptions GOLD_DUST = new DustParticleOptions(new Vector3f(1.0f, 0.8f, 0.25f), 0.9f);
    private static final double AURA_RADIUS = 0.7;
    private static final float AURA_SPIN = 0.35f;
    private static final float AURA_RISE = 0.08f;

    private ShinClient() {}

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.FOOD_LEVEL, BAR_LAYER, ShinClient::renderBar);
    }

    private static void renderBar(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (me == null || minecraft.options.hideGui || !Shin.isOraculo(me)) {
            return;
        }
        double shin = Shin.shin(me);
        int state = Shin.state(me);
        int color = COLOR;
        int shine = SHINE;
        switch (state) {
            case Shin.ACTIVE -> {
                float time = me.tickCount + deltaTracker.getGameTimeDeltaPartialTick(true);
                float pulse = (Mth.sin(time * PULSE_SPEED) + 1.0f) / 2.0f;
                color = HudBars.mix(COLOR, ACTIVE_COLOR, pulse);
                shine = HudBars.mix(SHINE, ACTIVE_SHINE, pulse);
            }
            case Shin.TIRED -> {
                color = TIRED_COLOR;
                shine = TIRED_SHINE;
            }
            default -> {}
        }
        // A altura antes da barra (o HudBars sobe ela depois de desenhar)
        int top = graphics.guiHeight() - minecraft.gui.rightHeight;
        HudBars.drawAboveFood(graphics, shin / Shin.MAX, color, shine, (int) shin + "%", LABEL_COLOR);
        if (state == Shin.NORMAL) {
            int right = graphics.guiWidth() / 2 + 91;
            int markX = right - BAR_WIDTH + (int) Math.round(BAR_WIDTH * Shin.ACTIVATE_MIN / Shin.MAX);
            int y = top + BAR_TOP_OFFSET;
            graphics.fill(markX, y - 1, markX + 1, y + BAR_HEIGHT + 1, MARK_COLOR);
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.isPaused()) {
            return;
        }
        for (Player player : level.players()) {
            if (Shin.isActive(player) && !player.isInvisible() && !player.isSpectator()) {
                aura(level, player);
            }
        }
    }

    // Duas faíscas por tick, em lados opostos, girando e subindo pelo corpo
    private static void aura(ClientLevel level, Player player) {
        float time = player.tickCount;
        double height = player.getBbHeight();
        for (int i = 0; i < 2; i++) {
            double angle = time * AURA_SPIN + i * Math.PI;
            double rise = ((time * AURA_RISE + i * 0.5) % 1.0) * height;
            double x = player.getX() + Math.cos(angle) * AURA_RADIUS;
            double z = player.getZ() + Math.sin(angle) * AURA_RADIUS;
            level.addParticle(GOLD_DUST, x, player.getY() + rise, z, 0.0, 0.01, 0.0);
        }
    }
}
