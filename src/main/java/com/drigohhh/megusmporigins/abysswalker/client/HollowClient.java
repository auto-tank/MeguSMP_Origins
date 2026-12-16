package com.drigohhh.megusmporigins.abysswalker.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.abysswalker.TheHollow;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

// World border invisível no The Hollow: a parede continua lá (o jogador esbarra nela), mas enquanto ele está na
// dimensão a textura do campo de força do vanilla é trocada por uma totalmente transparente (o shader descarta
// pixels com alpha 0, então nada aparece). Ao sair, a textura original volta a ser carregada.
// Roda no começo do tick do cliente, que vem depois dos pacotes de troca de dimensão e antes do primeiro quadro.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class HollowClient {
    private static final ResourceLocation FORCEFIELD = ResourceLocation.withDefaultNamespace("textures/misc/forcefield.png");

    private static boolean borderHidden;

    private HollowClient() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Pre event) {
        Minecraft minecraft = Minecraft.getInstance();
        boolean inHollow = minecraft.level != null && TheHollow.isHollow(minecraft.level);
        if (inHollow == borderHidden) {
            return;
        }
        borderHidden = inHollow;
        TextureManager textures = minecraft.getTextureManager();
        if (inHollow) {
            // Imagem 1x1 zerada: pixel totalmente transparente
            textures.register(FORCEFIELD, new DynamicTexture(new NativeImage(1, 1, true)));
        } else {
            // Sem registro, o TextureManager carrega de novo a textura original na próxima vez que a border for desenhada
            textures.release(FORCEFIELD);
        }
    }
}
