package com.drigohhh.drismp.pinoquio.client;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.pinoquio.WindUp;
import com.drigohhh.drismp.registry.pinoquio.PinoquioRegistry;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.Map;
import java.util.WeakHashMap;

// Dar Corda, lado do cliente: enquanto a corda de um Pinóquio está solta (atributo drismp:wind_up maior que 0), o motor
// do coração zumbe em loop a 70% do volume, preso a ele, e para na hora em que a corda desenrola, trava ou ele some.
@EventBusSubscriber(modid = DriSMP.MODID, value = Dist.CLIENT)
public final class WindUpClient {
    private static final float MOTOR_VOLUME = 0.7f;

    private static final Map<Player, PlayerLoopSound> PLAYING = new WeakHashMap<>();

    private WindUpClient() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        PlayerLoopSound.update(PLAYING, PinoquioRegistry.WIND_UP_MOTOR.get(), WindUp::isWound, MOTOR_VOLUME);
    }
}
