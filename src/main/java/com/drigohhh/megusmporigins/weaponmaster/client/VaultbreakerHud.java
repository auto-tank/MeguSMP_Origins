package com.drigohhh.megusmporigins.weaponmaster.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.weaponmaster.Rendezvous;
import com.drigohhh.megusmporigins.weaponmaster.Vaultbreaker;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

// A barra da forma do Magnum Opus: Rendezvous, embaixo da mira, com o ícone da Ômega (textures/gui/vaultbreaker_icon.png,
// 9x9) à esquerda:
// - o tamanho é o tempo que falta da forma (o relógio do Rendezvous, que o servidor já manda): cheia ao renascer, vazia
//   no fim;
// - a cor é o degrau do Vaultbreaker: cinza sem bônus (mais clara com 1 golpe), roxa, amarela, laranja e vermelha. Na
//   vermelha ela pulsa.
// Embaixo do indicador de ataque do vanilla, sem encostar: ele vai do 9º ao 15º pixel abaixo do centro. O medidor do Dull
// Edge (DullEdgeClient) desce para baixo desta durante a forma.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class VaultbreakerHud {
    private static final ResourceLocation LAYER = MeguSMPOrigins.id("vaultbreaker");
    private static final ResourceLocation ICON = MeguSMPOrigins.id("textures/gui/vaultbreaker_icon.png");
    private static final int ICON_SIZE = 9;
    private static final int BAR_WIDTH = 60;
    private static final int BAR_HEIGHT = 3;
    // Do centro da tela até o topo da barra (a moldura começa um pixel antes)
    private static final int BELOW_CENTER = 18;
    // Onde começa a barra que vem embaixo desta
    static final int NEXT_BELOW_CENTER = BELOW_CENTER + BAR_HEIGHT + 3;
    private static final int FRAME_COLOR = 0xAA000000;
    // A cor da barra com 0, 1, 2, 3, 4 e 5 golpes
    private static final int[] COLORS = {0xFF8C979F, 0xFFD5DDE2, 0xFF9A55E8, 0xFFFFDD44, 0xFFFF8C1A, 0xFFE03030};
    private static final int FULL_COLOR = 0xFFFF8A7A;

    private VaultbreakerHud() {}

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CROSSHAIR, LAYER, VaultbreakerHud::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (me == null || minecraft.options.hideGui || !Rendezvous.isInForm(me)) {
            return;
        }
        float partialTick = deltaTracker.getGameTimeDeltaPartialTick(false);
        int x = graphics.guiWidth() / 2 - BAR_WIDTH / 2;
        int y = graphics.guiHeight() / 2 + BELOW_CENTER;
        graphics.fill(x - 1, y - 1, x + BAR_WIDTH + 1, y + BAR_HEIGHT + 1, FRAME_COLOR);
        int filled = Mth.ceil(BAR_WIDTH * timeLeft(me, partialTick));
        graphics.fill(x, y, x + filled, y + BAR_HEIGHT, color(me, partialTick));
        graphics.blit(ICON, x - 2 - ICON_SIZE, y + (BAR_HEIGHT - ICON_SIZE) / 2, 0.0f, 0.0f, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);
    }

    // De 1 (acabou de renascer) a 0 (o fim da forma)
    private static float timeLeft(LocalPlayer me, float partialTick) {
        SkillClocks.State clock = SkillClocks.clientClocks().get(SkillClock.RENDEZVOUS);
        return clock != null && clock.phase() == SkillClocks.ACTIVE ? clock.remaining(me.level().getGameTime(), partialTick) : 1.0f;
    }

    private static int color(LocalPlayer me, float partialTick) {
        int hits = Mth.clamp(Vaultbreaker.hits(me), 0, Vaultbreaker.MAX_HITS);
        if (hits < Vaultbreaker.MAX_HITS) {
            return COLORS[hits];
        }
        return FastColor.ARGB32.lerp(0.5f + 0.5f * Mth.sin((me.tickCount + partialTick) * 0.3f), COLORS[hits], FULL_COLOR);
    }
}
