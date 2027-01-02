package com.drigohhh.megusmporigins.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

import javax.annotation.Nullable;

// Cópias de uma textura que já está na placa de vídeo (uma skin baixada, uma armadura, a textura de um modelo do CPM) com
// outras cores: a estátua de pedra do Construto (anjo/client/StoneSkins) e o preto e branco do Magnum Opus: Rendezvous
// (GrayPlayerRender). Ler da placa é lento: quem usa guarda o resultado.
public final class RecoloredTextures {
    private static final int MAX_SIZE = 1024;

    // A cor nova (0xRRGGBB) de um pixel que não é totalmente transparente; a transparência dele continua a mesma.
    // light: o claro/escuro dele, de 0 a 1
    @FunctionalInterface
    public interface Recolor {
        int apply(float light, int x, int y);
    }

    private RecoloredTextures() {}

    // null: não deu para copiar agora (textura ainda sem tamanho, grande demais, fora do thread de desenho)
    @Nullable
    public static ResourceLocation copy(ResourceLocation source, ResourceLocation target, Recolor recolor) {
        if (!RenderSystem.isOnRenderThread()) {
            return null;
        }
        Minecraft minecraft = Minecraft.getInstance();
        AbstractTexture texture = minecraft.getTextureManager().getTexture(source);
        RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        GlStateManager._bindTexture(texture.getId());
        int width = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
        int height = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        if (width <= 0 || height <= 0 || width > MAX_SIZE || height > MAX_SIZE) {
            return null;
        }
        NativeImage image = new NativeImage(width, height, false);
        image.downloadTexture(0, false);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                // A NativeImage guarda ABGR
                int abgr = image.getPixelRGBA(x, y);
                int alpha = abgr >>> 24;
                if (alpha == 0) {
                    continue;
                }
                int red = abgr & 0xFF;
                int green = (abgr >> 8) & 0xFF;
                int blue = (abgr >> 16) & 0xFF;
                int rgb = recolor.apply((0.299f * red + 0.587f * green + 0.114f * blue) / 255.0f, x, y);
                image.setPixelRGBA(x, y, alpha << 24 | (rgb & 0xFF) << 16 | rgb & 0xFF00 | rgb >> 16 & 0xFF);
            }
        }
        minecraft.getTextureManager().register(target, new DynamicTexture(image));
        return target;
    }
}
