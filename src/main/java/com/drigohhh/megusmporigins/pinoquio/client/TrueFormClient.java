package com.drigohhh.megusmporigins.pinoquio.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.pinoquio.TrueForm;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

// O windup da Forma Verdadeira, lado do cliente: o corpo do Pinóquio treme no lugar (visto por todos; o estado vem do
// atributo sincronizado megusmp_origins:true_form). As partículas e os sons vêm do servidor (TrueForm).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class TrueFormClient {
    private static final float SHAKE = 0.06f;
    private static final RandomSource RANDOM = RandomSource.create();
    // Quem teve a pose empurrada neste quadro (para desfazer no Post)
    private static final Set<Player> SHAKEN = Collections.newSetFromMap(new WeakHashMap<>());

    private TrueFormClient() {}

    // LOWEST: se outro poder esconder o jogador (cancelando), não há o que desfazer depois
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderPre(RenderPlayerEvent.Pre event) {
        Player player = event.getEntity();
        if (!TrueForm.isWindingUp(player)) {
            return;
        }
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate((RANDOM.nextFloat() - 0.5f) * SHAKE, (RANDOM.nextFloat() - 0.5f) * SHAKE * 0.5f,
                (RANDOM.nextFloat() - 0.5f) * SHAKE);
        SHAKEN.add(player);
    }

    @SubscribeEvent
    public static void onRenderPost(RenderPlayerEvent.Post event) {
        if (SHAKEN.remove(event.getEntity())) {
            event.getPoseStack().popPose();
        }
    }
}
