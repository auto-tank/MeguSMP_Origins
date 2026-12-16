package com.drigohhh.megusmporigins.oath.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.oath.OathRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.Map;
import java.util.WeakHashMap;

// O nome acima da cabeça é montado no cliente (com a cor do juramento, ver Oaths.onNameFormat) e guardado: quando o
// juramento de alguém chega ou muda, o cliente monta de novo
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class OathClient {
    private static final int REFRESH_INTERVAL = 20;
    private static final Map<Player, Integer> PAINTED = new WeakHashMap<>();

    private OathClient() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || level.getGameTime() % REFRESH_INTERVAL != 0) {
            return;
        }
        for (AbstractClientPlayer player : level.players()) {
            int oath = (int) player.getAttributeValue(OathRegistry.OATH);
            Integer painted = PAINTED.put(player, oath);
            if (painted == null || painted != oath) {
                player.refreshDisplayName();
            }
        }
    }
}
