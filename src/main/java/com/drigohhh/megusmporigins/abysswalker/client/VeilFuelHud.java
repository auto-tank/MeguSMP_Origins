package com.drigohhh.megusmporigins.abysswalker.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.abysswalker.AbyssVeil;
import com.drigohhh.megusmporigins.abysswalker.VoidKeyCrafting;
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
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

// Barra de combustível do Abyss Veil, logo acima da barra de fome e da mesma largura (10 ícones de fome).
// Mostra quanto dos 30s ainda está guardado; o valor vem do atributo megusmp_origins:veil_fuel, sincronizado pelo servidor.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class VeilFuelHud {
    private static final ResourceLocation LAYER = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "veil_fuel");
    // Mesma largura da fileira de fome (9 px de ícone a cada 8 px, 10 ícones) e a mesma altura de fileira
    private static final int BAR_WIDTH = 81;
    private static final int BAR_HEIGHT = 5;
    private static final int ICON_HEIGHT = 9;
    private static final int ROW_HEIGHT = 10;
    private static final int BORDER_COLOR = 0xFF000000;
    private static final int EMPTY_COLOR = 0xFF2A1240;
    private static final int FUEL_COLOR = 0xFFB26BFF;

    private VeilFuelHud() {}

    // Logo depois da fome: ela já subiu o rightHeight, então a barra fica acima dela (e as bolhas de ar, acima da barra)
    @SubscribeEvent
    public static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.FOOD_LEVEL, LAYER, VeilFuelHud::render);
    }

    private static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        // Mesmas condições da fome vanilla: some no criativo, no espectador, com F1 e montado num animal com vida
        if (me == null || !VoidKeyCrafting.isAbysswalker(me) || minecraft.options.hideGui || minecraft.gameMode == null
                || !minecraft.gameMode.canHurtPlayer()
                || (me.getVehicle() instanceof LivingEntity vehicle && vehicle.showVehicleHealth())) {
            return;
        }

        int right = graphics.guiWidth() / 2 + 91;
        int left = right - BAR_WIDTH;
        // Centralizada na altura de uma fileira de ícones
        int top = graphics.guiHeight() - minecraft.gui.rightHeight + (ICON_HEIGHT - BAR_HEIGHT) / 2;
        float fill = Math.min(1, AbyssVeil.getFuel(me) / (float) AbyssVeil.MAX_FUEL_TICKS);

        graphics.fill(left, top, right, top + BAR_HEIGHT, BORDER_COLOR);
        graphics.fill(left + 1, top + 1, right - 1, top + BAR_HEIGHT - 1, EMPTY_COLOR);
        int filled = Math.round((BAR_WIDTH - 2) * fill);
        if (filled > 0) {
            graphics.fill(left + 1, top + 1, left + 1 + filled, top + BAR_HEIGHT - 1, FUEL_COLOR);
        }
        minecraft.gui.rightHeight += ROW_HEIGHT;
    }
}
