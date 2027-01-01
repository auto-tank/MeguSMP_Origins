package com.drigohhh.megusmporigins.interprete;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.interprete.InterpreteRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

// We all float down here (power megusmp_origins:interprete_dos_ventos/we_all_float_down_here, só no Intérprete dos
// Ventos Evoluído, pelo comando /megusmp_origins_float_down): todos num raio de 67 blocos levitam por 5s (Levitação II).
// Pega jogadores e mobs, os aliados (time do FTB Teams) inclusive; só ficam de fora o próprio Intérprete e os bichos e
// invocações dele e dos aliados. Recarga de 90s desde o uso, com o relógio da casca de shulker (SkillClock.FLOAT_DOWN,
// só a recarga).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class FloatDown {
    private static final double RANGE = 67.0;
    private static final int LEVITATION_TICKS = 5 * 20;
    private static final int LEVITATION_AMPLIFIER = 1;
    private static final int COOLDOWN_TICKS = 90 * 20;

    private FloatDown() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_float_down")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void use(ServerPlayer player) {
        if (!WindFlight.isInterpreter(player) || !SkillClocks.freshPress(player, SkillClock.FLOAT_DOWN)
                || player.isSpectator() || player.isDeadOrDying()) {
            return;
        }
        SkillClocks.clampStoredTime(player, InterpreteRegistry.FLOAT_DOWN_USED, 0L);
        if (SkillClocks.refuseIfCooling(player, player.getData(InterpreteRegistry.FLOAT_DOWN_USED), COOLDOWN_TICKS,
                "We all float down here")) {
            return;
        }
        ServerLevel level = player.serverLevel();
        player.setData(InterpreteRegistry.FLOAT_DOWN_USED, level.getGameTime());
        double rangeSqr = RANGE * RANGE;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(RANGE),
                e -> e != player && e.distanceToSqr(player) <= rangeSqr)) {
            if (!target.isAlive() || target.isSpectator() || target instanceof ArmorStand
                    || (!(target instanceof Player) && MediadorAllies.isAlly(player, target))) {
                continue;
            }
            target.addEffect(new MobEffectInstance(MobEffects.LEVITATION, LEVITATION_TICKS, LEVITATION_AMPLIFIER), player);
            level.sendParticles(ParticleTypes.SMALL_GUST, target.getX(), target.getY() + 0.1, target.getZ(), 3,
                    0.3, 0.05, 0.3, 0);
        }
        level.sendParticles(ParticleTypes.GUST_EMITTER_LARGE, player.getX(), player.getY() + 0.5, player.getZ(), 1, 0, 0, 0, 0);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_WIND_CHARGE_BURST.value(),
                SoundSource.PLAYERS, 3.0f, 0.6f);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_JUMP,
                SoundSource.PLAYERS, 3.0f, 0.5f);
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        long used = player.getData(InterpreteRegistry.FLOAT_DOWN_USED);
        SkillClocks.sync(player, SkillClock.FLOAT_DOWN, WindFlight.isInterpreter(player), 0L, 0, 0L, 0,
                used == 0L ? 0L : used + COOLDOWN_TICKS, COOLDOWN_TICKS);
    }
}
