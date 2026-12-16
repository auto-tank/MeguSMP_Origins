package com.drigohhh.megusmporigins.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;

// Os buffers de desenho com a cor de cada vértice multiplicada por brightness (escurecida) e, se alpha não for negativo,
// com a transparência trocada por ela (só tem efeito nos tipos de desenho translúcidos). Os mobs de piche (TarClient,
// quase pretos) e o corpo da Repatriação (IllusionCloneRenderer, um fantasma cinza translúcido) usam.
public record TintedBuffers(MultiBufferSource delegate, float brightness, int alpha) implements MultiBufferSource {
    @Override
    public VertexConsumer getBuffer(RenderType type) {
        return new TintedConsumer(delegate.getBuffer(type), brightness, alpha);
    }

    private record TintedConsumer(VertexConsumer delegate, float brightness, int alpha) implements VertexConsumer {
        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            delegate.addVertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            delegate.setColor((int) (red * brightness), (int) (green * brightness), (int) (blue * brightness),
                    this.alpha < 0 ? alpha : this.alpha);
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            delegate.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            delegate.setUv1(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            delegate.setUv2(u, v);
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            delegate.setNormal(x, y, z);
            return this;
        }
    }
}
