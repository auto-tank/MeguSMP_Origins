package com.drigohhh.megusmporigins.combat.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.combat.InCombat;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

// O letreiro do In-Combat (InCombat): grande, na parte de cima da tela, abaixo da caixa do Jade e das barras de vida
// dos bosses (desce junto se houver muitas), enquanto o jogador está em combate. Por enquanto é o texto na fonte do Minecraft, ampliado e pulsando; quando vier a imagem do
// letreiro, ela entra no lugar do texto em render().
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class InCombatHud {
    private static final ResourceLocation LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "in_combat");
    private static final Component TEXT = Component.translatable("hud.megusmp_origins.in_combat");
    private static final float SCALE = 3.0f;
    // Onde as barras de boss começam (BossHealthOverlay) e a folga entre elas e o letreiro
    private static final int BOSS_TOP = 12;
    private static final int GAP = 4;
    // Nunca acima de 15% da altura da tela: o topo fica para a caixa do Jade (o que se está olhando), que cobriria o texto
    private static final float MIN_TOP = 0.15f;
    private static final int COLOR = 0xE02020;

    // Onde terminou a última barra de boss desenhada neste quadro
    private static int bossBottom = BOSS_TOP;

    private InCombatHud() {}

    // Logo depois das barras de boss, que acabaram de dizer até onde foram
    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.BOSS_OVERLAY, LAYER, InCombatHud::render);
    }

    @SubscribeEvent
    public static void onFrameStart(RenderGuiEvent.Pre event) {
        bossBottom = BOSS_TOP;
    }

    @SubscribeEvent
    public static void onBossBar(CustomizeGuiOverlayEvent.BossEventProgress event) {
        bossBottom = Math.max(bossBottom, event.getY() + event.getIncrement());
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (me == null || minecraft.options.hideGui || !InCombat.isInCombat(me)) {
            return;
        }
        Font font = minecraft.font;
        // Pulsa devagar entre 70% e 100% de opacidade
        float time = me.tickCount + deltaTracker.getGameTimeDeltaPartialTick(false);
        float alpha = 0.85f + 0.15f * Mth.sin(time * 0.15f);
        int color = ((int) (alpha * 255) << 24) | COLOR;

        graphics.pose().pushPose();
        float top = Math.max(bossBottom + GAP, graphics.guiHeight() * MIN_TOP);
        graphics.pose().translate(graphics.guiWidth() / 2.0f, top, 0.0f);
        graphics.pose().scale(SCALE, SCALE, 1.0f);
        graphics.drawString(font, TEXT, -font.width(TEXT) / 2, 0, color, true);
        graphics.pose().popPose();
    }
}
