package com.drigohhh.megusmporigins.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.model.pipeline.VertexConsumerWrapper;

import java.util.function.UnaryOperator;

// Um jogador desenhado de novo com a cor e a opacidade de cada vértice mudadas, de dentro do RenderPlayerEvent.Pre: a
// forma espectral do Fragmentado (translúcida, SpectralFormClient) e a sombra do pacto da Tocha Escura (preta e
// translúcida, DarkTorchClient); e, com outras texturas, o preto e branco do Weapon Master (GrayPlayerRender). A skin do
// jogador já é desenhada com um RenderType que aceita transparência (entityTranslucent), só que opaca; as camadas
// (armadura, itens na mão) vêm junto. Quem usa chama em LOWEST: se outro poder já escondeu o jogador (cancelando o
// evento), ele continua escondido.
public final class TintedPlayerRender {
    // O jogador é desenhado de novo de dentro do próprio evento; sem isso o evento entraria em laço
    private static boolean redrawing;

    private TintedPlayerRender() {}

    public static boolean isRedrawing() {
        return redrawing;
    }

    // rgb multiplica as três cores (1 = a cor normal, 0 = preto); alpha multiplica a opacidade
    public static void redraw(RenderPlayerEvent.Pre event, float rgb, float alpha) {
        redraw(event, source -> type -> new Tinted(source.getBuffer(type), rgb, alpha));
    }

    // O mesmo, com o desenho passando por onde quem chama quiser (as texturas trocadas do GrayPlayerRender)
    public static void redraw(RenderPlayerEvent.Pre event, UnaryOperator<MultiBufferSource> through) {
        if (redrawing || !(event.getEntity() instanceof AbstractClientPlayer player)) {
            return;
        }
        event.setCanceled(true);
        float partialTick = event.getPartialTick();
        redrawing = true;
        try {
            event.getRenderer().render(player, player.getViewYRot(partialTick), partialTick, event.getPoseStack(),
                    through.apply(event.getMultiBufferSource()), event.getPackedLight());
        } finally {
            redrawing = false;
        }
    }

    private static final class Tinted extends VertexConsumerWrapper {
        private final float rgb;
        private final float alpha;

        Tinted(VertexConsumer parent, float rgb, float alpha) {
            super(parent);
            this.rgb = rgb;
            this.alpha = alpha;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            parent.setColor(Math.round(r * rgb), Math.round(g * rgb), Math.round(b * rgb), Math.round(a * alpha));
            return this;
        }
    }
}
