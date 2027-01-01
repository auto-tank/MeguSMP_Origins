package com.drigohhh.megusmporigins.megalodon;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.compat.PlayerReviveCompat;
import com.drigohhh.megusmporigins.registry.megalodon.MegalodonRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.skyborn.Skyborn;
import net.minecraft.commands.Commands;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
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

// Ecos Abissais (tecla 1 do Megalodon; o poder do NeoOrigins só roda /megusmp_origins_abyssal_echoes): as duas mãos para
// a frente e um feixe de ondas do mar, os anéis do sonic boom do Warden em azul oceânico (MegalodonRegistry.ABYSSAL_ECHO)
// com respingos de água (bolhas dentro d'água), até RANGE blocos da mão, parado pelos blocos e atravessando todas as
// criaturas no caminho (menos o time). Pega até HIT_MARGIN blocos para os lados da linha da mira. Cada uma leva DAMAGE (3 corações, ignorando armadura e encantamentos de proteção)
// no máximo uma vez a cada HIT_INTERVAL.
// - Molhado (Megalodon.isWet) ao apertar: o feixe dura CHANNEL_TICKS (10s) seguindo a mira, com ele andando devagar;
//   continua até o fim mesmo se secar, e apertar de novo encerra antes. Recarga: COOLDOWN_TICKS (1min) desde o fim.
// - No seco: um disparo único, como o do Warden, com o dobro do dano (DRY_DAMAGE, 6 corações). Recarga: DRY_COOLDOWN_TICKS (30s).
// O relógio (SkillClock.ABYSSAL_ECHOES) mostra o feixe e depois a recarga.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class AbyssalEchoes {
    private static final double RANGE = 30.0;
    // Quanto o feixe pega além da linha da mira, para cada lado (como a lança do Skyborn): mirar na direção geral já acerta
    private static final double HIT_MARGIN = 1.5;
    private static final float DAMAGE = 6.0f;
    // O disparo único no seco dá o dobro: 6 corações
    private static final float DRY_DAMAGE = 12.0f;
    private static final int HIT_INTERVAL = 20;
    private static final int CHANNEL_TICKS = 10 * 20;
    private static final int COOLDOWN_TICKS = 60 * 20;
    private static final int DRY_COOLDOWN_TICKS = 30 * 20;
    // As mãos para a frente no disparo único
    private static final int DRY_POSE_TICKS = 10;
    private static final int RING_INTERVAL = 2;
    private static final int SOUND_INTERVAL = 20;
    // Um empurrão leve na direção do feixe (no disparo único, mais forte, como o do Warden)
    private static final double PUSH = 0.15;
    private static final double DRY_PUSH = 0.8;
    private static final ResourceLocation SLOW_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "abyssal_echoes_slow");
    private static final ResourceLocation POSE_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "abyssal_echoes_pose");
    private static final double SLOW = -0.6;
    private static final String NAME = "Ecos Abissais";

    private static final class Channel {
        int ticks;
        final Map<UUID, Long> lastHit = new HashMap<>();
    }

    // Só no servidor
    private static final Map<UUID, Channel> CHANNELS = new HashMap<>();
    // O disparo único: até quando as mãos ficam para a frente (gameTime)
    private static final Map<UUID, Long> DRY_POSE = new HashMap<>();
    private static final Map<UUID, Integer> COOLDOWN_PHASE = new HashMap<>();

    private AbyssalEchoes() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_abyssal_echoes")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void use(ServerPlayer player) {
        if (!Megalodon.isMegalodon(player) || !SkillClocks.freshPress(player, SkillClock.ABYSSAL_ECHOES)
                || player.isSpectator() || player.isDeadOrDying() || PlayerReviveCompat.isDowned(player)) {
            return;
        }
        if (CHANNELS.containsKey(player.getUUID())) {
            stop(player);
            return;
        }
        SkillClocks.clampStoredTime(player, MegalodonRegistry.ECHO_COOLDOWN_END, COOLDOWN_TICKS);
        if (SkillClocks.refuseIfCooling(player, player.getData(MegalodonRegistry.ECHO_COOLDOWN_END), 0, NAME)) {
            return;
        }
        if (Megalodon.isWet(player)) {
            CHANNELS.put(player.getUUID(), new Channel());
            setModifier(player, Attributes.MOVEMENT_SPEED, SLOW_ID, SLOW, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
            setModifier(player, MegalodonRegistry.ECHO_CASTING, POSE_ID, 1.0, AttributeModifier.Operation.ADD_VALUE);
            sound(player, SoundEvents.WARDEN_SONIC_CHARGE, 1.5f, 1.2f);
            sound(player, SoundEvents.CONDUIT_ACTIVATE, 1.2f, 1.0f);
            sound(player, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.0f, 0.7f);
            return;
        }
        // No seco: um disparo só, com a água do corpo
        setModifier(player, MegalodonRegistry.ECHO_CASTING, POSE_ID, 1.0, AttributeModifier.Operation.ADD_VALUE);
        DRY_POSE.put(player.getUUID(), player.level().getGameTime() + DRY_POSE_TICKS);
        Beam beam = beam(player);
        rings(player.serverLevel(), beam, 0.0, false);
        hit(player, beam, null, DRY_PUSH, DRY_DAMAGE);
        sound(player, SoundEvents.WARDEN_SONIC_BOOM, 2.0f, 1.15f);
        sound(player, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, 1.0f, 0.8f);
        startCooldown(player, DRY_COOLDOWN_TICKS);
    }

    private static void stop(ServerPlayer player) {
        CHANNELS.remove(player.getUUID());
        removeModifier(player, Attributes.MOVEMENT_SPEED, SLOW_ID);
        removeModifier(player, MegalodonRegistry.ECHO_CASTING, POSE_ID);
        sound(player, SoundEvents.CONDUIT_DEACTIVATE, 1.2f, 1.0f);
        startCooldown(player, COOLDOWN_TICKS);
    }

    private static void startCooldown(ServerPlayer player, int ticks) {
        player.setData(MegalodonRegistry.ECHO_COOLDOWN_END, player.level().getGameTime() + ticks);
        COOLDOWN_PHASE.put(player.getUUID(), ticks);
    }

    // ===== O feixe =====

    // Da mão (as duas juntas à frente do peito) até RANGE blocos na mira, ou até o primeiro bloco
    private record Beam(Vec3 from, Vec3 to, Vec3 direction) {}

    private static Beam beam(ServerPlayer player) {
        float scale = player.getScale();
        Vec3 look = player.getViewVector(1.0f);
        Vec3 from = player.getEyePosition().add(0.0, -0.35 * scale, 0.0).add(look.scale(0.6 * scale));
        Vec3 end = from.add(look.scale(RANGE));
        Vec3 to = player.level().clip(new ClipContext(player.getEyePosition(), end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player)).getLocation();
        // O clipe sai dos olhos (para a mão nunca começar dentro de uma parede): não passa do alcance a partir da mão
        if (to.distanceTo(from) > RANGE) {
            to = end;
        }
        return new Beam(from, to, look);
    }

    // Os anéis a cada bloco (com offset, para no feixe contínuo eles parecerem correr para a frente) e a água
    private static void rings(ServerLevel level, Beam beam, double offset, boolean water) {
        double length = beam.from.distanceTo(beam.to);
        for (double d = offset; d < length; d += 1.0) {
            Vec3 at = beam.from.add(beam.direction.scale(d));
            level.sendParticles(MegalodonRegistry.ABYSSAL_ECHO.get(), at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
        }
        for (int i = 0; i < 4; i++) {
            Vec3 at = beam.from.add(beam.direction.scale(level.random.nextDouble() * length));
            ParticleOptions particle = water ? ParticleTypes.BUBBLE : (i % 2 == 0 ? ParticleTypes.SPLASH : ParticleTypes.FALLING_WATER);
            level.sendParticles(particle, at.x, at.y, at.z, 3, 0.3, 0.3, 0.3, 0.05);
        }
    }

    // Quem está no feixe leva o dano (lastHit = null: o disparo único, cada um uma vez)
    private static void hit(ServerPlayer player, Beam beam, Map<UUID, Long> lastHit, double push, float damage) {
        long now = player.level().getGameTime();
        Holder<net.minecraft.world.damagesource.DamageType> type = player.level().registryAccess()
                .registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(MegalodonRegistry.ABYSSAL_ECHO_DAMAGE);
        List<Entity> entities = player.level().getEntities(player, new AABB(beam.from, beam.to).inflate(HIT_MARGIN + 1.0),
                entity -> Skyborn.isTarget(player, entity));
        for (Entity entity : entities) {
            AABB box = entity.getBoundingBox().inflate(HIT_MARGIN);
            if (!box.contains(beam.from) && box.clip(beam.from, beam.to).isEmpty()) {
                continue;
            }
            if (lastHit != null) {
                Long last = lastHit.get(entity.getUUID());
                if (last != null && now - last < HIT_INTERVAL) {
                    continue;
                }
                lastHit.put(entity.getUUID(), now);
            }
            LivingEntity target = (LivingEntity) entity;
            if (target.hurt(new DamageSource(type, player), damage)) {
                double resistance = 1.0 - target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
                target.push(beam.direction.x * push * resistance, 0.05 * resistance, beam.direction.z * push * resistance);
                target.hurtMarked = true;
                player.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_SPLASH,
                        SoundSource.PLAYERS, 0.8f, 1.2f);
            }
        }
    }

    // ===== A cada tick =====

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (!DRY_POSE.isEmpty()) {
            for (Map.Entry<UUID, Long> entry : List.copyOf(DRY_POSE.entrySet())) {
                ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
                if (player == null || player.level().getGameTime() >= entry.getValue()) {
                    DRY_POSE.remove(entry.getKey());
                    if (player != null && !CHANNELS.containsKey(player.getUUID())) {
                        removeModifier(player, MegalodonRegistry.ECHO_CASTING, POSE_ID);
                    }
                }
            }
        }
        if (CHANNELS.isEmpty()) {
            return;
        }
        for (Map.Entry<UUID, Channel> entry : List.copyOf(CHANNELS.entrySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            Channel channel = entry.getValue();
            if (player == null) {
                CHANNELS.remove(entry.getKey());
                continue;
            }
            if (!player.isAlive() || !Megalodon.isMegalodon(player) || PlayerReviveCompat.isDowned(player)
                    || ++channel.ticks > CHANNEL_TICKS) {
                stop(player);
                continue;
            }
            Beam beam = beam(player);
            if (channel.ticks % RING_INTERVAL == 0) {
                rings(player.serverLevel(), beam, (channel.ticks / RING_INTERVAL % 2) * 0.5 + 0.5, player.isUnderWater());
            }
            hit(player, beam, channel.lastHit, PUSH, DAMAGE);
            if (channel.ticks % SOUND_INTERVAL == 0) {
                sound(player, SoundEvents.WARDEN_SONIC_BOOM, 1.4f, 1.25f);
                sound(player, SoundEvents.GENERIC_SPLASH, 0.8f, 0.8f);
            }
        }
    }

    @SubscribeEvent
    public static void onClockTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean megalodon = Megalodon.isMegalodon(player);
        Channel channel = CHANNELS.get(player.getUUID());
        long now = player.level().getGameTime();
        long activeEnd = channel != null ? now + Math.max(1, CHANNEL_TICKS - channel.ticks) : 0L;
        long cooldownEnd = 0L;
        if (megalodon) {
            SkillClocks.clampStoredTime(player, MegalodonRegistry.ECHO_COOLDOWN_END, COOLDOWN_TICKS);
            cooldownEnd = player.getData(MegalodonRegistry.ECHO_COOLDOWN_END);
        }
        SkillClocks.sync(player, SkillClock.ABYSSAL_ECHOES, megalodon, activeEnd, CHANNEL_TICKS, 0L, 0, cooldownEnd,
                COOLDOWN_PHASE.getOrDefault(player.getUUID(), COOLDOWN_TICKS));
    }

    private static void sound(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
    }

    private static void setModifier(ServerPlayer player, Holder<Attribute> attribute, ResourceLocation id, double amount,
                                    AttributeModifier.Operation operation) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance != null) {
            instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, operation));
        }
    }

    private static void removeModifier(ServerPlayer player, Holder<Attribute> attribute, ResourceLocation id) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance != null) {
            instance.removeModifier(id);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            if (CHANNELS.containsKey(player.getUUID())) {
                stop(player);
            }
            DRY_POSE.remove(player.getUUID());
            removeModifier(player, MegalodonRegistry.ECHO_CASTING, POSE_ID);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        CHANNELS.clear();
        DRY_POSE.clear();
    }
}
