package com.drigohhh.megusmporigins.monarca.client;

import com.drigohhh.megusmporigins.registry.monarca.MonarcaRegistry;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.PngInfo;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ChestMenu;

import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;

// A tela da Utopia Assombrada Evoluída (UtopiaMenu): o baú do Minecraft com 7 linhas em vez de 6. São 240 pixels de
// altura: o que cabe na menor tela do jogo.
// A textura do baú só tem 6 linhas, então o fundo é montado em pedaços, como os mods de baús maiores fazem: o topo com as
// 6 linhas, a última linha repetida para as que faltam e a base com o inventário do jogador. A textura é sempre a do baú
// do jogo, para a tela acompanhar o pacote de texturas de quem joga. Ela pode vir de dois jeitos:
// - a comum, um baú de 6 linhas;
// - uma folha com 6 baús lado a lado, de 1 a 6 linhas (Immersive Interfaces). Nela o pacote escolhe o baú por um shader,
//   pela posição do inventário na tela, e não conhece 7 linhas: mostrava o baú de 1 linha e o resto ficava sem fundo.
//   Aqui os pedaços saem direto do baú de 6 linhas da folha, sem passar pelos pixels que o shader usa de marca.
public class UtopiaScreen extends ContainerScreen {
    private static final ResourceLocation CHEST = ResourceLocation.withDefaultNamespace("textures/gui/container/generic_54.png");
    private static final int ROW = 18;
    private static final int TEXTURE_ROWS = 6;
    private static final int EXTRA_ROWS = MonarcaRegistry.EVOLVED_UTOPIA_ROWS - TEXTURE_ROWS;
    private static final int TEXTURE_SIZE = 256;

    // A textura comum: onde termina a última linha e onde começa a base, que tem 96 de altura
    private static final int ROWS_END = 17 + TEXTURE_ROWS * ROW;
    private static final int BASE_V = 126;
    private static final int BASE_HEIGHT = 96;

    // A folha: cada baú ocupa 256x256 e passa da tela normal para os lados (40) e para baixo; o topo dele fica 10 abaixo
    // do topo da tela. O último é o de 6 linhas.
    private static final int SHEET_CHESTS = 6;
    private static final int SHEET_X = -40;
    private static final int SHEET_Y = 10;
    private static final int SHEET_U = (SHEET_CHESTS - 1) * TEXTURE_SIZE;
    private static final int SHEET_ROWS_END = ROWS_END - SHEET_Y;

    private boolean sheet;

    public UtopiaScreen(ChestMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Override
    protected void init() {
        super.init();
        this.sheet = isSheet();
    }

    // Lê só o tamanho da textura em uso: a folha é 6 vezes mais larga que alta
    private boolean isSheet() {
        Optional<Resource> texture = this.minecraft.getResourceManager().getResource(CHEST);
        if (texture.isEmpty()) {
            return false;
        }
        try (InputStream file = texture.get().open()) {
            PngInfo size = PngInfo.fromStream(file);
            return size.width() == size.height() * SHEET_CHESTS;
        } catch (IOException e) {
            return false;
        }
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        if (this.sheet) {
            int y = this.topPos + SHEET_Y;
            y = sheetPiece(graphics, y, 0, SHEET_ROWS_END);
            for (int i = 0; i < EXTRA_ROWS; i++) {
                y = sheetPiece(graphics, y, SHEET_ROWS_END - ROW, ROW);
            }
            sheetPiece(graphics, y, SHEET_ROWS_END, TEXTURE_SIZE - SHEET_ROWS_END);
        } else {
            int y = this.topPos;
            y = piece(graphics, y, 0, ROWS_END);
            for (int i = 0; i < EXTRA_ROWS; i++) {
                y = piece(graphics, y, ROWS_END - ROW, ROW);
            }
            piece(graphics, y, BASE_V, BASE_HEIGHT);
        }
    }

    // Os dois desenham um pedaço da textura na altura y e devolvem onde o próximo começa
    private int piece(GuiGraphics graphics, int y, int v, int height) {
        graphics.blit(CHEST, this.leftPos, y, 0, v, this.imageWidth, height);
        return y + height;
    }

    private int sheetPiece(GuiGraphics graphics, int y, int v, int height) {
        graphics.blit(CHEST, this.leftPos + SHEET_X, y, SHEET_U, v, TEXTURE_SIZE, height,
                SHEET_CHESTS * TEXTURE_SIZE, TEXTURE_SIZE);
        return y + height;
    }
}
