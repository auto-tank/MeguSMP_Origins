package com.drigohhh.megusmporigins.inkling;

import com.drigohhh.megusmporigins.entity.inkling.InkBeastEntity;
import com.drigohhh.megusmporigins.entity.inkling.InkSoldierEntity;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

// Soldados de Tinta (a 3ª opção do menu, ligada e desligada por ele): enquanto ligada, a área faz brotar um soldado a cada
// SPAWN_TICKS, até MAX_ALIVE vivos ao mesmo tempo.
// - Quase sempre um clone dele (InkSoldierEntity): todo de tinta, com uma ferramenta sorteada na mão e um tamanho sorteado,
//   de anão (muito rápido) a gigante (muito lento).
// - Com BEAST_CHANCE, um bicho de tinta (InkBeastEntity): o boneco de neve, o ghast ou o dragão, que atiram bolas de tinta.
// - Todos têm 1 de vida e não causam dano: cada golpe dá Cegueira, Lentidão ou Escuridão (InkCreature).
// - Atacam os jogadores e mobs hostis que estão na área (e quem estiver atacando o dono), menos os aliados. Somem quando a
//   opção é desligada, a área acaba ou o dono vai embora.
public final class InkSoldiers {
    private static final int SPAWN_TICKS = 30;
    private static final int MAX_ALIVE = 12;
    private static final float BEAST_CHANCE = 0.12f;
    private static final double FOE_MARGIN = 6.0;
    private static final double HEIGHT = 24.0;
    private static final int PLACE_TRIES = 12;
    private static final double NEAR_FOE = 9.0;

    private InkSoldiers() {}

    static void tick(ServerLevel level, InkZone zone, ServerPlayer owner, long now) {
        if (zone.mode != InkZone.Mode.SOLDIERS) {
            return;
        }
        zone.modeTicks++;
        zone.soldiers.removeIf(Entity::isRemoved);
        if (zone.modeTicks % SPAWN_TICKS == 1 && zone.soldiers.size() < MAX_ALIVE) {
            spawn(level, zone, owner);
        }
    }

    static void dismiss(InkZone zone) {
        List.copyOf(zone.soldiers).forEach(InkCreature::splash);
        zone.soldiers.clear();
    }

    // A área de onde ela saiu ainda está fazendo soldados?
    public static boolean isActive(InkCreature creature, ServerLevel level) {
        InkZone zone = zoneOf(creature, level);
        return zone != null && zone.mode == InkZone.Mode.SOLDIERS;
    }

    @Nullable
    private static InkZone zoneOf(InkCreature creature, ServerLevel level) {
        for (InkZone zone : InkZones.get(level.getServer()).all()) {
            if (zone.id == creature.zoneId() && zone.dimension == level.dimension()) {
                return zone;
            }
        }
        return null;
    }

    // ===== Brotar =====

    private static void spawn(ServerLevel level, InkZone zone, ServerPlayer owner) {
        RandomSource random = level.random;
        LivingEntity foe = nearestFoe(level, zone, owner, owner.position());
        long[] columns = new LongArrayList(zone.ink.keySet()).toLongArray();
        if (columns.length == 0) {
            return;
        }
        Mob soldier = random.nextFloat() < BEAST_CHANCE ? InkBeastEntity.create(level, owner, zone.id, random)
                : InkSoldierEntity.create(level, owner, zone.id, random);
        Vec3 near = foe != null ? foe.position() : owner.position();
        Vec3 spot = null;
        for (int i = 0; i < PLACE_TRIES; i++) {
            long column = columns[random.nextInt(columns.length)];
            int x = ChunkPos.getX(column);
            int z = ChunkPos.getZ(column);
            if (!level.isLoaded(new BlockPos(x, zone.center.getY(), z))) {
                continue;
            }
            Vec3 top = InkZone.top(level, x, zone.ink.get(column), z);
            // As primeiras tentativas, perto do inimigo (ou do dono)
            if (i < PLACE_TRIES / 2 && top.distanceToSqr(near) > NEAR_FOE * NEAR_FOE) {
                continue;
            }
            soldier.moveTo(top.x, top.y + 0.02, top.z, random.nextFloat() * 360.0f, 0.0f);
            if (level.noCollision(soldier)) {
                spot = top;
                break;
            }
        }
        if (spot == null) {
            soldier.discard();
            return;
        }
        soldier.setYBodyRot(soldier.getYRot());
        soldier.setYHeadRot(soldier.getYRot());
        if (level.addFreshEntity(soldier)) {
            zone.soldiers.add(soldier);
            level.sendParticles(ParticleTypes.SQUID_INK, spot.x, spot.y + 0.2, spot.z, 16, 0.3, 0.3, 0.3, 0.05);
            level.playSound(null, spot.x, spot.y, spot.z, SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 0.8f,
                    0.5f + random.nextFloat() * 0.3f);
        }
    }

    // ===== Em quem eles batem =====

    @Nullable
    public static LivingEntity target(InkCreature creature, ServerLevel level, Vec3 from) {
        InkZone zone = zoneOf(creature, level);
        UUID ownerId = creature.getOwnerUUID();
        ServerPlayer owner = ownerId == null ? null : level.getServer().getPlayerList().getPlayer(ownerId);
        return zone == null || owner == null ? null : nearestFoe(level, zone, owner, from);
    }

    @Nullable
    private static LivingEntity nearestFoe(ServerLevel level, InkZone zone, ServerPlayer owner, Vec3 from) {
        double reach = zone.radius + FOE_MARGIN;
        LivingEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class,
                new AABB(zone.center).inflate(reach, HEIGHT, reach), living -> isFoe(owner, living))) {
            double distance = living.distanceToSqr(from);
            if (distance < bestDistance && zone.distanceSqr(living.position()) <= reach * reach) {
                bestDistance = distance;
                best = living;
            }
        }
        return best;
    }

    static boolean isFoe(ServerPlayer owner, LivingEntity living) {
        return living != owner && !(living instanceof InkCreature)
                && !(living instanceof Player fused && InkFusion.isInside(fused))
                && (living instanceof Player || living instanceof Enemy || living instanceof Mob mob && mob.getTarget() == owner)
                && MediadorAllies.isHarmableFoe(owner, living);
    }

    // O centro da área, para quem se afastou dela
    @Nullable
    public static Vec3 home(InkCreature creature, ServerLevel level) {
        InkZone zone = zoneOf(creature, level);
        return zone == null ? null : Vec3.atBottomCenterOf(zone.center.above());
    }
}
