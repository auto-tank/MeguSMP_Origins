package com.drigohhh.megusmporigins.anjo.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.anjo.Angels;
import com.drigohhh.megusmporigins.registry.anjo.AnjoRegistry;
import com.drigohhh.megusmporigins.tecelao.client.IllusionCloneRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

// Os Anjos no cliente: a estátua do Construto (o IllusionCloneRenderer, o mesmo da duplicata do Tecelão e da estátua do
// Pinóquio, com a skin dele em pedra) e o corpo de verdade escondido enquanto ele morre (no lugar fica a estátua)
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class AngelsClient {
    private AngelsClient() {}

    @SubscribeEvent
    public static void registerEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(AnjoRegistry.CONSTRUCT_STATUE.get(), IllusionCloneRenderer::new);
    }

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (event.getEntity().isDeadOrDying() && Angels.isConstruct(event.getEntity())) {
            event.setCanceled(true);
        }
    }
}
