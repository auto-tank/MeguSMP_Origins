package com.drigohhh.megusmporigins.util;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

// Arremessar uma criatura ou um jogador para onde alguém olha, a uma distância certa (a Aversão da Aversão e Zelo e as
// garras do Fragmento de Dragão), pela mesma física do vanilla: a gravidade do próprio alvo, o arrasto do ar e o atrito
// do bloco embaixo dele, contando com chão plano.
// - a parte vertical (olhando para cima) vira altura: reto para cima ele sobe "distance" blocos e cai;
// - a parte horizontal vira distância: na horizontal ele anda "distance" blocos, com um pulinho (HOP) para sair do chão;
// - olhando para baixo, no chão só conta a parte horizontal; no ar ele é jogado para baixo.
public final class Fling {
    private static final double HOP = 0.25;
    private static final double SLAM_SPEED = 1.0;
    private static final double MAX_VERTICAL = 4.0;
    // A física do vanilla para quem anda (LivingEntity.travel): no ar 0,91 na horizontal e 0,98 na vertical por tick
    private static final double AIR_FRICTION = 0.91;
    private static final double VERTICAL_DRAG = 0.98;
    private static final int SIMULATION_TICKS = 200;
    private static final double EPSILON = 1.0E-3;

    private Fling() {}

    // A velocidade que leva o alvo a "distance" blocos na direção "look"
    public static Vec3 velocity(LivingEntity living, Vec3 look, double distance) {
        return velocity(living, look, distance, living.onGround());
    }

    // onGround = true trata o alvo como se saísse do chão (quem é jogado de dentro das garras do Fragmento de Dragão
    // está no ar, mas logo acima dele)
    public static Vec3 velocity(LivingEntity living, Vec3 look, double distance, boolean onGround) {
        double gravity = Math.max(0.0, living.getGravity());
        double horizontalLook = Math.sqrt(look.x * look.x + look.z * look.z);
        double vy;
        if (look.y > 0.0) {
            vy = Math.max(HOP, speedToRise(distance * look.y, gravity));
        } else {
            vy = onGround ? HOP : look.y * SLAM_SPEED;
        }
        if (horizontalLook < EPSILON) {
            return new Vec3(0.0, vy, 0.0);
        }
        BlockPos below = BlockPos.containing(living.getX(), living.getY() - 0.5, living.getZ());
        double groundFriction = living.level().getBlockState(below).getFriction(living.level(), below, living) * AIR_FRICTION;
        // A distância anda junto com a velocidade inicial: basta ver quanto 1 bloco/tick percorre
        double perUnit = horizontalTravel(vy, gravity, onGround, groundFriction);
        double speed = perUnit > EPSILON ? distance * horizontalLook / perUnit : 0.0;
        return new Vec3(look.x / horizontalLook * speed, vy, look.z / horizontalLook * speed);
    }

    // Lança o alvo com essa velocidade (desmontando e tirando da elytra antes)
    public static void launch(LivingEntity living, Vec3 velocity) {
        living.stopRiding();
        if (living instanceof ServerPlayer player && player.isFallFlying()) {
            player.stopFallFlying();
        }
        living.setDeltaMovement(velocity);
        living.hasImpulse = true;
        // Avisa o cliente (o jogador se move pelo próprio cliente)
        living.hurtMarked = true;
    }

    // A velocidade vertical com que o alvo sobe exatamente "height" blocos (busca binária na altura do pico)
    private static double speedToRise(double height, double gravity) {
        double low = 0.0;
        double high = MAX_VERTICAL;
        for (int i = 0; i < 40; i++) {
            double middle = (low + high) / 2.0;
            if (riseOf(middle, gravity) < height) {
                low = middle;
            } else {
                high = middle;
            }
        }
        return high;
    }

    // Até onde sobe quem sai com essa velocidade vertical: move, depois a gravidade e o arrasto (como no vanilla)
    private static double riseOf(double vy, double gravity) {
        double height = 0.0;
        for (int tick = 0; tick < SIMULATION_TICKS && vy > 0.0; tick++) {
            height += vy;
            vy = (vy - gravity) * VERTICAL_DRAG;
        }
        return height;
    }

    // Quanto anda na horizontal quem sai a 1 bloco/tick com essa velocidade vertical: no ar perde 9% por tick, até
    // voltar à altura de onde saiu; no chão, o atrito do bloco (o primeiro tick ainda conta como chão, se saiu dele)
    private static double horizontalTravel(double vy, double gravity, boolean onGround, double groundFriction) {
        double distance = 0.0;
        double speed = 1.0;
        double height = 0.0;
        boolean grounded = onGround;
        for (int tick = 0; tick < SIMULATION_TICKS && speed > 1.0E-4; tick++) {
            double friction = grounded ? groundFriction : AIR_FRICTION;
            distance += speed;
            height += vy;
            grounded = height <= 0.0 && vy <= 0.0;
            if (grounded) {
                height = 0.0;
                vy = 0.0;
            } else {
                vy = (vy - gravity) * VERTICAL_DRAG;
            }
            speed *= friction;
        }
        return distance;
    }
}
