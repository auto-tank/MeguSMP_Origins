package com.drigohhh.megusmporigins.minhoca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.minhoca.InfernalWormEntity;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.network.InfernalStatusPayload;
import com.drigohhh.megusmporigins.registry.minhoca.MinhocaRegistry;
import com.drigohhh.megusmporigins.util.Modifiers;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// A forma Infernal (nível 10): três minhocas juntas. A grande é o jogador; a pequena e a média (InfernalWormEntity) o
// seguem sozinhas, cada uma com a sua vida, mostrada na tela dele (client/WormHud).
// - Pequena: enquanto vive, dá a ele velocidade e Pressa, e morde os inimigos que chegam perto.
// - Média: enquanto vive, ele não se queima, e os inimigos em volta pegam fogo; morta, explode sem ferir os aliados.
// - Grande: ataque mais forte e mais vida.
// - "Inimigos" são os mobs hostis e quem já está lutando com ele: as duas nunca começam briga com um jogador que só passou
//   perto.
// - Morta, a minhoca volta depois de 3 min, se ele continuar na forma.
// - Fora do calor (o Nether e as outras dimensões ultraquentes) tudo cai 25%, e mais 5% por estágio acima do nível 10, até
//   40% (nível 25): a vida, o dano, a velocidade e os raios dos três, que ficam azuis e tremendo.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class InfernalForm {
    private static final ResourceLocation DAMAGE_ID = MeguSMPOrigins.id("worm_infernal_damage");
    private static final ResourceLocation HEALTH_ID = MeguSMPOrigins.id("worm_infernal_health");
    private static final ResourceLocation COLD_HEALTH_ID = MeguSMPOrigins.id("worm_infernal_cold_health");
    private static final ResourceLocation SPEED_ID = MeguSMPOrigins.id("worm_infernal_speed");
    private static final ResourceLocation COLD_SPEED_ID = MeguSMPOrigins.id("worm_infernal_cold_speed");
    private static final ResourceLocation ATTACK_SPEED_ID = MeguSMPOrigins.id("worm_infernal_attack_speed");

    public static final int RETURN_TICKS = 3 * 60 * 20;
    private static final double COLD_LOSS_CAP = 0.4;
    private static final int HASTE_TICKS = 60;
    private static final double SMALL_REACH = 7.0;
    private static final double MEDIUM_FIRE_RANGE = 4.0;
    private static final double EXPLOSION_RADIUS = 4.0;
    private static final float EXPLOSION_DAMAGE = 14.0f;
    private static final int FIGHT_MEMORY_TICKS = 15 * 20;

    private static final class Cluster {
        @Nullable InfernalWormEntity small;
        @Nullable InfernalWormEntity medium;
        // A vida que sobrou (0 a 1), para quando elas são refeitas (outra dimensão)
        float smallHealth = 1.0f;
        float mediumHealth = 1.0f;
        long smallReturns;
        long mediumReturns;
        // A pequena morreu antes da média: a média fica com o que era dela
        boolean inherited;
        int nextBite;
        // Onde cada uma fica em volta dele; no nível 20 muda o tempo todo
        double orbit;
        long hasteUntil;
        // O que a tela dele já sabe (InfernalStatusPayload)
        @Nullable InfernalStatusPayload sent;
    }

    private static final Map<UUID, Cluster> CLUSTERS = PlayerMemory.untilLogout();

    private InfernalForm() {}

    // O Nether e as dimensões ultraquentes dos mods (as que evaporam água)
    public static boolean isHot(Level level) {
        return level.dimensionType().ultraWarm();
    }

    // Quanto de tudo sobra fora do calor
    private static double strength(int stage, boolean cold) {
        return cold ? 1.0 - Math.min(COLD_LOSS_CAP, 0.25 + 0.05 * Math.max(0, stage - 2)) : 1.0;
    }

    // ===== A grande (o jogador) =====

    static void tick(ServerPlayer player, int stage, long now) {
        Cluster cluster = CLUSTERS.computeIfAbsent(player.getUUID(), id -> new Cluster());
        boolean cold = !isHot(player.level());
        double strength = strength(stage, cold);
        CosmicWorm.setPower(player, cold ? 0 : 1);
        tickWorms(player, cluster, stage, now, cold, strength);

        boolean small = cluster.small != null;
        boolean medium = cluster.medium != null;
        // O que a pequena dá continua com a média, se foi a pequena que morreu primeiro (nível 25)
        boolean smallGifts = small || medium && cluster.inherited && stage >= 5;
        int dead = (small ? 0 : 1) + (medium ? 0 : 1);

        double damage = 1.4 * (stage >= 3 ? 1.3 : 1.0) * (stage >= 5 ? 0.85 : 1.0) * (stage >= 6 ? 1 + 0.15 * dead : 1.0);
        Modifiers.set(player, Attributes.ATTACK_DAMAGE, DAMAGE_ID, damage * strength - 1,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        Modifiers.set(player, Attributes.MAX_HEALTH, HEALTH_ID, stage >= 6 ? 16 : 8, AttributeModifier.Operation.ADD_VALUE);
        Modifiers.setOrRemove(player, Attributes.MAX_HEALTH, COLD_HEALTH_ID, strength - 1,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        Modifiers.setOrRemove(player, Attributes.MOVEMENT_SPEED, SPEED_ID, smallGifts ? 0.2 * (stage >= 3 ? 1.2 : 1.0) : 0,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        Modifiers.setOrRemove(player, Attributes.MOVEMENT_SPEED, COLD_SPEED_ID, strength - 1,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        // As duas mortas (nível 40): ele fica com a pressa da pequena no ataque
        double attackSpeed = (stage >= 8 && dead == 2 ? 1.5 : 1.0) * strength - 1;
        Modifiers.setOrRemove(player, Attributes.ATTACK_SPEED, ATTACK_SPEED_ID, attackSpeed,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        if (player.getHealth() > player.getMaxHealth()) {
            player.setHealth(player.getMaxHealth());
        }
        // A Pressa da pequena acaba no nível 35
        if (smallGifts && stage < 7 && now >= cluster.hasteUntil) {
            player.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, HASTE_TICKS, 0, true, false, true));
            cluster.hasteUntil = now + HASTE_TICKS / 2;
        }
        if (medium || stage >= 8 && dead == 2) {
            burn(player, medium ? cluster.medium : player, stage, now, strength);
        }
        if (isFireproof(cluster, stage) && player.getRemainingFireTicks() > 0) {
            player.clearFire();
        }
        InfernalStatusPayload status = new InfernalStatusPayload(small ? 0L : cluster.smallReturns,
                medium ? 0L : cluster.mediumReturns);
        if (!status.equals(cluster.sent)) {
            cluster.sent = status;
            PacketDistributor.sendToPlayer(player, status);
        }
        WormGrab.tick(player, now);
    }

    private static boolean isFireproof(Cluster cluster, int stage) {
        return stage >= 6 || cluster.medium != null;
    }

    static void leave(ServerPlayer player) {
        Cluster cluster = CLUSTERS.remove(player.getUUID());
        if (cluster != null) {
            remove(cluster.small);
            remove(cluster.medium);
        }
        WormGrab.release(player);
        Modifiers.remove(player, Attributes.ATTACK_DAMAGE, DAMAGE_ID);
        Modifiers.remove(player, Attributes.MAX_HEALTH, HEALTH_ID);
        Modifiers.remove(player, Attributes.MAX_HEALTH, COLD_HEALTH_ID);
        Modifiers.remove(player, Attributes.MOVEMENT_SPEED, SPEED_ID);
        Modifiers.remove(player, Attributes.MOVEMENT_SPEED, COLD_SPEED_ID);
        Modifiers.remove(player, Attributes.ATTACK_SPEED, ATTACK_SPEED_ID);
    }

    // ===== As duas seguidoras =====

    private static void tickWorms(ServerPlayer player, Cluster cluster, int stage, long now, boolean cold, double strength) {
        cluster.small = refresh(player, cluster, cluster.small, true, stage, now, cold, strength);
        cluster.medium = refresh(player, cluster, cluster.medium, false, stage, now, cold, strength);
        if (cluster.small != null) {
            cluster.inherited = false;
        }
        // Atrás dele, uma de cada lado. No nível 20 elas giram em volta e passam na frente: dá para acertar a média sem querer
        double behind = Math.toRadians(player.yBodyRot) - Math.PI / 2;
        cluster.orbit = stage >= 4 ? cluster.orbit + 0.055 : settle(cluster.orbit);
        LivingEntity prey = cluster.small != null || cluster.inherited && stage >= 5 ? prey(player) : null;
        if (cluster.small != null) {
            slither(player, cluster.small, behind + 0.75 + cluster.orbit, 1.7, prey);
            bite(player, cluster, cluster.small, prey, stage, strength);
        }
        if (cluster.medium != null) {
            LivingEntity inheritedPrey = cluster.small == null ? prey : null;
            slither(player, cluster.medium, behind - 0.75 + cluster.orbit, 1.9, inheritedPrey);
            if (inheritedPrey != null) {
                bite(player, cluster, cluster.medium, inheritedPrey, stage, strength);
            }
        }
    }

    // De volta à formação de sempre, aos poucos
    private static double settle(double orbit) {
        double rest = Math.IEEEremainder(orbit, Math.PI * 2);
        return Math.abs(rest) < 0.06 ? 0 : rest * 0.9;
    }

    private static void slither(ServerPlayer player, InfernalWormEntity worm, double angle, double distance,
                                @Nullable LivingEntity prey) {
        Vec3 goal;
        if (prey != null) {
            Vec3 away = worm.position().subtract(prey.position());
            Vec3 side = away.horizontalDistanceSqr() < 0.01 ? new Vec3(1, 0, 0) : away.multiply(1, 0, 1).normalize();
            goal = prey.position().add(side.scale(prey.getBbWidth() / 2 + 0.5)).add(0, 0.2, 0);
        } else {
            double wave = Math.sin((player.tickCount + worm.getId() * 7) * 0.12) * 0.15;
            goal = player.position().add(Math.cos(angle) * distance, 0.25 + wave, Math.sin(angle) * distance);
        }
        worm.slither(goal, prey);
    }

    @Nullable
    private static InfernalWormEntity refresh(ServerPlayer player, Cluster cluster, @Nullable InfernalWormEntity worm,
                                              boolean small, int stage, long now, boolean cold, double strength) {
        if (worm != null && worm.isAlive() && worm.level() == player.level() && !worm.isRemoved()) {
            applyHealth(worm, stage, strength);
            worm.setState(cold, small && stage >= 7);
            if (small) {
                cluster.smallHealth = worm.getHealth() / worm.getMaxHealth();
            } else {
                cluster.mediumHealth = worm.getHealth() / worm.getMaxHealth();
            }
            return worm;
        }
        if (worm != null && !worm.isDeadOrDying()) {
            // Ficou em outra dimensão (ou o chunk sumiu): refeita aqui, com a vida que tinha
            worm.discard();
        }
        if (now < (small ? cluster.smallReturns : cluster.mediumReturns)) {
            return null;
        }
        ServerLevel level = player.serverLevel();
        InfernalWormEntity fresh = (small ? MinhocaRegistry.SMALL_WORM : MinhocaRegistry.MEDIUM_WORM).get().create(level);
        if (fresh == null) {
            return null;
        }
        fresh.setup(player);
        fresh.setState(cold, small && stage >= 7);
        fresh.moveTo(player.getX(), player.getY() + 0.3, player.getZ(), player.getYRot(), 0.0f);
        applyHealth(fresh, stage, strength);
        fresh.setHealth(Math.max(1.0f, fresh.getMaxHealth() * (small ? cluster.smallHealth : cluster.mediumHealth)));
        level.addFreshEntity(fresh);
        return fresh;
    }

    private static void applyHealth(InfernalWormEntity worm, int stage, double strength) {
        // A pequena perde vida nos níveis 30 e 35
        double max = worm.isSmall() ? stage >= 7 ? 6 : stage >= 6 ? 9 : 12 : 24;
        var attribute = worm.getAttribute(Attributes.MAX_HEALTH);
        double value = Math.max(1.0, Math.round(max * strength));
        if (attribute != null && attribute.getBaseValue() != value) {
            attribute.setBaseValue(value);
            if (worm.getHealth() > value) {
                worm.setHealth((float) value);
            }
        }
    }

    // Conferido pela própria minhoca a cada tick: sem dono, ela some
    public static boolean owns(InfernalWormEntity worm) {
        Cluster cluster = worm.getOwnerUUID() == null ? null : CLUSTERS.get(worm.getOwnerUUID());
        return cluster != null && (cluster.small == worm || cluster.medium == worm || worm.tickCount <= 1)
                || worm.isDeadOrDying();
    }

    private static void remove(@Nullable InfernalWormEntity worm) {
        if (worm != null && !worm.isRemoved() && !worm.isDeadOrDying()) {
            worm.discard();
        }
    }

    public static float mediumDamageTaken(@Nullable ServerPlayer owner, boolean cold) {
        int stage = owner == null ? 0 : WormStage.of(owner);
        return stage >= 4 ? 1.3f : stage >= 3 ? 1.15f : 1.0f;
    }

    // ===== Quem elas atacam =====

    // Os mobs hostis e quem está lutando com ele há pouco (jogador ou bicho), nunca um aliado
    private static boolean isEnemy(ServerPlayer player, LivingEntity target) {
        if (!MediadorAllies.isHarmableFoe(player, target)) {
            return false;
        }
        if (target instanceof Enemy) {
            return true;
        }
        return target == player.getLastHurtByMob() && player.tickCount - player.getLastHurtByMobTimestamp() < FIGHT_MEMORY_TICKS
                || target == player.getLastHurtMob() && player.tickCount - player.getLastHurtMobTimestamp() < FIGHT_MEMORY_TICKS;
    }

    private static List<LivingEntity> enemies(ServerPlayer player, Entity center, double radius) {
        return player.serverLevel().getEntitiesOfClass(LivingEntity.class, center.getBoundingBox().inflate(radius),
                target -> target.distanceToSqr(center) <= radius * radius && isEnemy(player, target));
    }

    @Nullable
    private static LivingEntity prey(ServerPlayer player) {
        LivingEntity best = null;
        for (LivingEntity target : enemies(player, player, SMALL_REACH)) {
            if (best == null || target.distanceToSqr(player) < best.distanceToSqr(player)) {
                best = target;
            }
        }
        return best;
    }

    private static void bite(ServerPlayer player, Cluster cluster, InfernalWormEntity worm, @Nullable LivingEntity prey,
                             int stage, double strength) {
        if (prey == null || player.tickCount < cluster.nextBite
                || worm.distanceToSqr(prey) > Math.pow(prey.getBbWidth() / 2 + 1.6, 2)) {
            return;
        }
        cluster.nextBite = player.tickCount + (stage >= 7 ? 8 : 20);
        float damage = (float) ((stage >= 7 ? 4.0 : 3.0) * strength);
        // A mordida não gasta a invencibilidade do alvo: senão ela protegeria a presa dos golpes do jogador
        int invulnerable = prey.invulnerableTime;
        prey.invulnerableTime = 0;
        prey.hurt(player.damageSources().mobAttack(worm), damage);
        prey.invulnerableTime = invulnerable;
        worm.swing(InteractionHand.MAIN_HAND);
        player.serverLevel().playSound(null, worm.getX(), worm.getY(), worm.getZ(), SoundEvents.PHANTOM_BITE,
                SoundSource.PLAYERS, 0.5f, 1.3f);
    }

    private static void burn(ServerPlayer player, Entity center, int stage, long now, double strength) {
        if (now % 10 != 0) {
            return;
        }
        double radius = MEDIUM_FIRE_RANGE * (stage >= 4 ? 2 : 1) * strength;
        for (LivingEntity target : enemies(player, center, radius)) {
            if (!target.fireImmune()) {
                target.igniteForSeconds(3.0f);
            }
        }
    }

    // ===== A morte de uma delas =====

    public static void onWormDeath(ServerLevel level, InfernalWormEntity worm) {
        UUID ownerId = worm.getOwnerUUID();
        ServerPlayer owner = ownerId == null ? null : level.getServer().getPlayerList().getPlayer(ownerId);
        Cluster cluster = ownerId == null ? null : CLUSTERS.get(ownerId);
        if (owner == null || cluster == null) {
            return;
        }
        long now = level.getGameTime();
        int stage = WormStage.of(owner);
        if (worm.isSmall()) {
            cluster.small = null;
            cluster.smallHealth = 1.0f;
            cluster.smallReturns = now + RETURN_TICKS;
            cluster.inherited = cluster.medium != null;
        } else {
            boolean strong = cluster.inherited && stage >= 5;
            cluster.medium = null;
            cluster.mediumHealth = 1.0f;
            cluster.mediumReturns = now + RETURN_TICKS;
            explode(level, owner, worm, stage, strong);
            cluster.inherited = false;
        }
        owner.displayClientMessage(Component.translatable(worm.isSmall() ? "message.megusmp_origins.worm.small_died"
                : "message.megusmp_origins.worm.medium_died").withColor(WormForm.INFERNAL.color), true);
    }

    // A explosão da média: +50% de raio no nível 20, e mais 50% se ela tinha herdado a pequena. Não quebra blocos e não fere o
    // dono, o time dele nem as irmãs
    private static void explode(ServerLevel level, ServerPlayer owner, InfernalWormEntity worm, int stage, boolean inherited) {
        double strength = strength(stage, worm.isCold());
        double radius = EXPLOSION_RADIUS * (stage >= 4 ? 1.5 : 1.0) * (inherited ? 1.5 : 1.0) * strength;
        Vec3 center = worm.position().add(0, 0.5, 0);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius),
                living -> MediadorAllies.isHarmableFoe(owner, living))) {
            double distance = Math.sqrt(target.distanceToSqr(center));
            if (distance > radius) {
                continue;
            }
            float damage = (float) (EXPLOSION_DAMAGE * strength * (1 - 0.6 * distance / radius));
            if (target.hurt(level.damageSources().explosion(worm, owner), damage)) {
                Vec3 push = target.position().subtract(center).normalize().scale(1.1);
                target.setDeltaMovement(target.getDeltaMovement().add(push.x, 0.45, push.z));
                target.hurtMarked = true;
                target.igniteForSeconds(4.0f);
            }
        }
        // O áudio da morte da média já traz a explosão
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, center.x, center.y, center.z, 2, radius / 4, 0.2, radius / 4, 0);
        level.sendParticles(ParticleTypes.FLAME, center.x, center.y, center.z, 120, radius / 3, 0.4, radius / 3, 0.12);
        level.sendParticles(ParticleTypes.LAVA, center.x, center.y, center.z, 30, radius / 4, 0.2, radius / 4, 0);
    }

    // ===== O dano que ele leva =====

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Cluster cluster = CLUSTERS.get(player.getUUID());
        if (cluster == null) {
            return;
        }
        int stage = WormStage.of(player);
        if (event.getSource().is(DamageTypeTags.IS_FIRE) && isFireproof(cluster, stage)) {
            event.setCanceled(true);
            return;
        }
        // Sozinho no nível 40: o couro endurece
        if (stage >= 8 && cluster.small == null && cluster.medium == null) {
            event.setAmount(event.getAmount() * 0.8f);
        }
    }
}
