package com.drigohhh.megusmporigins.interprete;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.interprete.InterpreteRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.SimpleExplosionDamageCalculator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// Queda: numa queda de 12 blocos ou mais, o Intérprete dos Ventos joga uma wind charge nos próprios pés pouco antes de
// tocar o chão, e a rajada anula o dano. Recarga de 2 min a partir do uso, com o relógio da wind charge acima da fome
// (SkillClock.WIND_CUSHION, só a recarga).
// - Antes do chão (onPlayerTick): o servidor só conhece as posições que o cliente manda, então a velocidade da queda sai
//   delas. Com o chão (o que colide com ele, inclusive líquidos, ver FluidStride) ao alcance de uns 2 ticks de queda e a
//   queda toda dando 12+, a rajada sai: zera a queda, dá um pulinho para cima e a próxima batida no chão (em até 2s)
//   não dá dano, mesmo que o pulinho chegue atrasado ao cliente.
// - No chão (onFall): se a batida chegou antes de a rajada sair (ping, lag, cair em cima de um barco), ela sai ali
//   mesmo e o dano é anulado igual.
// - A rajada é a da wind charge (partículas, som e empurrão em quem estiver perto, sem dano), mas não mexe em blocos
//   (portas, botões) e não empurra o próprio Intérprete.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class WindCushion {
    private static final int COOLDOWN_TICKS = 2 * 60 * 20;
    private static final float MIN_FALL = 12.0f;
    // Até quando a batida no chão depois da rajada fica sem dano
    private static final int CUSHION_TICKS = 40;
    // Mais rápido que isso por tick não é queda (a terminal é ~3,9): foi teletransporte, pérola, troca de dimensão...
    private static final double MAX_FALL_SPEED = 4.5;
    private static final float BURST_RADIUS = 1.2f;
    private static final double BOUNCE = 0.42;
    // A da wind charge do jogador, sem mexer em blocos nem empurrar os aliados dele (time do FTB Teams)
    private static ExplosionDamageCalculator windBurst(ServerPlayer player) {
        return new SimpleExplosionDamageCalculator(false, false, Optional.of(1.22f), Optional.empty()) {
            @Override
            public float getKnockbackMultiplier(Entity entity) {
                return entity != player && MediadorAllies.isAlly(player, entity) ? 0.0f : super.getKnockbackMultiplier(entity);
            }
        };
    }

    // Só no servidor: onde cada jogador estava no tick anterior e até quando a queda já aparada não dá dano
    private static final Map<UUID, Vec3> LAST_POS = new HashMap<>();
    private static final Map<UUID, Long> CUSHIONED_UNTIL = new HashMap<>();

    private WindCushion() {}

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean interpreter = WindFlight.isInterpreter(player);
        long used = player.getData(InterpreteRegistry.CUSHION_USED);
        SkillClocks.sync(player, SkillClock.WIND_CUSHION, interpreter, 0L, 0, 0L, 0,
                used == 0L ? 0L : used + COOLDOWN_TICKS, COOLDOWN_TICKS);

        Vec3 last = LAST_POS.put(player.getUUID(), player.position());
        if (!interpreter || last == null || !ready(player) || player.isCreative() || player.isSpectator()
                || player.onGround() || player.getAbilities().flying || player.isFallFlying()
                || player.isInWater() || player.isInLava() || player.isPassenger()) {
            return;
        }
        double speed = last.y - player.getY();
        if (speed <= 0 || speed > MAX_FALL_SPEED) {
            return;
        }
        double ground = groundBelow(player, Math.max(1.5, speed * 2 + 0.5));
        if (ground < 0 || player.fallDistance + ground < MIN_FALL) {
            return;
        }
        cushion(player);
        CUSHIONED_UNTIL.put(player.getUUID(), player.level().getGameTime() + CUSHION_TICKS);
        // A rajada segura a queda: um pulinho para cima, mantendo o embalo para os lados
        Vec3 motion = new Vec3(player.getX() - last.x, BOUNCE, player.getZ() - last.z);
        player.setDeltaMovement(motion);
        player.connection.send(new ClientboundSetEntityMotionPacket(player.getId(), motion));
    }

    @SubscribeEvent
    public static void onFall(LivingFallEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !WindFlight.isInterpreter(player)) {
            return;
        }
        Long until = CUSHIONED_UNTIL.remove(player.getUUID());
        if (until != null && player.level().getGameTime() <= until) {
            event.setCanceled(true);
            return;
        }
        if (event.getDistance() >= MIN_FALL && ready(player) && !player.isCreative() && !player.isSpectator()) {
            event.setCanceled(true);
            cushion(player);
        }
    }

    private static boolean ready(ServerPlayer player) {
        long used = player.getData(InterpreteRegistry.CUSHION_USED);
        long left = used + COOLDOWN_TICKS - player.level().getGameTime();
        // left acima da recarga inteira: o tempo do mundo voltou (mundo trocado), então não prende a skill
        return used == 0L || left <= 0 || left > COOLDOWN_TICKS;
    }

    // Quanto falta até o topo do que está abaixo dos pés, até reach blocos (-1 = nada ao alcance). Usa a colisão do
    // próprio jogador: um líquido conta como chão enquanto ele anda sobre líquidos.
    private static double groundBelow(ServerPlayer player, double reach) {
        AABB box = player.getBoundingBox();
        AABB below = new AABB(box.minX, box.minY - reach, box.minZ, box.maxX, box.minY, box.maxZ);
        double top = Double.NEGATIVE_INFINITY;
        for (VoxelShape shape : player.level().getBlockCollisions(player, below)) {
            if (shape.isEmpty()) {
                continue;
            }
            double y = shape.max(Direction.Axis.Y);
            if (y <= box.minY + 1.0e-4 && y > top) {
                top = y;
            }
        }
        return top == Double.NEGATIVE_INFINITY ? -1 : box.minY - top;
    }

    // A wind charge nos pés: gasta a recarga, zera a queda e solta a rajada
    private static void cushion(ServerPlayer player) {
        player.setData(InterpreteRegistry.CUSHION_USED, player.level().getGameTime());
        player.resetFallDistance();
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WIND_CHARGE_THROW,
                SoundSource.PLAYERS, 0.5f, 0.6f);
        player.serverLevel().explode(player, null, windBurst(player), player.getX(), player.getY(), player.getZ(), BURST_RADIUS,
                false, Level.ExplosionInteraction.NONE, ParticleTypes.GUST_EMITTER_SMALL, ParticleTypes.GUST_EMITTER_LARGE,
                SoundEvents.WIND_CHARGE_BURST);
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        LAST_POS.remove(event.getEntity().getUUID());
        CUSHIONED_UNTIL.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        LAST_POS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_POS.remove(event.getEntity().getUUID());
        CUSHIONED_UNTIL.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        LAST_POS.clear();
        CUSHIONED_UNTIL.clear();
    }
}
