package com.drigohhh.megusmporigins.inkling.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.neoforge.client.model.pipeline.VertexConsumerWrapper;

// Os buffers de desenho com a cor de tudo quase zerada e puxada para o roxo: qualquer modelo sai preto, feito de tinta,
// com a textura dele só insinuada. Os Soldados de Tinta (os clones e os bichos) são desenhados por aqui.
public record InkBuffers(MultiBufferSource delegate) implements MultiBufferSource {
    private static final float RED = 0.10f;
    private static final float GREEN = 0.075f;
    private static final float BLUE = 0.145f;

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        return new InkConsumer(this.delegate.getBuffer(type));
    }

    private static final class InkConsumer extends VertexConsumerWrapper {
        InkConsumer(VertexConsumer parent) {
            super(parent);
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            this.parent.setColor((int) (red * RED), (int) (green * GREEN), (int) (blue * BLUE), alpha);
            return this;
        }
    }
}
