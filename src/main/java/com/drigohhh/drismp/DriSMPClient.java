package com.drigohhh.drismp;

import com.drigohhh.drismp.registry.tests.TestEntities;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = DriSMP.MODID, value = Dist.CLIENT)
public class DriSMPClient {

    @SubscribeEvent
    public static void registerEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(TestEntities.BLOOD_CIRCLE.get(), NoopRenderer::new);
        event.registerEntityRenderer(TestEntities.BLOOD_SPHERE.get(), NoopRenderer::new);
        event.registerEntityRenderer(TestEntities.PLASMA_BITE.get(), NoopRenderer::new);
    }
}