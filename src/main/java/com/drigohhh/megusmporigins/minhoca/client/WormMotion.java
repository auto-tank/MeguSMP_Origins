package com.drigohhh.megusmporigins.minhoca.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.minhoca.CosmicWorm;
import com.drigohhh.megusmporigins.minhoca.DesertForm;
import com.drigohhh.megusmporigins.minhoca.WormFlight;
import com.drigohhh.megusmporigins.minhoca.WormForm;
import com.drigohhh.megusmporigins.registry.minhoca.MinhocaRegistry;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.ArrayList;
import java.util.List;

// Os movimentos da Minhoca Cósmica que só o cliente dela pode fazer (é ele quem move o jogador):
// - o voo com tempo (WormFlight): não passa da altura da forma acima do chão e não corre voando, como o da Composição
//   Fantasmagórica (GhostFlightClient);
// - a Espacial longe de casa: não corre. Com o passo encurtado para menos de 0,8 o próprio jogo não deixa a corrida
//   começar, nem pela tecla nem pelos dois toques;
// - a Deserta embaixo da terra: voa por dentro dos blocos escaváveis (DesertForm), para onde olha, parando no que não se
//   escava. Este evento vem depois de o jogo apagar o noPhysics do tick e antes do movimento: é aqui que ele é religado.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class WormMotion {
    private static final double DRIFT_DOWN = -0.1;
    private static final double OVER_LIMIT_TOLERANCE = 0.5;
    private static final double AIR_DRAG = 0.91;
    private static final float NO_SPRINT_STEP = 0.79f;
    // Quanto da velocidade nova entra a cada tick embaixo da terra
    private static final double DIG_SMOOTHING = 0.45;
    private static final double ENTER_SPEED = 0.16;

    private static int burrowedTicks;
    private static Vec3 digMotion = Vec3.ZERO;

    private WormMotion() {}

    // Dentro da terra agora (para a visão, EarthVeil)
    static boolean isInsideEarth() {
        return burrowedTicks > 3;
    }

    private static double flightLimit(LocalPlayer me) {
        if (!me.getAbilities().flying || me.isCreative() || me.isSpectator()) {
            return 0;
        }
        WormFlight.Mode mode = WormFlight.mode(me);
        return mode == WormFlight.Mode.FREE ? 0 : mode.height;
    }

    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!(event.getEntity() instanceof LocalPlayer me)) {
            return;
        }
        if (!CosmicWorm.isWorm(me)) {
            burrowedTicks = 0;
            return;
        }
        if (CosmicWorm.isBurrowed(me)) {
            dig(me, event.getInput());
            return;
        }
        burrowedTicks = 0;
        digMotion = Vec3.ZERO;
        Input input = event.getInput();
        if (CosmicWorm.form(me) == WormForm.SPATIAL && CosmicWorm.power(me) < 1 && !me.isCreative()) {
            input.forwardImpulse *= NO_SPRINT_STEP;
            input.leftImpulse *= NO_SPRINT_STEP;
        }
        double limit = flightLimit(me);
        if (limit > 0) {
            keepBelow(me, input, limit);
        }
    }

    // ===== O voo com altura máxima =====

    private static void keepBelow(LocalPlayer me, Input input, double limit) {
        double height = heightAboveGround(me, limit);
        if (height < limit) {
            return;
        }
        input.jumping = false;
        Vec3 motion = me.getDeltaMovement();
        if (height > limit + OVER_LIMIT_TOLERANCE) {
            me.setDeltaMovement(motion.x, Math.min(motion.y, DRIFT_DOWN), motion.z);
        } else if (motion.y > 0) {
            me.setDeltaMovement(motion.x, 0.0, motion.z);
        }
    }

    private static double heightAboveGround(LocalPlayer me, double limit) {
        Vec3 feet = me.position();
        BlockHitResult hit = me.level().clip(new ClipContext(feet, feet.subtract(0, limit + 1, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, me));
        return hit.getType() == HitResult.Type.MISS ? limit + 1 : feet.y - hit.getLocation().y;
    }

    // Depois do movimento e antes de o cliente mandar a posição: sem correr voando
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof LocalPlayer me) || !CosmicWorm.isWorm(me) || flightLimit(me) <= 0) {
            return;
        }
        if (me.isSprinting()) {
            me.setSprinting(false);
        }
        double max = me.getAbilities().getFlyingSpeed() / (1.0 - AIR_DRAG);
        Vec3 motion = me.getDeltaMovement();
        double horizontal = motion.horizontalDistance();
        if (horizontal > max) {
            me.setDeltaMovement(motion.x * max / horizontal, motion.y, motion.z * max / horizontal);
        }
    }

    // ===== Embaixo da terra =====

    private static void dig(LocalPlayer me, Input input) {
        burrowedTicks++;
        boolean inside = DesertForm.touches(me.level(), DesertForm.body(me), true);
        boolean entering = burrowedTicks <= DesertForm.ENTER_TICKS && !inside;
        if (!inside && !entering) {
            // Saiu da terra: o corpo volta a cair e a bater nos blocos, e o servidor logo encerra a escavação
            digMotion = Vec3.ZERO;
            return;
        }
        me.noPhysics = true;
        Vec3 wanted = entering ? new Vec3(0, -ENTER_SPEED, 0) : wanted(me, input);
        digMotion = entering ? wanted : digMotion.lerp(wanted, DIG_SMOOTHING);
        // Com a metade de cima do corpo fora da terra ele não sobe mais: escavar não é voar
        AABB body = DesertForm.body(me);
        if (digMotion.y > 0 && !DesertForm.touches(me.level(), body.setMinY(body.getCenter().y), true)) {
            boolean leaving = input.jumping || wanted.y > 0.05;
            // O último impulso, para subir no chão em vez de ficar preso na beirada
            digMotion = new Vec3(digMotion.x, leaving ? 0.25 : 0, digMotion.z);
        }
        digMotion = clamp(me, digMotion);
        me.setDeltaMovement(digMotion);
        me.resetFallDistance();
        me.setSprinting(false);
        input.forwardImpulse = 0;
        input.leftImpulse = 0;
        input.jumping = false;
        input.shiftKeyDown = false;
    }

    // Para onde ele quer ir: a direção do olhar (com o espaço subindo e o agachar descendo)
    private static Vec3 wanted(LocalPlayer me, Input input) {
        Vec3 look = me.getLookAngle();
        Vec3 flat = Vec3.directionFromRotation(0, me.getYRot());
        Vec3 left = new Vec3(flat.z, 0, -flat.x);
        Vec3 way = Vec3.ZERO;
        if (input.up) {
            way = way.add(look);
        }
        if (input.down) {
            way = way.subtract(look);
        }
        if (input.left) {
            way = way.add(left);
        }
        if (input.right) {
            way = way.subtract(left);
        }
        if (input.jumping) {
            way = way.add(0, 1, 0);
        }
        if (input.shiftKeyDown) {
            way = way.add(0, -1, 0);
        }
        return way.lengthSqr() < 1.0E-4 ? Vec3.ZERO : way.normalize().scale(DesertForm.digSpeed(me));
    }

    // Para no que não se escava, eixo por eixo, como a colisão do jogo
    private static Vec3 clamp(LocalPlayer me, Vec3 motion) {
        AABB box = me.getBoundingBox();
        List<VoxelShape> walls = new ArrayList<>();
        AABB reach = box.expandTowards(motion).inflate(0.01);
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(reach.minX, reach.minY, reach.minZ),
                BlockPos.containing(reach.maxX, reach.maxY, reach.maxZ))) {
            BlockState state = me.level().getBlockState(pos);
            if (DesertForm.isSolid(me.level(), pos, state) && !state.is(MinhocaRegistry.DIGGABLE)) {
                walls.add(state.getCollisionShape(me.level(), pos).move(pos.getX(), pos.getY(), pos.getZ()));
            }
        }
        if (walls.isEmpty()) {
            return motion;
        }
        double y = Shapes.collide(Direction.Axis.Y, box, walls, motion.y);
        box = box.move(0, y, 0);
        double x = Shapes.collide(Direction.Axis.X, box, walls, motion.x);
        box = box.move(x, 0, 0);
        double z = Shapes.collide(Direction.Axis.Z, box, walls, motion.z);
        return new Vec3(x, y, z);
    }
}
