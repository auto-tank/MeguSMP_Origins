package com.drigohhh.megusmporigins.interprete;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.compat.IronsSpellbooksCompat;
import com.drigohhh.megusmporigins.registry.interprete.InterpreteRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Intervenção (power megusmp_origins:interprete_dos_ventos/intervencao, só no Intérprete dos Ventos Evoluído): o ar
// protege o Intérprete sem ele pensar. O primeiro golpe de alguém (corpo a corpo, flecha, feitiço, explosão: qualquer
// dano com um atacante) é anulado e ergue uma barreira de ar por 3s, que anula todo golpe de alguém enquanto dura.
// Cada golpe anulado (o que ergueu a barreira inclusive) solta a rajada de uma wind charge dentro dele, só como efeito
// (sem empurrar quem está perto), e arremessa o atacante para longe, esteja onde estiver (o atirador de uma flecha, o
// mago de um feitiço). Recarga de 30s depois que a barreira cai, com o relógio do bastão de breeze
// (SkillClock.WIND_INTERVENTION: a barreira e depois a recarga).
// - Dano sem atacante (queda, fogo, veneno, afogamento) e o que ignora invencibilidade (void, /kill) não contam.
// - Um golpe que a Evasão ou o Manto Abissal do Iron's vão esquivar fica com o Iron's e não gasta a barreira.
// - Criativo e espectador não usam.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class WindIntervention {
    private static final int BARRIER_TICKS = 3 * 20;
    private static final int COOLDOWN_TICKS = 30 * 20;
    // O mesmo atacante só solta a rajada e é arremessado de novo depois disso (golpes de vários projéteis, feixes que
    // acertam todo tick); os golpes no meio continuam anulados
    private static final int PUSH_INTERVAL = 10;
    private static final double PUSH_HORIZONTAL = 1.6;
    private static final double PUSH_UP = 0.55;
    private static final double BARRIER_RADIUS = 1.3;

    // Só no servidor: quando cada atacante foi arremessado pela última vez pela barreira de cada Intérprete
    private static final Map<UUID, Map<UUID, Long>> LAST_PUSH = new HashMap<>();

    private WindIntervention() {}

    public static boolean hasIntervention(Player player) {
        return player.getAttributeValue(InterpreteRegistry.WIND_INTERVENTION) > 0.5;
    }

    // HIGH: antes da esquiva do Iron's (NORMAL), para não gastar a barreira num golpe que ele esquivaria
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !hasIntervention(player)
                || player.isCreative() || player.isSpectator()) {
            return;
        }
        DamageSource source = event.getSource();
        Entity attacker = source.getEntity();
        if (attacker == null || attacker == player || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || IronsSpellbooksCompat.wouldEvade(player, source)) {
            return;
        }
        long now = player.level().getGameTime();
        SkillClocks.clampStoredTime(player, InterpreteRegistry.INTERVENTION_USED, 0L);
        long used = player.getData(InterpreteRegistry.INTERVENTION_USED);
        boolean barrier = used != 0L && now < used + BARRIER_TICKS;
        if (!barrier) {
            if (used != 0L && now < used + BARRIER_TICKS + COOLDOWN_TICKS) {
                return;
            }
            player.setData(InterpreteRegistry.INTERVENTION_USED, now);
            LAST_PUSH.remove(player.getUUID());
        }
        event.setCanceled(true);
        // O mesmo atacante dentro do intervalo (feixes, rajadas de projéteis): só anula, sem repetir a rajada
        Map<UUID, Long> pushed = LAST_PUSH.computeIfAbsent(player.getUUID(), id -> new HashMap<>());
        Long last = pushed.get(attacker.getUUID());
        if (last != null && now - last < PUSH_INTERVAL) {
            return;
        }
        pushed.put(attacker.getUUID(), now);
        burst(player);
        push(player, attacker);
    }

    // A rajada da wind charge dentro dele, só o efeito
    private static void burst(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        double y = player.getY() + player.getBbHeight() * 0.5;
        level.sendParticles(ParticleTypes.GUST_EMITTER_SMALL, player.getX(), y, player.getZ(), 1, 0, 0, 0, 0);
        level.playSound(null, player.getX(), y, player.getZ(), SoundEvents.WIND_CHARGE_BURST.value(), SoundSource.PLAYERS,
                1.0f, 0.9f + player.getRandom().nextFloat() * 0.2f);
    }

    // Arremessa o atacante para longe do Intérprete, como a rajada de uma wind charge (resistência a empurrão reduz)
    private static void push(ServerPlayer player, Entity attacker) {
        if (attacker.level() != player.level() || !attacker.isAlive() || attacker.isSpectator()
                || (attacker instanceof Player other && other.getAbilities().flying)) {
            return;
        }
        Vec3 away = new Vec3(attacker.getX() - player.getX(), 0, attacker.getZ() - player.getZ());
        if (away.lengthSqr() < 1.0e-4) {
            away = player.getLookAngle().multiply(1, 0, 1);
        }
        away = away.normalize();
        double scale = 1.0;
        if (attacker instanceof LivingEntity living) {
            scale = Math.max(0.0, 1.0 - living.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
        }
        if (scale <= 0.0) {
            return;
        }
        Vec3 motion = attacker.getDeltaMovement().multiply(0.5, 0, 0.5)
                .add(away.x * PUSH_HORIZONTAL * scale, PUSH_UP * scale, away.z * PUSH_HORIZONTAL * scale);
        attacker.setDeltaMovement(motion);
        attacker.hurtMarked = true;
        attacker.resetFallDistance();
        ServerLevel level = player.serverLevel();
        level.sendParticles(ParticleTypes.GUST, attacker.getX(), attacker.getY() + attacker.getBbHeight() * 0.5,
                attacker.getZ(), 1, 0, 0, 0, 0);
        level.playSound(null, attacker.getX(), attacker.getY(), attacker.getZ(), SoundEvents.BREEZE_WIND_CHARGE_BURST.value(),
                SoundSource.PLAYERS, 0.8f, 1.0f);
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean has = hasIntervention(player);
        long used = player.getData(InterpreteRegistry.INTERVENTION_USED);
        long now = player.level().getGameTime();
        long barrierEnd = used == 0L ? 0L : used + BARRIER_TICKS;
        boolean barrier = has && now < barrierEnd;
        SkillClocks.sync(player, SkillClock.WIND_INTERVENTION, has, barrier ? barrierEnd : 0L, BARRIER_TICKS, 0L, 0,
                used == 0L ? 0L : barrierEnd + COOLDOWN_TICKS, COOLDOWN_TICKS);
        // A barreira: um anel de vento girando em volta dele
        if (barrier && now % 2 == 0) {
            ServerLevel level = player.serverLevel();
            double angle = now * 0.45;
            for (int i = 0; i < 3; i++) {
                double a = angle + i * (Math.PI * 2 / 3);
                double y = player.getY() + 0.2 + ((now / 2 + i) % 5) * player.getBbHeight() / 5;
                level.sendParticles(ParticleTypes.SMALL_GUST, player.getX() + Math.cos(a) * BARRIER_RADIUS, y,
                        player.getZ() + Math.sin(a) * BARRIER_RADIUS, 1, 0, 0, 0, 0);
            }
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_PUSH.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        LAST_PUSH.clear();
    }
}
