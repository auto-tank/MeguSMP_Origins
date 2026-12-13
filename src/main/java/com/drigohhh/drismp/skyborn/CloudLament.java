package com.drigohhh.drismp.skyborn;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.registry.skyborn.SkybornRegistry;
import com.drigohhh.drismp.skillclock.SkillClock;
import com.drigohhh.drismp.skillclock.SkillClocks;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Amanhecer: Lamento das Nuvens (tecla 3 da Skyborn; o poder do NeoOrigins só roda /drismp_cloud_lament).
// - Windup de WINDUP_TICKS: uma bolinha branca (só o visual, as chamas brancas do Segundo Sol) vai FORWARD blocos para a
//   frente e sobe até CLOUD_HEIGHT blocos acima de onde saiu, e vira a nuvem escura (partículas) de CLOUD_RADIUS blocos de
//   raio. Debaixo de chuva (o lugar dela pode receber chuva e está chovendo; deserto não conta), o windup é de
//   RAIN_WINDUP_TICKS: a bolinha aparece na frente dela e se desfaz, e a nuvem já está sobre ela.
// - Depois, BOLTS raios, um a cada BOLT_INTERVAL ticks, onde ela estiver mirando (até AIM_RANGE blocos), só debaixo da
//   nuvem: mirando fora, o raio cai na borda mais perto. Cada raio é o raio vanilla (só o desenho e o som) com o dano
//   vanilla (BOLT_DAMAGE em quem estiver em volta, inclusive ela) e fogo branco no lugar do fogo comum (nas criaturas e no
//   chão, onde a área deixar).
// - Recarga de 1min30 a partir do último raio, salva com ela. O relógio (SkillClock.CLOUD_LAMENT) mostra o windup e a
//   tempestade e depois a recarga.
@EventBusSubscriber(modid = DriSMP.MODID)
public final class CloudLament {
    private static final int WINDUP_TICKS = 5 * 20;
    private static final int RAIN_WINDUP_TICKS = 20;
    private static final int FORWARD_TICKS = 15;
    private static final double FORWARD = 5.0;
    private static final double CLOUD_HEIGHT = 30.0;
    private static final double CLOUD_RADIUS = 50.0;
    private static final int BOLTS = 25;
    private static final int BOLT_INTERVAL = 4;
    private static final int STORM_TICKS = BOLTS * BOLT_INTERVAL;
    private static final double AIM_RANGE = 100.0;
    private static final float BOLT_DAMAGE = 5.0f;
    private static final float BOLT_FIRE_SECONDS = 8.0f;
    private static final int COOLDOWN_TICKS = 90 * 20;
    private static final int CLOUD_PARTICLES = 70;
    private static final DustParticleOptions CLOUD_DUST = new DustParticleOptions(new Vector3f(0.16f, 0.16f, 0.19f), 4.0f);

    private static final class Storm {
        final Vec3 origin;
        final Vec3 forward;
        final int windup;
        Vec3 cloud;
        int ticks;
        int bolts;

        Storm(Vec3 origin, Vec3 forward, int windup) {
            this.origin = origin;
            this.forward = forward;
            this.windup = windup;
        }
    }

    // Só no servidor
    private static final Map<UUID, Storm> STORMS = new HashMap<>();

    private CloudLament() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("drismp_cloud_lament")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void use(ServerPlayer player) {
        if (!Skyborn.isSkyborn(player) || !SkillClocks.freshPress(player, SkillClock.CLOUD_LAMENT)
                || STORMS.containsKey(player.getUUID()) || player.isSpectator() || player.isDeadOrDying()) {
            return;
        }
        SkillClocks.clampStoredTime(player, SkybornRegistry.LAMENT_COOLDOWN_END, COOLDOWN_TICKS);
        if (SkillClocks.refuseIfCooling(player, player.getData(SkybornRegistry.LAMENT_COOLDOWN_END), 0,
                "Lamento das Nuvens")) {
            return;
        }
        boolean rain = player.level().isRainingAt(BlockPos.containing(player.getEyePosition()));
        Vec3 look = player.getViewVector(1.0f);
        Vec3 forward = new Vec3(look.x, 0.0, look.z);
        forward = forward.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : forward.normalize();
        Vec3 origin = player.getEyePosition().add(forward.scale(1.0));
        Storm storm = new Storm(origin, forward, rain ? RAIN_WINDUP_TICKS : WINDUP_TICKS);
        if (rain) {
            storm.cloud = player.position().add(0.0, CLOUD_HEIGHT, 0.0);
        }
        STORMS.put(player.getUUID(), storm);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_CHARGE,
                SoundSource.PLAYERS, 1.2f, 0.6f);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (STORMS.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        for (Map.Entry<UUID, Storm> entry : List.copyOf(STORMS.entrySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                STORMS.remove(entry.getKey());
                continue;
            }
            Storm storm = entry.getValue();
            if (!player.isAlive() || !Skyborn.isSkyborn(player)) {
                end(player);
                continue;
            }
            storm.ticks++;
            if (storm.ticks <= storm.windup) {
                windup(player, storm);
            } else {
                storm(player, storm);
            }
        }
    }

    // A bolinha indo para a frente e subindo (ou, na chuva, aparecendo e se desfazendo)
    private static void windup(ServerPlayer player, Storm storm) {
        ServerLevel level = player.serverLevel();
        if (storm.windup == RAIN_WINDUP_TICKS) {
            Vec3 ball = storm.origin.add(storm.forward.scale(1.5));
            if (storm.ticks == storm.windup) {
                level.sendParticles(SkybornRegistry.WHITE_FLAME.get(), ball.x, ball.y, ball.z, 40, 0.3, 0.3, 0.3, 0.12);
                level.sendParticles(ParticleTypes.POOF, ball.x, ball.y, ball.z, 10, 0.2, 0.2, 0.2, 0.05);
            } else {
                level.sendParticles(SkybornRegistry.WHITE_FLAME.get(), ball.x, ball.y, ball.z, 4, 0.1, 0.1, 0.1, 0.01);
            }
        } else {
            Vec3 ball = ballPosition(storm);
            Skyborn.farParticles(level, SkybornRegistry.WHITE_FLAME.get(), ball.x, ball.y, ball.z, 5, 0.12, 0.12, 0.12, 0.02);
            if (storm.ticks == storm.windup) {
                storm.cloud = ball;
                Skyborn.farParticles(level, SkybornRegistry.WHITE_FLAME.get(), ball.x, ball.y, ball.z, 60, 1.5, 1.5, 1.5, 0.2);
                level.playSound(null, ball.x, ball.y, ball.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER,
                        4.0f, 0.6f);
            }
        }
        if (storm.cloud != null) {
            cloud(level, storm.cloud);
        }
    }

    // Os primeiros FORWARD_TICKS para a frente, o resto subindo (devagar no começo, mais rápido no fim)
    private static Vec3 ballPosition(Storm storm) {
        if (storm.ticks <= FORWARD_TICKS) {
            return storm.origin.add(storm.forward.scale(FORWARD * storm.ticks / FORWARD_TICKS));
        }
        float rise = (float) (storm.ticks - FORWARD_TICKS) / (storm.windup - FORWARD_TICKS);
        return storm.origin.add(storm.forward.scale(FORWARD)).add(0.0, CLOUD_HEIGHT * rise * rise, 0.0);
    }

    // A nuvem escura: pó cinza-escuro grande e fumaça espalhados num disco, vistos de longe
    private static void cloud(ServerLevel level, Vec3 center) {
        RandomSource random = level.getRandom();
        for (int i = 0; i < CLOUD_PARTICLES; i++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double distance = Math.sqrt(random.nextDouble()) * CLOUD_RADIUS;
            double x = center.x + Math.cos(angle) * distance;
            double z = center.z + Math.sin(angle) * distance;
            double y = center.y + random.nextGaussian() * 1.5;
            if (i % 3 == 0) {
                Skyborn.farParticles(level, ParticleTypes.LARGE_SMOKE, x, y, z, 1, 1.0, 0.5, 1.0, 0.0);
            } else {
                Skyborn.farParticles(level, CLOUD_DUST, x, y, z, 1, 1.5, 0.6, 1.5, 0.0);
            }
        }
    }

    private static void storm(ServerPlayer player, Storm storm) {
        ServerLevel level = player.serverLevel();
        cloud(level, storm.cloud);
        if ((storm.ticks - storm.windup) % BOLT_INTERVAL == 1) {
            strike(player, storm);
            storm.bolts++;
        }
        if (storm.bolts >= BOLTS) {
            end(player);
        }
    }

    // Um raio onde ela está mirando, mas só debaixo da nuvem
    private static void strike(ServerPlayer player, Storm storm) {
        ServerLevel level = player.serverLevel();
        Vec3 aim = Skyborn.aimedPoint(player, AIM_RANGE);
        double dx = aim.x - storm.cloud.x;
        double dz = aim.z - storm.cloud.z;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        Vec3 point = aim;
        if (horizontal > CLOUD_RADIUS) {
            double scale = CLOUD_RADIUS / horizontal;
            double x = storm.cloud.x + dx * scale;
            double z = storm.cloud.z + dz * scale;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z));
            point = new Vec3(x, y, z);
        }
        BlockPos ground = Skyborn.groundAt(level, point);
        Vec3 hit = new Vec3(point.x, ground.getY(), point.z);

        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt != null) {
            bolt.moveTo(hit);
            bolt.setVisualOnly(true);
            level.addFreshEntity(bolt);
        }
        // O dano do raio vanilla em quem estiver em volta (a mesma área), com fogo branco no lugar do comum
        DamageSource source = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(DamageTypes.LIGHTNING_BOLT), player);
        AABB area = new AABB(hit.x - 3.0, hit.y - 3.0, hit.z - 3.0, hit.x + 3.0, hit.y + 6.0 + 3.0, hit.z + 3.0);
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, area, LivingEntity::isAlive)) {
            if (entity.isSpectator()) {
                continue;
            }
            entity.hurt(source, BOLT_DAMAGE);
            WhiteFire.ignite(entity, BOLT_FIRE_SECONDS);
        }
        Skyborn.placeWhiteFire(player, level, ground);
        level.sendParticles(SkybornRegistry.WHITE_FLAME.get(), hit.x, hit.y + 0.5, hit.z, 20, 0.5, 0.3, 0.5, 0.08);
    }

    private static void end(ServerPlayer player) {
        STORMS.remove(player.getUUID());
        player.setData(SkybornRegistry.LAMENT_COOLDOWN_END, player.level().getGameTime() + COOLDOWN_TICKS);
    }

    // O relógio acima da fome: o windup e a tempestade em laranja e depois a recarga em cinza
    @SubscribeEvent
    public static void onClockTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean skyborn = Skyborn.isSkyborn(player);
        long now = player.level().getGameTime();
        Storm storm = STORMS.get(player.getUUID());
        long activeEnd = 0L;
        int activeTicks = 0;
        if (storm != null) {
            activeTicks = storm.windup + STORM_TICKS;
            activeEnd = now + Math.max(1, activeTicks - storm.ticks);
        }
        long cooldownEnd = 0L;
        if (skyborn) {
            SkillClocks.clampStoredTime(player, SkybornRegistry.LAMENT_COOLDOWN_END, COOLDOWN_TICKS);
            cooldownEnd = player.getData(SkybornRegistry.LAMENT_COOLDOWN_END);
        }
        SkillClocks.sync(player, SkillClock.CLOUD_LAMENT, skyborn, activeEnd, activeTicks, 0L, 0, cooldownEnd,
                COOLDOWN_TICKS);
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && STORMS.containsKey(player.getUUID())) {
            end(player);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        STORMS.clear();
    }
}
