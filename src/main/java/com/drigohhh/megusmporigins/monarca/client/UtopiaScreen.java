package com.drigohhh.megusmporigins.monarca.client;

import com.drigohhh.megusmporigins.registry.monarca.MonarcaRegistry;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;

// A tela da Utopia Assombrada Evoluída (UtopiaMenu): o baú do Minecraft com 7 linhas em vez de 6. A textura do baú só tem
// 6, então a última é desenhada de novo embaixo delas. São 240 pixels de altura: o que cabe na menor tela do jogo.
public class UtopiaScreen extends ContainerScreen {
    private static final ResourceLocation CHEST = ResourceLocation.withDefaultNamespace("textures/gui/container/generic_54.png");
    private static final int ROW = 18;
    private static final int TOP = 17;
    private static final int TEXTURE_ROWS = 6;
    private static final int EXTRA_ROWS = MonarcaRegistry.EVOLVED_UTOPIA_ROWS - TEXTURE_ROWS;
    // Onde começa, na textura, a parte do inventário do jogador, e a altura dela
    private static final int INVENTORY_V = 126;
    private static final int INVENTORY_HEIGHT = 96;

    public UtopiaScreen(ChestMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int y = this.topPos;
        graphics.blit(CHEST, this.leftPos, y, 0, 0, this.imageWidth, TOP + TEXTURE_ROWS * ROW);
        y += TOP + TEXTURE_ROWS * ROW;
        graphics.blit(CHEST, this.leftPos, y, 0, TOP, this.imageWidth, EXTRA_ROWS * ROW);
        y += EXTRA_ROWS * ROW;
        graphics.blit(CHEST, this.leftPos, y, 0, INVENTORY_V, this.imageWidth, INVENTORY_HEIGHT);
    }
}
