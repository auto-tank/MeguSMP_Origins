package com.drigohhh.drismp.skyborn.client;

import com.drigohhh.drismp.clowntown.client.SoapBubbleRenderer;
import com.drigohhh.drismp.entity.clowntown.SoapBubbleEntity;
import com.drigohhh.drismp.entity.skyborn.UltimatumBubbleEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

// A bolha do Ultimato: a mesma esfera da bolha de sabão do Clown Town, do mesmo tamanho em volta do preso, só que branca
public class UltimatumBubbleRenderer extends EntityRenderer<UltimatumBubbleEntity> {
    private static final int ALPHA = 95;

    public UltimatumBubbleRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0f;
    }

    @Override
    public void render(UltimatumBubbleEntity bubble, float entityYaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        Entity trapped = bubble.trapped();
        if (trapped == null) {
            return;
        }
        SoapBubbleRenderer.drawSphere(buffer.getBuffer(SoapBubbleRenderer.bubbleType()), poseStack.last().pose(),
                (float) SoapBubbleEntity.radiusFor(trapped), trapped.getBbHeight() / 2.0f,
                bubble.tickCount + partialTicks, 0.0f, ALPHA);
        super.render(bubble, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(UltimatumBubbleEntity bubble) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
