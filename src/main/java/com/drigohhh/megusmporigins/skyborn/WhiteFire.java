package com.drigohhh.megusmporigins.skyborn;

import com.drigohhh.megusmporigins.anjo.Angels;
import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.network.WhiteFirePayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.food.FoodData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// Quem queima com fogo branco (entrou no fogo branco, pegou um raio do Lamento das Nuvens): enquanto o fogo dele durar,
// - o dano de estar pegando fogo dobra (o de estar dentro do fogo branco já é dobrado no próprio bloco);
// - Fraqueza I;
// - jogadores perdem meio pernil (1 ponto de fome) a cada DRAIN_INTERVAL.
// A chama é branca para todos (SkybornClient): o servidor deixa desligada a marca vanilla de "pegando fogo" que vai para os
// clientes (o fogo continua queimando no servidor, que conta pelos ticks de fogo), e cada cliente desenha a chama branca de
// quem o servidor avisou (WhiteFirePayload). Apagado (água, chuva, os ticks acabaram), volta a ser uma pessoa comum.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class WhiteFire {
    private static final int DRAIN_INTERVAL = 30;
    private static final int WEAKNESS_TICKS = 40;
    private static final int WEAKNESS_REFRESH = 20;

    // Só no servidor: quem queima agora → o tick (gameTime) da próxima perda de fome
    private static final Map<LivingEntity, Long> BURNING = new HashMap<>();
    // No cliente: os ids de rede de quem queima com fogo branco (WhiteFirePayload)
    private static final Set<Integer> CLIENT = new HashSet<>();

    private WhiteFire() {}

    // Põe fogo branco na criatura por seconds segundos (se ela puder pegar fogo)
    public static void ignite(LivingEntity entity, float seconds) {
        if (entity.level().isClientSide || entity.fireImmune() || Angels.isConstruct(entity)) {
            return;
        }
        entity.igniteForSeconds(seconds);
        mark(entity);
    }

    // O fogo que ela já tem passa a ser branco
    public static void mark(LivingEntity entity) {
        // O Construto dos Anjos é imune a todo fogo (nem a Fraqueza nem a fome do fogo branco)
        if (entity.level().isClientSide || BURNING.containsKey(entity) || Angels.isConstruct(entity)) {
            return;
        }
        BURNING.put(entity, entity.level().getGameTime() + DRAIN_INTERVAL);
        WhiteFirePayload.broadcast(entity, true);
    }

    public static boolean isBurning(LivingEntity entity) {
        return entity.level().isClientSide ? CLIENT.contains(entity.getId()) : BURNING.containsKey(entity);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (BURNING.isEmpty()) {
            return;
        }
        for (Map.Entry<LivingEntity, Long> entry : List.copyOf(BURNING.entrySet())) {
            LivingEntity entity = entry.getKey();
            if (entity.isRemoved() || !entity.isAlive() || entity.getRemainingFireTicks() <= 0) {
                BURNING.remove(entity);
                if (!entity.isRemoved()) {
                    WhiteFirePayload.broadcast(entity, false);
                }
                continue;
            }
            // A chama vanilla fica apagada nos clientes (eles desenham a branca)
            entity.setSharedFlagOnFire(false);
            long now = entity.level().getGameTime();
            MobEffectInstance weakness = entity.getEffect(MobEffects.WEAKNESS);
            if (weakness == null || weakness.getDuration() < WEAKNESS_REFRESH) {
                entity.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, WEAKNESS_TICKS, 0));
            }
            if (now >= entry.getValue()) {
                BURNING.put(entity, now + DRAIN_INTERVAL);
                if (entity instanceof ServerPlayer player && !player.getAbilities().invulnerable) {
                    FoodData food = player.getFoodData();
                    food.setFoodLevel(Math.max(0, food.getFoodLevel() - 1));
                }
            }
        }
    }

    // O dano de estar pegando fogo dobra
    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getSource().is(DamageTypes.ON_FIRE) && BURNING.containsKey(event.getEntity())) {
            event.setAmount(event.getAmount() * 2.0f);
        }
    }

    // Quem passa a enxergar alguém queimando fica sabendo
    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof LivingEntity target && BURNING.containsKey(target)
                && event.getEntity() instanceof ServerPlayer viewer) {
            WhiteFirePayload.send(viewer, target, true);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        BURNING.clear();
    }

    // ===== Cliente (o pacote chama; o desenho fica em SkybornClient) =====

    public static void setClient(int entityId, boolean burning) {
        if (burning) {
            CLIENT.add(entityId);
        } else {
            CLIENT.remove(entityId);
        }
    }

    public static Set<Integer> clientView() {
        return CLIENT;
    }

    public static void clearClient() {
        CLIENT.clear();
    }
}
