package com.drigohhh.drismp.sculkdemon.client;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.registry.sculkdemon.SculkDemonRegistry;
import com.drigohhh.drismp.sculkdemon.CorruptedHeart;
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

// Coração Corrompido, lado do cliente: a barra de fome do Sculk Demon vira uma fileira de chamas de almas
// (cheia = partícula vanilla soul_fire_flame; meia e vazia = texturas próprias com o mesmo recorte).
// Com a fileira cheia, aparece acima dela quantas almas estão guardadas no Coração ("37/100").
@EventBusSubscriber(modid = DriSMP.MODID, value = Dist.CLIENT)
public final class SoulBarHud {
    private static final ResourceLocation LAYER = ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "soul_bar");
    private static final ResourceLocation FULL = ResourceLocation.withDefaultNamespace("textures/particle/soul_fire_flame.png");
    private static final ResourceLocation HALF =
            ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "textures/gui/sculk_demon/soul_fire_flame_half_empty.png");
    private static final ResourceLocation EMPTY =
            ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "textures/gui/sculk_demon/soul_fire_flame_empty.png");
    private static final ResourceLocation APPLESKIN_FOOD_OVERLAY =
            ResourceLocation.fromNamespaceAndPath("appleskin", "food_offset");

    // Recorte da chama dentro das texturas 8x8 (é o mesmo nas três)
    private static final int ICON_U = 2;
    private static final int ICON_V = 0;
    private static final int ICON_WIDTH = 4;
    private static final int ICON_HEIGHT = 8;
    private static final int TEXTURE_SIZE = 8;
    // Mesmo espaçamento e posição da fome vanilla (ícones de 9x9 a cada 8 px, fileira de 10 px)
    private static final int ICON_SPACING = 8;
    private static final int VANILLA_ICON_SIZE = 9;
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
        // Cada chama (4x8) fica centrada no espaço de 9x9 de um ícone de fome, com a mesma base
        int top = graphics.guiHeight() - minecraft.gui.rightHeight + VANILLA_ICON_SIZE - ICON_HEIGHT;
        int food = me.getFoodData().getFoodLevel();
        for (int i = 0; i < ICONS; i++) {
            int point = i * 2 + 1;
            ResourceLocation texture = point < food ? FULL : point == food ? HALF : EMPTY;
            int x = right - i * ICON_SPACING - VANILLA_ICON_SIZE + (VANILLA_ICON_SIZE - ICON_WIDTH) / 2;
            graphics.blit(texture, x, top, ICON_U, ICON_V, ICON_WIDTH, ICON_HEIGHT, TEXTURE_SIZE, TEXTURE_SIZE);
        }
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
