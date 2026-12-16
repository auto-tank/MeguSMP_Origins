package com.drigohhh.megusmporigins.pinoquio.client;

import com.drigohhh.megusmporigins.client.DroppedItemRenderer;
import com.drigohhh.megusmporigins.entity.pinoquio.DroppedHeartEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

// Desenha o Órgão P caído como um item no chão, tremendo como um relógio que ainda está dando corda
public class DroppedHeartRenderer extends DroppedItemRenderer<DroppedHeartEntity> {
    private static final float SHAKE = 0.015f;

    public DroppedHeartRenderer(EntityRendererProvider.Context context) {
        super(context, SHAKE);
    }
}
