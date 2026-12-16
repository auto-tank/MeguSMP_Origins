package com.drigohhh.megusmporigins.mediador;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.registry.mediador.MediadorRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.commands.Commands;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// Glúon (skill 2 do Mediador Fundamental; o poder do NeoOrigins só roda /megusmp_origins_gluon): implode o mob ou jogador na
// mira, encostado nele ou a no máximo 1 bloco do corpo dele (ninguém do time). O dano vai de 2 corações com a barra de
// Higgs vazia até 8 perto de cheia (pela barra antes do uso; a armadura reduz) e enche 30% da barra.
// Na criticalidade: 8 corações que ignoram a armadura, alcance de 3 blocos e quem está colado no alvo toma metade.
// Sem alvo, nada acontece (nem recarga, nem barra). Recarga de 20s.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Gluon {
    private static final int COOLDOWN_TICKS = 20 * 20;
    private static final double GAIN = 30.0;
    private static final double RANGE = 1.0;
    private static final double CRITICAL_RANGE = 3.0;
    private static final float MIN_DAMAGE = 4.0f;
    private static final float MAX_DAMAGE = 16.0f;
    // "Colado no alvo": a no máximo isso do corpo dele
    private static final double AREA_GAP = 0.5;
    private static final float AREA_FRACTION = 0.5f;
    // A mira pega um pouco em volta do alvo
    private static final double AIM_MARGIN = 0.3;
    private static final int IMPLOSION_PARTICLES = 24;
    private static final double IMPLOSION_RADIUS = 1.6;
    private static final DustParticleOptions DARK_DUST = new DustParticleOptions(new Vector3f(0.16f, 0.06f, 0.27f), 0.7f);

    // Só no servidor: a contagem de apertos no último uso (segurar a tecla não repete)
    private static final Map<UUID, Integer> LAST_PRESS = new HashMap<>();

    private Gluon() {}

    // O relógio acima da fome: só os 20s de recarga, em cinza, desde o uso
    @SubscribeEvent
    public static void onClockTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean mediador = HiggsMeter.isMediador(player);
        long end = 0L;
        if (mediador) {
            // O relógio do mundo pode ter voltado: o fim da recarga nunca passa de 20s à frente
            SkillClocks.clampStoredTime(player, MediadorRegistry.GLUON_COOLDOWN_END, COOLDOWN_TICKS);
            end = player.getData(MediadorRegistry.GLUON_COOLDOWN_END);
        }
        SkillClocks.sync(player, SkillClock.GLUON, mediador, 0L, 0, 0L, 0, end, COOLDOWN_TICKS);
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_gluon")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    press(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static boolean freshPress(ServerPlayer player) {
        int presses = SkillKeyPayload.presses(player);
        Integer last = LAST_PRESS.put(player.getUUID(), presses);
        return last == null || presses > last;
    }

    private static void press(ServerPlayer player) {
        if (!HiggsMeter.isMediador(player) || !freshPress(player) || player.isSpectator() || player.isDeadOrDying()
                || Photon.isDashing(player)) {
            return;
        }
        long now = player.level().getGameTime();
        long remaining = player.getData(MediadorRegistry.GLUON_COOLDOWN_END) - now;
        if (remaining > 0) {
            player.displayClientMessage(Component.literal("Glúon em recarga (" + (remaining + 19) / 20 + "s)"), true);
            return;
        }
        boolean critical = HiggsMeter.isCritical(player);
        LivingEntity target = findTarget(player, critical ? CRITICAL_RANGE : RANGE);
        if (target == null) {
            player.displayClientMessage(Component.literal("Nenhum alvo perto o bastante"), true);
            return;
        }
        float damage = critical ? MAX_DAMAGE
                : MIN_DAMAGE + (MAX_DAMAGE - MIN_DAMAGE) * (float) (HiggsMeter.higgs(player) / HiggsMeter.MAX);
        ServerLevel level = (ServerLevel) player.level();
        Holder<DamageType> type = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(critical ? MediadorRegistry.GLUON_CRITICAL : MediadorRegistry.GLUON);
        DamageSource source = new DamageSource(type, player);

        implode(level, target);
        if (critical) {
            AABB around = target.getBoundingBox().inflate(AREA_GAP);
            for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, around,
                    entity -> entity != target && entity.isAlive() && !entity.isSpectator())) {
                if (!MediadorAllies.isAlly(player, near) && gap(target.getBoundingBox(), near.getBoundingBox()) <= AREA_GAP) {
                    near.hurt(source, damage * AREA_FRACTION);
                }
            }
        }
        target.hurt(source, damage);
        player.setData(MediadorRegistry.GLUON_COOLDOWN_END, now + COOLDOWN_TICKS);
        HiggsMeter.fill(player, GAIN);
    }

    // O alvo na mira: encostado nele ou a até range blocos do corpo dele, sem bloco no meio
    private static LivingEntity findTarget(ServerPlayer player, double range) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        AABB body = player.getBoundingBox();
        double reach = range + body.getXsize() + 4.0;
        Vec3 far = eye.add(look.scale(reach));
        LivingEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (LivingEntity entity : player.level().getEntitiesOfClass(LivingEntity.class, body.inflate(range + 1.0),
                entity -> entity != player && entity.isAlive() && !entity.isSpectator() && entity.isPickable())) {
            if (gap(body, entity.getBoundingBox()) > range || MediadorAllies.isAlly(player, entity)) {
                continue;
            }
            AABB aim = entity.getBoundingBox().inflate(AIM_MARGIN);
            Optional<Vec3> hit = aim.contains(eye) ? Optional.of(eye) : aim.clip(eye, far);
            if (hit.isEmpty()) {
                continue;
            }
            double distance = eye.distanceToSqr(hit.get());
            if (distance >= bestDistance) {
                continue;
            }
            HitResult wall = player.level().clip(new ClipContext(eye, hit.get(), ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, player));
            if (wall.getType() == HitResult.Type.BLOCK) {
                continue;
            }
            best = entity;
            bestDistance = distance;
        }
        return best;
    }

    // A distância entre dois corpos (0 se encostam ou se sobrepõem)
    private static double gap(AABB a, AABB b) {
        double dx = Math.max(0.0, Math.max(a.minX - b.maxX, b.minX - a.maxX));
        double dy = Math.max(0.0, Math.max(a.minY - b.maxY, b.minY - a.maxY));
        double dz = Math.max(0.0, Math.max(a.minZ - b.maxZ, b.minZ - a.maxZ));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    // Pó roxo-escuro e partículas de portal sugados para dentro do alvo, com o estrondo do Warden bem grave
    private static void implode(ServerLevel level, LivingEntity target) {
        Vec3 center = target.getBoundingBox().getCenter();
        for (int i = 0; i < IMPLOSION_PARTICLES; i++) {
            Vec3 offset = new Vec3(level.random.nextGaussian(), level.random.nextGaussian(), level.random.nextGaussian())
                    .normalize().scale(IMPLOSION_RADIUS);
            // Com contagem 0, o "deslocamento" vira o lugar de onde a partícula de portal vem até o centro
            level.sendParticles(ParticleTypes.PORTAL, center.x, center.y, center.z, 0, offset.x, offset.y, offset.z, 1.0);
        }
        level.sendParticles(DARK_DUST, center.x, center.y, center.z, 30,
                target.getBbWidth() / 2, target.getBbHeight() / 2, target.getBbWidth() / 2, 0.0);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, center.x, center.y, center.z, 12, 0.1, 0.1, 0.1, 0.02);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.0f, 0.5f);
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_PRESS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        LAST_PRESS.clear();
    }
}
