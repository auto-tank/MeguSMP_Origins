package com.drigohhh.megusmporigins.bruxa.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.bruxa.BroomEntity;
import com.drigohhh.megusmporigins.registry.bruxa.BruxaRegistry;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

// Locomotiva Espectral, lado do cliente: registra o desenho da vassoura e senta a bruxa de lado nela (as pernas para
// fora, como na amazona), só no desenho: o corpo gira SIDE_OFFSET graus em relação à vassoura e a cabeça acompanha o
// olhar dela até HEAD_LIMIT graus para cada lado do corpo. Os ângulos de verdade voltam no fim do desenho.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class BroomClient {
    // Negativo: o corpo vira para a esquerda da direção do voo, então a vassoura vai para a direita dela
    private static final float SIDE_OFFSET = -90.0f;
    private static final float HEAD_LIMIT = 70.0f;

    private static boolean swapped;
    private static float bodyRot;
    private static float bodyRotO;
    private static float headRot;
    private static float headRotO;

    private BroomClient() {}

    @SubscribeEvent
    public static void registerEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(BruxaRegistry.BROOM.get(), BroomRenderer::new);
    }

    // LOWEST: depois de qualquer mod que cancele o desenho do jogador (cancelado, o Post não vem e não haveria como
    // devolver os ângulos)
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderPlayerPre(RenderPlayerEvent.Pre event) {
        Player player = event.getEntity();
        if (!(player.getVehicle() instanceof BroomEntity broom)) {
            return;
        }
        float partial = event.getPartialTick();
        float body = Mth.rotLerp(partial, broom.yRotO, broom.getYRot()) + SIDE_OFFSET;
        float look = Mth.rotLerp(partial, player.yHeadRotO, player.yHeadRot);
        float head = body + Mth.clamp(Mth.wrapDegrees(look - body), -HEAD_LIMIT, HEAD_LIMIT);

        bodyRot = player.yBodyRot;
        bodyRotO = player.yBodyRotO;
        headRot = player.yHeadRot;
        headRotO = player.yHeadRotO;
        swapped = true;
        player.yBodyRot = body;
        player.yBodyRotO = body;
        player.yHeadRot = head;
        player.yHeadRotO = head;
    }

    @SubscribeEvent
    public static void onRenderPlayerPost(RenderPlayerEvent.Post event) {
        if (!swapped) {
            return;
        }
        swapped = false;
        Player player = event.getEntity();
        player.yBodyRot = bodyRot;
        player.yBodyRotO = bodyRotO;
        player.yHeadRot = headRot;
        player.yHeadRotO = headRotO;
    }
}
