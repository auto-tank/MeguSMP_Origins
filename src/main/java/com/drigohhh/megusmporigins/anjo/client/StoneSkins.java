package com.drigohhh.megusmporigins.anjo.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

import java.util.HashMap;
import java.util.Map;

// A skin de um jogador "em pedra", para a estátua do Construto: a própria skin dele (já carregada na placa de vídeo) é
// copiada e cada pixel vira um cinza de pedra com o mesmo claro/escuro, mais um granulado leve, como se ele tivesse sido
// esculpido. Feita uma vez por skin, na hora de desenhar, e guardada; sem capa nem asa de elytra.
public final class StoneSkins {
    // A cor da pedra: o cinza vai de DARK (pixel preto) a DARK + RANGE (pixel branco)
    private static final int DARK = 58;
    private static final float RANGE = 120.0f;
    private static final int GRAIN = 9;

    // A skin original → a de pedra (null: ainda não deu para fazer, tenta de novo no próximo quadro)
    private static final Map<ResourceLocation, ResourceLocation> STONE = new HashMap<>();

    private StoneSkins() {}

    public static PlayerSkin of(PlayerSkin skin) {
        ResourceLocation stone = STONE.get(skin.texture());
        if (stone == null) {
            stone = make(skin.texture());
            if (stone == null) {
                return new PlayerSkin(skin.texture(), skin.textureUrl(), null, null, skin.model(), skin.secure());
            }
            STONE.put(skin.texture(), stone);
        }
        return new PlayerSkin(stone, null, null, null, skin.model(), skin.secure());
    }

    private static ResourceLocation make(ResourceLocation source) {
        if (!RenderSystem.isOnRenderThread()) {
            return null;
        }
        Minecraft minecraft = Minecraft.getInstance();
        AbstractTexture texture = minecraft.getTextureManager().getTexture(source);
        RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        GlStateManager._bindTexture(texture.getId());
        int width = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
        int height = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        if (width <= 0 || height <= 0 || width > 1024 || height > 1024) {
            return null;
        }
        NativeImage image = new NativeImage(width, height, false);
        image.downloadTexture(0, false);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int abgr = image.getPixelRGBA(x, y);
                int alpha = abgr >>> 24;
                if (alpha == 0) {
                    continue;
                }
                int red = abgr & 0xFF;
                int green = (abgr >> 8) & 0xFF;
                int blue = (abgr >> 16) & 0xFF;
                float light = (0.299f * red + 0.587f * green + 0.114f * blue) / 255.0f;
                int grain = Math.floorMod((x * 73856093) ^ (y * 19349663), GRAIN * 2 + 1) - GRAIN;
                int gray = Math.max(0, Math.min(255, DARK + Math.round(light * RANGE) + grain));
                // Um tom levemente quente, como pedra de verdade
                int stoneRed = Math.min(255, gray + 3);
                int stoneBlue = Math.max(0, gray - 3);
                image.setPixelRGBA(x, y, alpha << 24 | stoneBlue << 16 | gray << 8 | stoneRed);
            }
        }
        ResourceLocation stone = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID,
                "construct_stone/" + source.getNamespace() + "/" + source.getPath());
        minecraft.getTextureManager().register(stone, new DynamicTexture(image));
        return stone;
    }
}
