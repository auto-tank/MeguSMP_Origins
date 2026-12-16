package com.drigohhh.megusmporigins.mediador.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.mediador.Graviton;
import com.drigohhh.megusmporigins.mediador.HiggsMeter;
import com.drigohhh.megusmporigins.registry.mediador.MediadorRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.extensions.common.IClientMobEffectExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

// Graviton, lado do cliente: o puxão no próprio jogador (o movimento dele é do cliente). O servidor decide quem é
// puxado (ver Graviton) e põe nele a marca escondida megusmp_origins:graviton_pull, com a proximidade no nível; aqui, antes do
// movimento do tick, ele é puxado até a singularidade mais perto (o Mediador em criticalidade, que todos os clientes
// por perto conhecem pelos atributos sincronizados) e, no ar, para o chão.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class GravitonClient {
    private GravitonClient() {}

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Pre event) {
        if (!(event.getEntity() instanceof LocalPlayer player) || player != Minecraft.getInstance().player
                || player.isSpectator() || player.isPassenger()) {
            return;
        }
        MobEffectInstance pull = player.getEffect(MediadorRegistry.GRAVITON_PULL);
        if (pull == null) {
            return;
        }
        Player singularity = nearestSingularity(player);
        if (singularity == null) {
            return;
        }
        double closeness = Math.min(1.0, pull.getAmplifier() / (double) Graviton.PULL_LEVELS);
        player.setDeltaMovement(Graviton.pulled(player, player.getDeltaMovement(), Graviton.singularity(singularity), closeness));
    }

    private static Player nearestSingularity(LocalPlayer me) {
        Player best = null;
        double bestDistance = (Graviton.MAX_RADIUS + 2) * (Graviton.MAX_RADIUS + 2);
        for (Player other : me.level().players()) {
            if (other == me || !HiggsMeter.isCritical(other)) {
                continue;
            }
            double distance = other.distanceToSqr(me);
            if (distance < bestDistance) {
                best = other;
                bestDistance = distance;
            }
        }
        return best;
    }

    // A marca não aparece em lugar nenhum
    @SubscribeEvent
    public static void onRegisterClientExtensions(RegisterClientExtensionsEvent event) {
        event.registerMobEffect(new IClientMobEffectExtensions() {
            @Override
            public boolean isVisibleInInventory(MobEffectInstance instance) {
                return false;
            }

            @Override
            public boolean isVisibleInGui(MobEffectInstance instance) {
                return false;
            }
        }, MediadorRegistry.GRAVITON_PULL.get());
    }
}
