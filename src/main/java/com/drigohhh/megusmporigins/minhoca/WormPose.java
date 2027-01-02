package com.drigohhh.megusmporigins.minhoca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

// A minhoca deitada: a Aquática fora d'água (se rasteja) e a Deserta dentro da terra. Roda nos dois lados, antes de o
// jogo escolher a pose do tick: o cliente do próprio jogador escolhe a dele sozinho.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class WormPose {
    // Quem nós deitamos (o objeto do servidor e o do cliente são diferentes, e no singleplayer as duas threads passam aqui)
    private static final Map<Player, Boolean> LYING = Collections.synchronizedMap(new WeakHashMap<>());

    private WormPose() {}

    private static boolean shouldLie(Player player) {
        if (!CosmicWorm.isWorm(player) || player.isPassenger() || player.isSleeping()) {
            return false;
        }
        if (CosmicWorm.isBurrowed(player)) {
            return true;
        }
        return CosmicWorm.form(player) == WormForm.AQUATIC && !player.isInWater() && !player.getAbilities().flying
                && !player.isFallFlying();
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Pre event) {
        Player player = event.getEntity();
        if (shouldLie(player)) {
            if (player.getForcedPose() != Pose.SWIMMING) {
                player.setForcedPose(Pose.SWIMMING);
            }
            LYING.put(player, true);
        } else if (LYING.remove(player) != null && player.getForcedPose() == Pose.SWIMMING) {
            player.setForcedPose(null);
        }
    }
}
