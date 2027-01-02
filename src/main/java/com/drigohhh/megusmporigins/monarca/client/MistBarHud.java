package com.drigohhh.megusmporigins.monarca.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.monarca.MistBar;
import com.drigohhh.megusmporigins.monarca.SpectralMist;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

// A Barra de Névoa do Monarca Evoluído (MistBar), acima da fome, com o tamanho da Barra de Dor e da Muga e o ícone da
// máscara (textures/gui/mist_icon.png, 9x9):
// - carregando: ciano; cheia (o Spectral Mist liberado), ela pulsa;
// - na forma: o que falta para a armadura se desfazer sem ele causar dano (o relógio do Spectral Mist); nos últimos 3s
//   ela pisca em vermelho;
// - enfraquecido: o que falta da fraqueza, em vinho.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class MistBarHud {
    private static final ResourceLocation LAYER = MeguSMPOrigins.id("mist_bar");
    private static final ResourceLocation ICON = MeguSMPOrigins.id("textures/gui/mist_icon.png");
    private static final int ROW_WIDTH = 81;
    private static final int ROW_HEIGHT = 10;
    private static final int ICON_SIZE = 9;
    private static final int BAR_GAP = 1;
    private static final int BAR_HEIGHT = 5;
    private static final int FRAME_COLOR = 0xFF05101A;
    private static final int EMPTY_COLOR = 0xFF0E2431;
    private static final int MIST_COLOR = 0xFF1C93B8;
    private static final int FULL_COLOR = 0xFF9CF7FF;
    private static final int FORM_COLOR = 0xFF45E6F4;
    private static final int WARNING_COLOR = 0xFFE03030;
    private static final int WEAK_COLOR = 0xFF5E2436;
    private static final float WARNING_FRACTION = 0.3f;

    private MistBarHud() {}

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.FOOD_LEVEL, LAYER, MistBarHud::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        // Mesmas condições da fome vanilla: some no criativo, no espectador, com F1 e montado num animal com vida
        if (me == null || !MistBar.isEvolved(me) || minecraft.options.hideGui || minecraft.gameMode == null
                || !minecraft.gameMode.canHurtPlayer()
                || (me.getVehicle() instanceof LivingEntity vehicle && vehicle.showVehicleHealth())) {
            return;
        }
        float partialTick = deltaTracker.getGameTimeDeltaPartialTick(false);
        float pulse = 0.5f + 0.5f * Mth.sin((me.tickCount + partialTick) * 0.25f);
        SkillClocks.State clock = SkillClocks.clientClocks().get(SkillClock.SPECTRAL_MIST);
        float fraction = (float) Mth.clamp(MistBar.mist(me) / MistBar.MAX, 0.0, 1.0);
        int color = fraction >= 1.0f ? FastColor.ARGB32.lerp(pulse, MIST_COLOR, FULL_COLOR) : MIST_COLOR;
        if (clock != null && clock.phase() == SkillClocks.PRICE) {
            fraction = clock.remaining(me.level().getGameTime(), partialTick);
            color = WEAK_COLOR;
        } else if (clock != null && SpectralMist.isInForm(me)) {
            fraction = clock.remaining(me.level().getGameTime(), partialTick);
            color = fraction <= WARNING_FRACTION ? FastColor.ARGB32.lerp(pulse, WARNING_COLOR, FULL_COLOR) : FORM_COLOR;
        }

        int left = graphics.guiWidth() / 2 + 91 - ROW_WIDTH;
        int top = graphics.guiHeight() - minecraft.gui.rightHeight;
        graphics.blit(ICON, left, top, 0.0f, 0.0f, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);
        int barLeft = left + ICON_SIZE + BAR_GAP;
        int barTop = top + (ICON_SIZE - BAR_HEIGHT) / 2;
        int barRight = left + ROW_WIDTH;
        int barBottom = barTop + BAR_HEIGHT;
        graphics.fill(barLeft, barTop, barRight, barBottom, FRAME_COLOR);
        graphics.fill(barLeft + 1, barTop + 1, barRight - 1, barBottom - 1, EMPTY_COLOR);
        int filled = Math.round((barRight - barLeft - 2) * fraction);
        if (filled > 0) {
            graphics.fill(barLeft + 1, barTop + 1, barLeft + 1 + filled, barBottom - 1, color);
        }

        // Empurra para cima o que vem depois, como a fome vanilla faz
        minecraft.gui.rightHeight += ROW_HEIGHT;
    }
}
