package com.drigohhh.megusmporigins.skyborn;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.skyborn.StormCloudEntity;
import com.drigohhh.megusmporigins.network.SkybornFxPayload;
import com.drigohhh.megusmporigins.registry.skyborn.SkybornRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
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

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Amanhecer: Lamento das Nuvens (tecla 3 da Skyborn; o poder do NeoOrigins só roda /megusmp_origins_cloud_lament).
// - Ela sobe RISE blocos e fica flutuando com Lentidão III a skill inteira (para mirar os raios), com as asas brilhando;
//   no fim, desce devagar (Queda Lenta). No windup, a mão dela fica apontada para frente.
// - Windup de WINDUP_TICKS: uma bolinha branca (as chamas brancas) vai FORWARD blocos para a frente e sobe até
//   CLOUD_HEIGHT blocos, com o som subindo em escada (a âncora carregando e a ametista, cada vez mais agudas); lá em cima
//   ela vira a nuvem de tempestade (StormCloudEntity, uma nuvem de blocos escura de CLOUD_RADIUS blocos de raio), com o
//   vento forte e um trovão grave. Debaixo de chuva (o lugar dela pode receber chuva e está chovendo; deserto não conta),
//   o windup é de RAIN_WINDUP_TICKS: a bolinha aparece na frente dela e se desfaz, e a nuvem se forma sobre ela.
// - Depois, BOLTS raios, um a cada BOLT_INTERVAL ticks, onde ela estiver mirando (até AIM_RANGE blocos), só debaixo da
//   nuvem: mirando fora, o raio cai na borda mais perto. Cada raio é o raio vanilla (o desenho e o som) com um brilho
//   dourado em volta e um clarão no chão (SkybornFx), a nuvem pisca por dentro e quem está perto sente uma tremida leve.
//   O dano é o vanilla (BOLT_DAMAGE em quem estiver em volta, inclusive ela), com fogo branco no lugar do fogo comum (nas
//   criaturas e no chão, onde a área deixar).
// - Recarga de 1min03 a partir do último raio, salva com ela. O relógio (SkillClock.CLOUD_LAMENT) mostra o windup e a
//   tempestade e depois a recarga.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class CloudLament {
    private static final int WINDUP_TICKS = 5 * 20;
    private static final int RAIN_WINDUP_TICKS = 20;
    private static final int FORWARD_TICKS = 15;
    private static final double FORWARD = 5.0;
    private static final double CLOUD_HEIGHT = 30.0;
    private static final float CLOUD_RADIUS = 50.0f;
    private static final int BOLTS = 25;
    private static final int BOLT_INTERVAL = 4;
    private static final int STORM_TICKS = BOLTS * BOLT_INTERVAL;
    private static final double AIM_RANGE = 100.0;
    private static final float BOLT_DAMAGE = 5.0f;
    private static final float BOLT_FIRE_SECONDS = 8.0f;
    private static final int COOLDOWN_TICKS = 63 * 20;
    private static final double RISE = 4.0;
    private static final double RISE_SPEED = 0.6;
    private static final int SLOWNESS_TICKS = 10;
    private static final int SLOW_FALLING_TICKS = 5 * 20;
    private static final int LADDER_INTERVAL = 10;
    private static final double FX_RANGE = 128.0;
    private static final String GLOW = "cloud_lament";
    private static final ResourceLocation HOVER_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "cloud_lament_hover");

    private static final class Storm {
        final Vec3 origin;
        final Vec3 forward;
        final int windup;
        final double targetY;
        StormCloudEntity cloud;
        int ticks;
        int bolts;

        Storm(Vec3 origin, Vec3 forward, int windup, double targetY) {
            this.origin = origin;
            this.forward = forward;
            this.windup = windup;
            this.targetY = targetY;
        }
    }

    // Só no servidor
    private static final Map<UUID, Storm> STORMS = new HashMap<>();

    private CloudLament() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_cloud_lament")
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
        Vec3 origin = player.getEyePosition().add(forward.scale(1.0)).add(0.0, RISE, 0.0);
        STORMS.put(player.getUUID(), new Storm(origin, forward, rain ? RAIN_WINDUP_TICKS : WINDUP_TICKS,
                player.getY() + RISE));
        setHover(player, true);
        setPose(player, true);
        Skyborn.setGlow(player, GLOW, true);
        sound(player, SoundEvents.BREEZE_CHARGE, 1.2f, 0.6f);
        sound(player, SoundEvents.BELL_BLOCK, 1.0f, 1.2f);
    }

    private static void sound(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (STORMS.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        for (Map.Entry<UUID, Storm> entry : List.copyOf(STORMS.entrySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            Storm storm = entry.getValue();
            if (player == null) {
                if (storm.cloud != null) {
                    storm.cloud.startFading();
                }
                STORMS.remove(entry.getKey());
                continue;
            }
            if (!player.isAlive() || !Skyborn.isSkyborn(player)
                    || (storm.cloud != null && player.level() != storm.cloud.level())) {
                end(player);
                continue;
            }
            storm.ticks++;
            hover(player, storm);
            if (storm.ticks <= storm.windup) {
                windup(player, storm);
            } else {
                storm(player, storm);
            }
        }
    }

    // Sobe até os RISE blocos e fica parada no ar, com Lentidão III
    private static void hover(ServerPlayer player, Storm storm) {
        double missing = storm.targetY - player.getY();
        Vec3 velocity = player.getDeltaMovement();
        if (missing > 0.05 && storm.ticks < 20) {
            player.setDeltaMovement(velocity.x, Math.min(RISE_SPEED, missing), velocity.z);
            player.hurtMarked = true;
        } else if (velocity.y != 0.0) {
            player.setDeltaMovement(velocity.x, 0.0, velocity.z);
            player.hurtMarked = true;
        }
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SLOWNESS_TICKS, 2, false, false, true));
    }

    // A bolinha indo para a frente e subindo (ou, na chuva, aparecendo e se desfazendo), com o som subindo em escada
    private static void windup(ServerPlayer player, Storm storm) {
        ServerLevel level = player.serverLevel();
        if (storm.ticks % LADDER_INTERVAL == 0 && storm.ticks < storm.windup) {
            float step = (float) storm.ticks / storm.windup;
            sound(player, SoundEvents.RESPAWN_ANCHOR_CHARGE, 1.0f, 0.6f + step);
            sound(player, SoundEvents.AMETHYST_BLOCK_CHIME, 1.6f, 0.7f + step * 1.2f);
        }
        Vec3 ball;
        if (storm.windup == RAIN_WINDUP_TICKS) {
            ball = storm.origin.add(storm.forward.scale(1.5));
            level.sendParticles(SkybornRegistry.WHITE_FLAME.get(), ball.x, ball.y, ball.z, 4, 0.1, 0.1, 0.1, 0.01);
        } else {
            ball = ballPosition(storm);
            Skyborn.farParticles(level, SkybornRegistry.WHITE_FLAME.get(), ball.x, ball.y, ball.z, 6, 0.15, 0.15, 0.15, 0.02);
            Skyborn.farParticles(level, ParticleTypes.END_ROD, ball.x, ball.y, ball.z, 2, 0.1, 0.1, 0.1, 0.01);
        }
        if (storm.ticks < storm.windup) {
            return;
        }
        // Virou a nuvem: o vento forte e o trovão grave
        Vec3 center = storm.windup == RAIN_WINDUP_TICKS ? player.position().add(0.0, CLOUD_HEIGHT, 0.0) : ball;
        if (storm.windup == RAIN_WINDUP_TICKS) {
            level.sendParticles(SkybornRegistry.WHITE_FLAME.get(), ball.x, ball.y, ball.z, 40, 0.3, 0.3, 0.3, 0.12);
            level.sendParticles(ParticleTypes.POOF, ball.x, ball.y, ball.z, 10, 0.2, 0.2, 0.2, 0.05);
        } else {
            Skyborn.farParticles(level, SkybornRegistry.WHITE_FLAME.get(), ball.x, ball.y, ball.z, 80, 2.0, 2.0, 2.0, 0.25);
        }
        storm.cloud = StormCloudEntity.spawn(level, center, CLOUD_RADIUS);
        setPose(player, false);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(),
                SoundSource.WEATHER, 6.0f, 0.5f);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.LIGHTNING_BOLT_THUNDER,
                SoundSource.WEATHER, 4.0f, 0.5f);
    }

    // Os primeiros FORWARD_TICKS para a frente, o resto subindo (devagar no começo, mais rápido no fim)
    private static Vec3 ballPosition(Storm storm) {
        if (storm.ticks <= FORWARD_TICKS) {
            return storm.origin.add(storm.forward.scale(FORWARD * storm.ticks / FORWARD_TICKS));
        }
        float rise = (float) (storm.ticks - FORWARD_TICKS) / (storm.windup - FORWARD_TICKS);
        return storm.origin.add(storm.forward.scale(FORWARD)).add(0.0, CLOUD_HEIGHT * rise * rise, 0.0);
    }

    private static void storm(ServerPlayer player, Storm storm) {
        if (storm.cloud == null || storm.cloud.isRemoved()) {
            end(player);
            return;
        }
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
        Vec3 cloud = storm.cloud.position();
        Vec3 aim = Skyborn.aimedPoint(player, AIM_RANGE);
        double dx = aim.x - cloud.x;
        double dz = aim.z - cloud.z;
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        Vec3 point = aim;
        if (horizontal > CLOUD_RADIUS) {
            double scale = CLOUD_RADIUS / horizontal;
            double x = cloud.x + dx * scale;
            double z = cloud.z + dz * scale;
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
        storm.cloud.flash();
        // O brilho dourado do raio até a nuvem, o clarão no chão e a tremida leve
        SkybornFxPayload.send(level, SkybornFxPayload.BOLT_GLOW, hit, (float) Math.max(4.0, cloud.y - hit.y), FX_RANGE);
        SkybornFxPayload.send(level, SkybornFxPayload.SHAKE, hit, 0.35f, FX_RANGE);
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

    // Acabou (ou foi interrompida): a nuvem se desfaz, ela desce devagar e a recarga começa
    private static void end(ServerPlayer player) {
        Storm storm = STORMS.remove(player.getUUID());
        if (storm != null && storm.cloud != null) {
            storm.cloud.startFading();
        }
        setHover(player, false);
        setPose(player, false);
        Skyborn.setGlow(player, GLOW, false);
        player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, SLOW_FALLING_TICKS, 0, false, false, true));
        player.setData(SkybornRegistry.LAMENT_COOLDOWN_END, player.level().getGameTime() + COOLDOWN_TICKS);
    }

    // A mão para frente no windup (SkybornClient)
    private static void setPose(ServerPlayer player, boolean pointing) {
        AttributeInstance instance = player.getAttribute(SkybornRegistry.SUN_CASTING);
        if (instance != null) {
            instance.setBaseValue(pointing ? 2.0 : 0.0);
        }
    }

    // Parada no ar: sem gravidade enquanto a skill dura
    private static void setHover(ServerPlayer player, boolean hover) {
        AttributeInstance gravity = player.getAttribute(Attributes.GRAVITY);
        if (gravity == null) {
            return;
        }
        if (hover) {
            gravity.addOrUpdateTransientModifier(new AttributeModifier(HOVER_ID, -1.0,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        } else {
            gravity.removeModifier(HOVER_ID);
        }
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
