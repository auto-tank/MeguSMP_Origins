package com.drigohhh.megusmporigins.phantomfantasia.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.phantomfantasia.GhostlyComposition;
import com.drigohhh.megusmporigins.phantomfantasia.Poltergeist;
import com.drigohhh.megusmporigins.phantomfantasia.SpiritDuel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

// A flutuação da forma fantasmagórica (e de quem teve o corpo tomado pelo Poltergeist, e do Poltergeist num corpo de
// mob que voa), lado do cliente (que é quem move o próprio jogador): voando, ele não sobe mais de 10 blocos acima do
// chão logo abaixo (bloco ou líquido); acima disso, desce devagar até o limite, e não corre voando. O tempo e o
// descanso do voo ficam no servidor (GhostlyComposition, SpiritDuel).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class GhostFlightClient {
    private static final double DRIFT_DOWN = -0.1;
    private static final double OVER_LIMIT_TOLERANCE = 0.5;
    // O freio do ar no voo vanilla (o que sobra da velocidade a cada tick)
    private static final double AIR_DRAG = 0.91;

    private GhostFlightClient() {}

    private static boolean isGhostFlying(LocalPlayer me) {
        return me.getAbilities().flying && !me.isCreative() && !me.isSpectator()
                && (GhostlyComposition.isGhost(me) || SpiritDuel.isHijacked(me) || Poltergeist.inFlyingBody(me));
    }

    // Antes do vanilla ler o espaço para subir no voo
    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!(event.getEntity() instanceof LocalPlayer me) || !isGhostFlying(me)) {
            return;
        }
        double height = heightAboveGround(me);
        if (height < GhostlyComposition.MAX_FLIGHT_HEIGHT) {
            return;
        }
        event.getInput().jumping = false;
        Vec3 motion = me.getDeltaMovement();
        if (height > GhostlyComposition.MAX_FLIGHT_HEIGHT + OVER_LIMIT_TOLERANCE) {
            me.setDeltaMovement(motion.x, Math.min(motion.y, DRIFT_DOWN), motion.z);
        } else if (motion.y > 0) {
            me.setDeltaMovement(motion.x, 0.0, motion.z);
        }
    }

    // Sem correr voando: o voo fica sempre na velocidade normal. O vanilla liga a corrida antes do movimento de cada
    // tick (e voar correndo dobra a velocidade), então aqui, depois do movimento e antes de o cliente mandar a posição,
    // a corrida é desligada e a velocidade de lado volta ao máximo do voo normal (vale até com a corrida no modo de
    // alternar)
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof LocalPlayer me) || !isGhostFlying(me)) {
            return;
        }
        if (me.isSprinting()) {
            me.setSprinting(false);
        }
        double max = me.getAbilities().getFlyingSpeed() / (1.0 - AIR_DRAG);
        Vec3 motion = me.getDeltaMovement();
        double horizontal = Math.sqrt(motion.x * motion.x + motion.z * motion.z);
        if (horizontal > max) {
            double scale = max / horizontal;
            me.setDeltaMovement(motion.x * scale, motion.y, motion.z * scale);
        }
    }

    private static double heightAboveGround(LocalPlayer me) {
        Vec3 feet = me.position();
        Vec3 below = feet.subtract(0, GhostlyComposition.MAX_FLIGHT_HEIGHT + 1, 0);
        BlockHitResult hit = me.level().clip(new ClipContext(feet, below, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, me));
        return hit.getType() == HitResult.Type.MISS ? GhostlyComposition.MAX_FLIGHT_HEIGHT + 1 : feet.y - hit.getLocation().y;
    }
}
