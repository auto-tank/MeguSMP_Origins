package com.drigohhh.megusmporigins.fragmentado.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.client.TintedPlayerRender;
import com.drigohhh.megusmporigins.fragmentado.SpectralForm;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

// Forma espectral do Fragmentado, lado do cliente (o estado vem dos atributos sincronizados, ver SpectralForm):
// - quem está na forma espectral vê as bordas da tela desbotadas, sem cor e meio enevoadas, e o centro normal
//   (shader spectral_form, com o programa próprio spectral_vignette);
// - todo jogador na forma espectral é desenhado translúcido, para os outros e para ele mesmo em terceira pessoa.
// Liga e desliga o shader como o Fora do Rascunho (OutOfDraftView); cada um só mexe no seu próprio shader.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class SpectralFormClient {
    private static final ResourceLocation SHADER =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "shaders/post/spectral_form.json");
    // Se o shader se perder (F3+T, troca de câmera), tenta de novo a cada segundo, não a cada tick
    private static final int SHADER_RETRY_TICKS = 20;
    // Opacidade da skin na forma espectral (1 = normal)
    private static final float SKIN_ALPHA = 0.45f;

    private static int shaderRetry;

    private SpectralFormClient() {}

    // Tangível (o Phantom Fantasia depois do Julgamento), ele volta a ver as cores e a ser desenhado inteiro
    private static boolean isLocalSpectral() {
        LocalPlayer me = Minecraft.getInstance().player;
        return me != null && SpectralForm.isUntouchable(me);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        GameRenderer renderer = minecraft.gameRenderer;
        PostChain current = renderer.currentEffect();
        boolean ours = current != null && current.getName().equals(SHADER.toString());
        if (isLocalSpectral()) {
            if (!ours && shaderRetry-- <= 0) {
                renderer.loadEffect(SHADER);
                shaderRetry = SHADER_RETRY_TICKS;
            }
        } else {
            shaderRetry = 0;
            if (ours) {
                // Devolve o efeito que a câmera teria normalmente (creeper/aranha/enderman no espectador) ou nenhum
                renderer.checkEntityPostEffect(minecraft.getCameraEntity());
            }
        }
    }

    // Desenhado de novo com a opacidade de cada vértice reduzida (TintedPlayerRender). LOWEST: se outro poder já
    // escondeu o jogador (cancelando o evento), ele continua escondido.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (!TintedPlayerRender.isRedrawing() && SpectralForm.isUntouchable(event.getEntity())) {
            TintedPlayerRender.redraw(event, 1.0f, SKIN_ALPHA);
        }
    }
}
