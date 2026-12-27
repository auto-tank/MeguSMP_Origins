package com.drigohhh.megusmporigins.skyborn;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// O corpo da Skyborn no ar:
// - Queda: o dano de queda cai FALL_MULTIPLIER (40% a menos).
// - Maça no voo: cada bloco voado com as asas abertas (Pássaro Divino) acumula impulso. Acertar alguém com a maça
//   voando converte esse impulso numa queda (RATIO bloco de queda a cada bloco voado, até MAX_FALL) e o golpe sai como
//   o golpe de queda da maça do vanilla: o dano extra pela queda (e os encantamentos dela, como Densidade e Brecha), o
//   empurrão em volta, o som e o quique. O voo acaba no golpe, e a queda seguinte não dá dano. Se ela já estiver
//   mergulhando, vale a maior das duas quedas.
// - Lentidão na Queda: com as asas abertas a elytra voa normal (o efeito prende a gravidade quase em zero e a elytra
//   não mergulha nem ganha velocidade). O efeito fica guardado enquanto ela voa e volta, com o tempo que sobrou, ao
//   fechar as asas ou pousar; o pouso com ele guardado não dá dano de queda.
// Só no servidor.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class SkyMace {
    private static final float FALL_MULTIPLIER = 0.6f;
    // 1 bloco de queda a cada 5 voados; no máximo uma queda de 25 blocos (125 blocos de voo)
    private static final double RATIO = 0.2;
    private static final float MAX_FALL = 25.0f;
    // O mínimo do golpe de queda da maça no vanilla (MaceItem.canSmashAttack)
    private static final float MIN_SMASH_FALL = 1.5f;
    // Um passo maior que isso num tick é teleporte, não voo
    private static final double MAX_STEP = 4.0;

    // Quanto cada Skyborn voou desde que abriu as asas e onde estava no último tick
    private static final Map<UUID, Double> FLOWN = new HashMap<>();
    private static final Map<UUID, Vec3> LAST_POS = new HashMap<>();
    // Quem deu o golpe da maça voando: a próxima queda não dá dano
    private static final Set<UUID> SMASHED = new HashSet<>();

    // A Lentidão na Queda guardada durante o voo: até que tick ela vale (INFINITE = sem fim) e como era
    private record StoredSlowFall(long end, int amplifier, boolean ambient, boolean visible, boolean showIcon) {
        static final long INFINITE = -1L;
    }

    private static final Map<UUID, StoredSlowFall> SLOW_FALL = new HashMap<>();

    private SkyMace() {}

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        UUID id = player.getUUID();
        tickSlowFall(player);
        if (!Skyborn.isSkyborn(player) || !player.isFallFlying()) {
            FLOWN.remove(id);
            LAST_POS.remove(id);
            if (player.onGround() || player.isInWater()) {
                SMASHED.remove(id);
            }
            return;
        }
        // Abriu as asas de novo: o golpe anterior já não protege a próxima queda
        SMASHED.remove(id);
        Vec3 pos = player.position();
        Vec3 last = LAST_POS.put(id, pos);
        if (last != null) {
            double step = pos.distanceTo(last);
            if (step <= MAX_STEP) {
                FLOWN.merge(id, step, Double::sum);
            }
        }
    }

    // Voando, a Lentidão na Queda sai e fica guardada (se vier outra no meio do voo, vale a que durar mais); sem voar,
    // ela volta com o tempo que sobrou
    private static void tickSlowFall(ServerPlayer player) {
        UUID id = player.getUUID();
        long now = player.level().getGameTime();
        if (Skyborn.isSkyborn(player) && player.isFallFlying() && player.isAlive()) {
            MobEffectInstance effect = player.getEffect(MobEffects.SLOW_FALLING);
            if (effect == null) {
                return;
            }
            long end = effect.isInfiniteDuration() ? StoredSlowFall.INFINITE : now + effect.getDuration();
            StoredSlowFall stored = SLOW_FALL.get(id);
            if (stored == null || lasts(end, stored.end())) {
                SLOW_FALL.put(id, new StoredSlowFall(end, effect.getAmplifier(), effect.isAmbient(), effect.isVisible(),
                        effect.showIcon()));
            }
            player.removeEffect(MobEffects.SLOW_FALLING);
            return;
        }
        restoreSlowFall(player);
    }

    private static boolean lasts(long end, long than) {
        return than != StoredSlowFall.INFINITE && (end == StoredSlowFall.INFINITE || end > than);
    }

    private static void restoreSlowFall(ServerPlayer player) {
        StoredSlowFall stored = SLOW_FALL.remove(player.getUUID());
        if (stored == null) {
            return;
        }
        int duration = stored.end() == StoredSlowFall.INFINITE ? MobEffectInstance.INFINITE_DURATION
                : (int) (stored.end() - player.level().getGameTime());
        if (duration == MobEffectInstance.INFINITE_DURATION || duration > 0) {
            player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, duration, stored.amplifier(), stored.ambient(),
                    stored.visible(), stored.showIcon()));
        }
    }

    // Antes do golpe ser calculado: a queda vem do voo e as asas fecham, para o vanilla tratar como golpe de queda
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onAttack(AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !player.isFallFlying() || !Skyborn.isSkyborn(player)
                || !(player.getMainHandItem().getItem() instanceof MaceItem)) {
            return;
        }
        double flown = FLOWN.getOrDefault(player.getUUID(), 0.0);
        float fall = Math.max(player.fallDistance, (float) Math.min(MAX_FALL, flown * RATIO));
        // Pouco voo: não chega ao golpe de queda da maça; o golpe sai normal e ela continua voando
        if (fall <= MIN_SMASH_FALL) {
            return;
        }
        player.fallDistance = fall;
        player.stopFallFlying();
        FLOWN.remove(player.getUUID());
        LAST_POS.remove(player.getUUID());
        SMASHED.add(player.getUUID());
    }

    @SubscribeEvent
    public static void onFall(LivingFallEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !Skyborn.isSkyborn(player)) {
            return;
        }
        // O golpe da maça no voo ou o pouso com a Lentidão na Queda guardada: sem dano
        if (SMASHED.remove(player.getUUID()) | SLOW_FALL.containsKey(player.getUUID())) {
            event.setDamageMultiplier(0.0f);
            return;
        }
        event.setDamageMultiplier(event.getDamageMultiplier() * FALL_MULTIPLIER);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            SLOW_FALL.remove(player.getUUID());
        }
    }

    // Antes de salvar o jogador: a Lentidão na Queda guardada volta para ele (não se perde ao sair voando)
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            restoreSlowFall(player);
        }
        UUID id = event.getEntity().getUUID();
        FLOWN.remove(id);
        LAST_POS.remove(id);
        SMASHED.remove(id);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        FLOWN.clear();
        LAST_POS.clear();
        SMASHED.clear();
        SLOW_FALL.clear();
    }
}
