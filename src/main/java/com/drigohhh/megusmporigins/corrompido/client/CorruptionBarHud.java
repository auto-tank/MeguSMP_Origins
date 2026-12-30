package com.drigohhh.megusmporigins.corrompido.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.corrompido.Corrupted;
import com.drigohhh.megusmporigins.registry.corrompido.CorrompidoRegistry;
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

// A Barra de Corrupção, acima da fome (e de outras barras que já estiverem ali, como a do Abyss Veil), na largura da
// fileira da fome, sem ícone (textura gui/corruption_bar). Ela esvazia nas 3h até o aviso;
// depois disso fica vazia e a moldura pisca em roxo, e no degrau injogável fica acesa sem piscar.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class CorruptionBarHud {
    private static final ResourceLocation LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "corruption_bar");
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "textures/gui/corruption_bar.png");
    private static final int TEXTURE_WIDTH = 128;
    private static final int TEXTURE_HEIGHT = 32;
    // Na textura: a barra vazia (com a moldura) em y 0, a cheia em y 8 e a moldura acesa em y 16, todas 81x5 (a
    // largura da fileira da fome: 10 ícones de 9 a cada 8)
    private static final int BAR_WIDTH = 81;
    private static final int BAR_HEIGHT = 5;
    private static final int FULL_V = 8;
    private static final int LIT_V = 16;

    // A fileira da fome tem 10 de altura, com ícones de 9
    private static final int ROW_HEIGHT = 10;
    private static final int ICON_HEIGHT = 9;

    private CorruptionBarHud() {}

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.FOOD_LEVEL, LAYER, CorruptionBarHud::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        // Mesmas condições da fome vanilla: some no criativo, no espectador, com F1 e montado num animal com vida
        if (me == null || !Corrupted.isCorrupted(me) || minecraft.options.hideGui || minecraft.gameMode == null
                || !minecraft.gameMode.canHurtPlayer()
                || (me.getVehicle() instanceof LivingEntity vehicle && vehicle.showVehicleHealth())) {
            return;
        }

        int barLeft = graphics.guiWidth() / 2 + 91 - BAR_WIDTH;
        // Centralizada na altura de uma fileira de ícones
        int barTop = graphics.guiHeight() - minecraft.gui.rightHeight + (ICON_HEIGHT - BAR_HEIGHT) / 2;

        double elapsed = Corrupted.elapsed(me);
        float fraction = (float) Mth.clamp(1.0 - elapsed / CorrompidoRegistry.WARNING_SECONDS, 0.0, 1.0);
        graphics.blit(TEXTURE, barLeft, barTop, 0, 0, BAR_WIDTH, BAR_HEIGHT, TEXTURE_WIDTH, TEXTURE_HEIGHT);
        // O recheio fica dentro da moldura (1 px de cada lado)
        int filled = Math.round((BAR_WIDTH - 2) * fraction);
        if (filled > 0) {
            graphics.blit(TEXTURE, barLeft + 1, barTop + 1, 1, FULL_V + 1, filled, BAR_HEIGHT - 2, TEXTURE_WIDTH,
                    TEXTURE_HEIGHT);
        }
        int stage = Corrupted.stage(elapsed);
        if (stage > 0) {
            float alpha = 1.0f;
            if (stage == 1) {
                float time = me.tickCount + deltaTracker.getGameTimeDeltaPartialTick(false);
                alpha = 0.5f + 0.5f * Mth.sin(time * 0.2f);
            }
            RenderSystem.enableBlend();
            graphics.setColor(1.0f, 1.0f, 1.0f, alpha);
            graphics.blit(TEXTURE, barLeft, barTop, 0, LIT_V, BAR_WIDTH, BAR_HEIGHT, TEXTURE_WIDTH, TEXTURE_HEIGHT);
            graphics.setColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.disableBlend();
        }

        // Empurra para cima o que vem depois (bolhas de ar etc.), como a fome vanilla faz
        minecraft.gui.rightHeight += ROW_HEIGHT;
    }
}
