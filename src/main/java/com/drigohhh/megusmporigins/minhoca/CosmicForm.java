package com.drigohhh.megusmporigins.minhoca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.combat.InCombat;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.minhoca.MinhocaRegistry;
import com.drigohhh.megusmporigins.util.Modifiers;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.Map;
import java.util.UUID;

// A forma Cósmica: a de todo dia, a que ele tem ao nascer e ao renascer. O voo dela é o WormFlight.
// - Os mobs só a percebem 25% mais de perto (50% a partir do nível 5). Em troca, a partir do nível 5 o mob que ela provocou
//   enxerga 50% mais longe: demora mais para desistir dela.
// - Nível 10, o ímpeto: correndo sem parar por 5s ela vai da velocidade normal até +25% (+40% no nível 15); parar o perde
//   aos poucos. No ímpeto máximo e fora de combate, o primeiro golpe que a põe em combate causa metade do dano.
// - Nível 15: +20% de todo dano que ela causa, e Espinhos II nos golpes corpo a corpo que leva.
// - Nível 20, o atropelo: no ímpeto máximo, trombar com um jogador (menos os aliados) causa 5 corações, joga-o longe e
//   gasta o ímpeto. Ele e o golpe reduzido à metade dão 10s levando 25% menos dano.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class CosmicForm {
    private static final ResourceLocation SPEED_ID = MeguSMPOrigins.id("worm_cosmic_speed");
    private static final ResourceLocation GRUDGE_ID = MeguSMPOrigins.id("worm_grudge");

    private static final double VISIBILITY = 0.75;
    private static final double VISIBILITY_L5 = 0.5;
    private static final double GRUDGE_RANGE = 0.5;
    private static final int RAMP_TICKS = 5 * 20;
    // Parando, o ímpeto some em meio segundo; o servidor recebe as posições aos trancos, então um tick parado não conta
    private static final int RAMP_LOSS = 10;
    private static final int STILL_GRACE = 4;
    // A velocidade muda em 10 degraus, para não mandar o atributo a cada tick
    private static final int RAMP_STEPS = 10;
    private static final double MOVING_SQR = 0.1 * 0.1;
    private static final float DAMAGE_BONUS = 1.2f;
    private static final float FIRST_HIT = 0.5f;
    private static final int SHIELD_TICKS = 10 * 20;
    private static final float SHIELD = 0.75f;
    private static final float TRAMPLE_DAMAGE = 10.0f;
    private static final float THORNS_CHANCE = 0.3f;

    private static final class State {
        int ramp;
        int still;
        double lastX;
        double lastZ;
        long shieldUntil;
        long lastShieldSound;
    }

    private static final Map<UUID, State> STATES = PlayerMemory.untilLogout();

    private CosmicForm() {}

    private static State state(ServerPlayer player) {
        return STATES.computeIfAbsent(player.getUUID(), id -> new State());
    }

    private static double maxBonus(int stage) {
        return stage >= 3 ? 0.4 : stage >= 2 ? 0.25 : 0.0;
    }

    private static boolean atFullSpeed(ServerPlayer player) {
        return state(player).ramp >= RAMP_TICKS;
    }

    static void tick(ServerPlayer player, int stage, long now) {
        WormFlight.tick(player, now);
        State state = state(player);
        double dx = player.getX() - state.lastX;
        double dz = player.getZ() - state.lastZ;
        state.lastX = player.getX();
        state.lastZ = player.getZ();
        double moved = dx * dx + dz * dz;
        // Montada, voando ou levada por um teleporte, não é ela correndo
        boolean running = stage >= 2 && moved > MOVING_SQR && moved < 4.0 && !player.isPassenger()
                && !player.getAbilities().flying && !player.isFallFlying();
        if (running) {
            state.still = 0;
            state.ramp = Math.min(RAMP_TICKS, state.ramp + 1);
        } else if (++state.still > STILL_GRACE || stage < 2) {
            state.ramp = Math.max(0, state.ramp - RAMP_LOSS);
        }
        double steps = Math.floor((double) state.ramp / RAMP_TICKS * RAMP_STEPS) / RAMP_STEPS;
        CosmicWorm.setPower(player, steps);
        Modifiers.setOrRemove(player, Attributes.MOVEMENT_SPEED, SPEED_ID, maxBonus(stage) * steps,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        if (state.ramp >= RAMP_TICKS) {
            if (player.tickCount % 2 == 0) {
                player.serverLevel().sendParticles(ParticleTypes.PORTAL, player.getX(), player.getY() + 0.3, player.getZ(),
                        3, 0.3, 0.2, 0.3, 0.1);
            }
            if (stage >= 4) {
                trample(player, state, now, new Vec3(dx, 0, dz));
            }
        }
    }

    private static void trample(ServerPlayer player, State state, long now, Vec3 direction) {
        for (ServerPlayer target : player.serverLevel().getEntitiesOfClass(ServerPlayer.class,
                player.getBoundingBox().expandTowards(direction).inflate(0.35, 0.0, 0.35),
                other -> other != player && MediadorAllies.isHarmableFoe(player, other))) {
            if (!target.hurt(player.damageSources().playerAttack(player), TRAMPLE_DAMAGE)) {
                continue;
            }
            Vec3 push = direction.lengthSqr() > 1.0E-6 ? direction.normalize() : player.getLookAngle();
            target.setDeltaMovement(push.x * 1.3, 0.55, push.z * 1.3);
            target.hurtMarked = true;
            state.ramp = 0;
            shield(player, state, now);
            play(player, MinhocaRegistry.TRAMPLE.get(), 1.2f);
            player.serverLevel().sendParticles(ParticleTypes.REVERSE_PORTAL, target.getX(), target.getY() + 0.8,
                    target.getZ(), 40, 0.3, 0.5, 0.3, 0.3);
            return;
        }
    }

    private static void shield(ServerPlayer player, State state, long now) {
        state.shieldUntil = now + SHIELD_TICKS;
    }

    private static void play(ServerPlayer player, SoundEvent sound, float volume) {
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS,
                volume, 1.0f);
    }

    static void leave(ServerPlayer player) {
        WormFlight.leave(player);
        STATES.remove(player.getUUID());
        Modifiers.remove(player, Attributes.MOVEMENT_SPEED, SPEED_ID);
    }

    // ===== Os mobs =====

    @SubscribeEvent
    public static void onVisibility(LivingEvent.LivingVisibilityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !CosmicWorm.isWorm(player)) {
            return;
        }
        int stage = WormStage.of(player);
        switch (CosmicWorm.form(player)) {
            case COSMIC -> event.modifyVisibility(stage >= 1 ? VISIBILITY_L5 : VISIBILITY);
            case AQUATIC -> {
                if (stage >= 3 && player.isInWater()) {
                    event.modifyVisibility(0.5);
                }
            }
            case DESERT -> {
                if (CosmicWorm.isBurrowed(player)) {
                    event.modifyVisibility(0.0);
                }
            }
            default -> {
            }
        }
    }

    // ===== Os golpes =====

    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getSource().getEntity() instanceof ServerPlayer attacker && attacker != event.getEntity()
                && CosmicWorm.isForm(attacker, WormForm.COSMIC) && WormStage.of(attacker) >= 3) {
            event.setAmount(event.getAmount() * DAMAGE_BONUS);
        }
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getAmount() <= 0
                || !CosmicWorm.isForm(player, WormForm.COSMIC)) {
            return;
        }
        int stage = WormStage.of(player);
        State state = state(player);
        long now = player.level().getGameTime();
        Entity attacker = event.getSource().getEntity();
        // O primeiro golpe: pela metade. O InCombat só conta o combate depois do dano, então aqui ele ainda está fora
        if (stage >= 2 && attacker != null && attacker != player && atFullSpeed(player) && !InCombat.isInCombat(player)) {
            event.setAmount(event.getAmount() * FIRST_HIT);
            state.ramp = 0;
            play(player, MinhocaRegistry.REDUCTION_READY.get(), 1.0f);
            if (stage >= 4) {
                shield(player, state, now);
            }
            return;
        }
        if (now < state.shieldUntil) {
            event.setAmount(event.getAmount() * SHIELD);
            if (now - state.lastShieldSound >= 10) {
                state.lastShieldSound = now;
                play(player, MinhocaRegistry.REDUCTION_HIT.get(), 1.0f);
            }
        }
    }

    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        if (event.getNewDamage() <= 0) {
            return;
        }
        Entity attacker = event.getSource().getEntity();
        // O mob provocado guarda rancor: enxerga mais longe enquanto estiver carregado
        if (attacker instanceof ServerPlayer worm && event.getEntity() instanceof Mob mob
                && CosmicWorm.isForm(worm, WormForm.COSMIC) && WormStage.of(worm) >= 1) {
            Modifiers.set(mob, Attributes.FOLLOW_RANGE, GRUDGE_ID, GRUDGE_RANGE, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
        }
        // Os Espinhos: só corpo a corpo (quem bateu é quem encostou)
        if (event.getEntity() instanceof ServerPlayer player && attacker instanceof LivingEntity enemy && enemy != player
                && event.getSource().getDirectEntity() == enemy && CosmicWorm.isForm(player, WormForm.COSMIC)
                && WormStage.of(player) >= 3 && player.getRandom().nextFloat() < THORNS_CHANCE) {
            enemy.hurt(player.damageSources().thorns(player), 1.0f + player.getRandom().nextInt(4));
        }
    }
}
