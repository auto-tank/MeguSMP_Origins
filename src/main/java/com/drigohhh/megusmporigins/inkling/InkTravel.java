package com.drigohhh.megusmporigins.inkling;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.darkslayer.YamatoPortal;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;

// As duas opções do menu que recolhem a área: a tinta volta para o corpo do Inkling, de fora para dentro.
// - Alternância Local (4ª): em CHANNEL_TICKS (25s) a área inteira é recolhida e ele aparece na outra área dele, em qualquer
//   dimensão. Levar um golpe, se molhar ou sair da área cancela, e a tinta volta a se espalhar. A área de onde ele saiu
//   acaba; a de chegada fica.
// - Descarte de Tinta (5ª): a mesma coisa em DISCARD_TICKS, sem ir a lugar nenhum e sem ser cancelado.
// Escolher a opção de novo desiste.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class InkTravel {
    public static final int CHANNEL_TICKS = 25 * 20;
    private static final int DISCARD_TICKS = 8 * 20;
    // Até onde da tinta que sobra ele pode andar enquanto canaliza
    private static final int LEASH = 4;

    // O fim da canalização, para o relógio
    private static final Map<UUID, Long> CHANNELS = PlayerMemory.untilLogout();

    private InkTravel() {}

    static void travel(ServerPlayer owner, InkZone zone, InkZone to) {
        zone.startEating(InkZone.Mode.TRAVEL, owner.position());
        zone.travelTo = to.id;
        CHANNELS.put(owner.getUUID(), owner.level().getGameTime() + CHANNEL_TICKS);
        Inkling.notice(owner, "travel_start");
        owner.serverLevel().playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.GLOW_SQUID_AMBIENT,
                SoundSource.PLAYERS, 1.5f, 0.5f);
    }

    static void forget(UUID owner) {
        CHANNELS.remove(owner);
    }

    static void discard(ServerPlayer owner, InkZone zone) {
        boolean here = zone.dimension == owner.level().dimension();
        zone.startEating(InkZone.Mode.DISCARD, here ? owner.position() : Vec3.atBottomCenterOf(zone.center));
        Inkling.notice(owner, "discard_start");
    }

    static void tick(ServerLevel level, InkZone zone, ServerPlayer owner, long now) {
        if (!zone.isBeingEaten()) {
            return;
        }
        boolean travel = zone.mode == InkZone.Mode.TRAVEL;
        boolean here = owner.isAlive() && owner.level() == level;
        InkZone to = travel ? InkZones.byId(owner, zone.travelTo) : null;
        if (travel && (to == null || !zone.isNear(owner, LEASH) || Inkling.isWet(owner))) {
            cancel(owner, zone, to == null ? "travel_lost" : Inkling.isWet(owner) ? "travel_wet" : "travel_left");
            return;
        }
        int total = travel ? CHANNEL_TICKS : DISCARD_TICKS;
        zone.modeTicks++;
        Vec3 toward = here ? owner.position() : Vec3.atBottomCenterOf(zone.center);
        if (now % 2 == 0) {
            zone.eat(toward, Math.min(1.0, (double) zone.modeTicks / total));
        }
        if (here && zone.modeTicks % 8 == 0) {
            level.sendParticles(ParticleTypes.SQUID_INK, owner.getX(), owner.getY() + 0.2, owner.getZ(), 4, 0.5, 0.05, 0.5, 0.01);
            level.playSound(null, owner.getX(), owner.getY(), owner.getZ(),
                    zone.modeTicks % 24 == 0 ? SoundEvents.GENERIC_DRINK : SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.PLAYERS,
                    0.5f, 0.6f + 0.6f * zone.modeTicks / total);
        }
        if (zone.modeTicks < total) {
            return;
        }
        if (travel) {
            arrive(owner, zone, to);
        } else {
            InkZones.remove(level.getServer(), zone);
            Inkling.notice(owner, "discard_end");
            owner.playNotifySound(SoundEvents.INK_SAC_USE, SoundSource.PLAYERS, 1.0f, 0.7f);
        }
    }

    private static void arrive(ServerPlayer owner, InkZone zone, InkZone to) {
        ServerLevel from = owner.serverLevel();
        ServerLevel level = owner.server.getLevel(to.dimension);
        if (level == null || YamatoPortal.sealed(owner)) {
            cancel(owner, zone, "travel_lost");
            return;
        }
        // O chunk de chegada precisa estar carregado para achar o chão
        level.getChunkSource().addRegionTicket(TicketType.PORTAL, new ChunkPos(to.center), 2, to.center);
        level.getChunk(to.center);
        Vec3 spot = to.standingSpot(level, owner);
        if (spot == null) {
            spot = InkZone.top(level, to.center.getX(), to.center.getY(), to.center.getZ());
        }
        burst(from, owner.position());
        owner.stopRiding();
        owner.teleportTo(level, spot.x, spot.y, spot.z, owner.getYRot(), owner.getXRot());
        if (owner.level() != level || owner.distanceToSqr(spot) > 9.0) {
            // Alguma outra regra (uma arena, uma dimensão fechada) não o deixou ir
            cancel(owner, zone, "travel_lost");
            return;
        }
        owner.resetFallDistance();
        owner.setDeltaMovement(Vec3.ZERO);
        CHANNELS.remove(owner.getUUID());
        burst(level, spot);
        InkZones.remove(owner.server, zone);
        Inkling.notice(owner, "travel_end");
    }

    private static void burst(ServerLevel level, Vec3 at) {
        level.sendParticles(ParticleTypes.SQUID_INK, at.x, at.y + 0.9, at.z, 60, 0.4, 0.8, 0.4, 0.12);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.SQUID_SQUIRT, SoundSource.PLAYERS, 1.6f, 0.6f);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 0.8f, 0.6f);
    }

    static void cancel(ServerPlayer owner, InkZone zone, @Nullable String why) {
        CHANNELS.remove(owner.getUUID());
        zone.stopMode();
        if (why != null) {
            Inkling.notice(owner, why);
            owner.playNotifySound(SoundEvents.SLIME_BLOCK_FALL, SoundSource.PLAYERS, 1.0f, 0.6f);
        }
    }

    // Um golpe cancela a canalização
    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer owner) || !CHANNELS.containsKey(owner.getUUID())
                || event.getNewDamage() <= 0.0f) {
            return;
        }
        for (InkZone zone : InkZones.of(owner)) {
            if (zone.mode == InkZone.Mode.TRAVEL) {
                cancel(owner, zone, "travel_hit");
            }
        }
    }

    public static void syncClock(ServerPlayer player) {
        long end = CHANNELS.getOrDefault(player.getUUID(), 0L);
        boolean active = end > player.level().getGameTime();
        if (!active && end != 0L) {
            CHANNELS.remove(player.getUUID());
        }
        SkillClocks.sync(player, SkillClock.INK_TRAVEL, Inkling.isInkling(player), active ? end : 0L, CHANNEL_TICKS, 0L, 0,
                0L, 0);
    }
}
