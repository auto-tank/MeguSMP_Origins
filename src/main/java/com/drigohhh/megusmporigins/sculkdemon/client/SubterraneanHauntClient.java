package com.drigohhh.megusmporigins.sculkdemon.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.sculkdemon.SubterraneanHaunt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Pose;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

// Assombração Subterrânea, lado do cliente (o estado vem do atributo megusmp_origins:burrowed, sincronizado pelo servidor):
// - quem está submerso não é desenhado (corpo, armadura, item na mão e nome); só as partículas o denunciam;
// - o próprio jogador submerso fica na pose de rastejar também no cliente, que é quem decide a pose dele a cada tick
//   (sem isso o cliente o colocaria de pé de novo e a câmera não desceria).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class SubterraneanHauntClient {

    private SubterraneanHauntClient() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me == null) {
            return;
        }
        boolean burrowed = SubterraneanHaunt.isBurrowed(me);
        if (burrowed && me.getForcedPose() != Pose.SWIMMING) {
            me.setForcedPose(Pose.SWIMMING);
        } else if (!burrowed && me.getForcedPose() == Pose.SWIMMING) {
            me.setForcedPose(null);
        }
    }

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (SubterraneanHaunt.isBurrowed(event.getEntity())) {
            event.setCanceled(true);
        }
    }
}
