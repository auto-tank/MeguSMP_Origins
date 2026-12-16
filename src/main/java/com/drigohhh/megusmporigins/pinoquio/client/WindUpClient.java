package com.drigohhh.megusmporigins.pinoquio.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.pinoquio.WindUp;
import com.drigohhh.megusmporigins.registry.pinoquio.PinoquioRegistry;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.Map;
import java.util.WeakHashMap;

// Dar Corda, lado do cliente: enquanto a corda de um Pinóquio está solta (atributo megusmp_origins:wind_up maior que 0), o coração
// bate em loop a 70% do volume (o mesmo som do Órgão P caído no chão, pinoquio.heart_pulse), preso a ele, e para na
// hora em que a corda desenrola, trava ou ele some.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class WindUpClient {
    private static final float HEARTBEAT_VOLUME = 0.7f;

    private static final Map<Player, PlayerLoopSound> PLAYING = new WeakHashMap<>();

    private WindUpClient() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        PlayerLoopSound.update(PLAYING, PinoquioRegistry.HEART_PULSE.get(), WindUp::isWound, HEARTBEAT_VOLUME);
    }
}
