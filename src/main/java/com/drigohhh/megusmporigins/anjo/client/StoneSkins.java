package com.drigohhh.megusmporigins.anjo.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.client.RecoloredTextures;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;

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
        ResourceLocation stone = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID,
                "construct_stone/" + source.getNamespace() + "/" + source.getPath());
        return RecoloredTextures.copy(source, stone, (light, x, y) -> {
            int grain = Math.floorMod((x * 73856093) ^ (y * 19349663), GRAIN * 2 + 1) - GRAIN;
            int gray = Math.max(0, Math.min(255, DARK + Math.round(light * RANGE) + grain));
            // Um tom levemente quente, como pedra de verdade
            return Math.min(255, gray + 3) << 16 | gray << 8 | Math.max(0, gray - 3);
        });
    }
}
