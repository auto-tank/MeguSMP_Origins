package com.drigohhh.megusmporigins.sculkdemon.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.sculkdemon.SculkDemonRegistry;
import com.drigohhh.megusmporigins.sculkdemon.CorruptedHeart;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

// Coração Corrompido, lado do cliente: a barra de fome do Sculk Demon usa ícones próprios de almas, com o mesmo tamanho
// (9x9), posição e lógica dos coxões vanilla: o vazio no fundo de cada espaço e o cheio ou o meio por cima.
// Com a fileira cheia, aparece acima dela quantas almas estão guardadas no Coração ("37/105").
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class SoulBarHud {
    private static final ResourceLocation LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "soul_bar");
    private static final ResourceLocation FULL =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "textures/gui/sculk_demon/food_full.png");
    private static final ResourceLocation HALF =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "textures/gui/sculk_demon/food_half.png");
    private static final ResourceLocation EMPTY =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "textures/gui/sculk_demon/food_empty.png");
    private static final ResourceLocation APPLESKIN_FOOD_OVERLAY =
            ResourceLocation.fromNamespaceAndPath("appleskin", "food_offset");

    // Mesmo tamanho, espaçamento e posição da fome vanilla (ícones de 9x9 a cada 8 px, fileira de 10 px)
    private static final int ICON_SIZE = 9;
    private static final int ICON_SPACING = 8;
    private static final int ROW_HEIGHT = 10;
    private static final int ICONS = 10;
    private static final int MAX_FOOD = 20;

    private static final int TEXT_COLOR = 0x29DFEB;
    private static final int COUNTER_ROW_HEIGHT = 10;

    private SoulBarHud() {}

    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.FOOD_LEVEL, LAYER, SoulBarHud::render);
    }

    // A fome vanilla não é desenhada para o Sculk Demon: a camada soul_bar ocupa o lugar dela.
    // A camada do AppleSkin sobre a fome (saturação, exaustão, prévia de comida) também some: nada disso vale para ele.
    // É só um id de camada; sem o AppleSkin instalado essa comparação nunca bate.
    @SubscribeEvent
    public static void onRenderLayer(RenderGuiLayerEvent.Pre event) {
        ResourceLocation name = event.getName();
        if ((name.equals(VanillaGuiLayers.FOOD_LEVEL) || name.equals(APPLESKIN_FOOD_OVERLAY))
                && isSculkDemon(Minecraft.getInstance().player)) {
            event.setCanceled(true);
        }
    }

    private static boolean isSculkDemon(LocalPlayer me) {
        return me != null && CorruptedHeart.hasCorruptedHeart(me);
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        // Mesmas condições da fome vanilla: some no criativo, no espectador, com F1 e montado num animal com vida
        if (!isSculkDemon(me) || minecraft.options.hideGui || minecraft.gameMode == null
                || !minecraft.gameMode.canHurtPlayer()
                || (me.getVehicle() instanceof LivingEntity vehicle && vehicle.showVehicleHealth())) {
            return;
        }

        int right = graphics.guiWidth() / 2 + 91;
        int top = graphics.guiHeight() - minecraft.gui.rightHeight;
        int food = me.getFoodData().getFoodLevel();
        // Igual ao Gui.renderFood vanilla, com blend para os pixels semitransparentes
        RenderSystem.enableBlend();
        for (int i = 0; i < ICONS; i++) {
            int x = right - i * ICON_SPACING - ICON_SIZE;
            graphics.blit(EMPTY, x, top, 0, 0, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);
            int point = i * 2 + 1;
            if (point < food) {
                graphics.blit(FULL, x, top, 0, 0, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);
            } else if (point == food) {
                graphics.blit(HALF, x, top, 0, 0, ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);
            }
        }
        RenderSystem.disableBlend();
        // Empurra para cima o que vem depois (contador, bolhas de ar etc.), como a fome vanilla faz
        minecraft.gui.rightHeight += ROW_HEIGHT;

        if (food >= MAX_FOOD) {
            String text = CorruptedHeart.getSouls(me) + "/" + SculkDemonRegistry.SOUL_CAP;
            int y = graphics.guiHeight() - minecraft.gui.rightHeight;
            graphics.drawString(minecraft.font, text, right - minecraft.font.width(text), y, TEXT_COLOR, true);
            minecraft.gui.rightHeight += COUNTER_ROW_HEIGHT;
        }
    }
}
