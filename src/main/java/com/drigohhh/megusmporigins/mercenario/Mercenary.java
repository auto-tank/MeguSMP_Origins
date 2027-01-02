package com.drigohhh.megusmporigins.mercenario;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.encrid.EncridVision;
import com.drigohhh.megusmporigins.registry.mercenario.MercenarioRegistry;
import com.drigohhh.megusmporigins.tecelao.TricksterShadow;
import com.drigohhh.megusmporigins.util.Modifiers;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.gameevent.GameEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.Map;
import java.util.UUID;

// O Mercenário: o que vale o tempo todo, e o dano que ele causa.
// - Caçador (passiva): Visão Noturna (escondida, renovada, a mesma da Encrid: EncridVision.renew), passos sem som para os
//   outros (o servidor não toca; os que ele ouve o MercenaryClient corta) e sem vibração (sensor de sculk, Warden, a
//   Audição Aguçada do Sculk Demon), e arco, besta e tridente carregando 25% mais rápido (50% no Foco; não somam).
// - Resiliência: os 30% de resistência a repulsão ficam aqui (as curas em Resilience).
// - O dano que ele causa: a penalidade da dívida (Ledger.damageFactor) e o bônus nos marcados do Foco (Focus.bonus).
// As penalidades do Livro de Contas tiram cada coisa daqui no estágio dela (ver Ledger).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Mercenary {
    private static final ResourceLocation KNOCKBACK_ID = MeguSMPOrigins.id("merc_knockback");
    private static final ResourceLocation QUICK_DRAW_ID = MeguSMPOrigins.id("merc_quick_draw");
    private static final double KNOCKBACK_RESISTANCE = 0.3;
    private static final int UPKEEP_INTERVAL = 20;
    // A puxada ganha 1 tick a cada PERIOD[nível] de progresso: 5 → +25%, 3 → +50%
    private static final int[] DRAW_PERIOD = {0, 5, 3};

    // Quem recebeu os modificadores daqui: ao perder a origem, eles saem
    private static final Map<UUID, Boolean> APPLIED = PlayerMemory.untilLogout();

    private Mercenary() {}

    // Vale nos dois lados (o atributo é sincronizado, também para os outros jogadores)
    public static boolean isMercenary(Player player) {
        return player.getAttributeValue(MercenarioRegistry.MERCENARY) >= 1;
    }

    // ===== O que vale o tempo todo =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || (player.tickCount + player.getId()) % UPKEEP_INTERVAL != 0) {
            return;
        }
        if (!isMercenary(player)) {
            if (APPLIED.remove(player.getUUID()) != null) {
                cleanup(player);
            }
            return;
        }
        if (!player.isAlive()) {
            return;
        }
        APPLIED.put(player.getUUID(), true);
        int stage = Ledger.stage(player);
        if (stage < Ledger.MAX_STAGE) {
            EncridVision.renew(player, MobEffects.NIGHT_VISION);
        } else {
            EncridVision.removeOurs(player, MobEffects.NIGHT_VISION);
        }
        Modifiers.setOrRemove(player, Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK_ID,
                stage >= Ledger.STAGE_NO_KNOCKBACK ? 0.0 : KNOCKBACK_RESISTANCE, AttributeModifier.Operation.ADD_VALUE);
        updateQuickDraw(player);
    }

    // O nível da carga rápida agora: o Foco (+50%), senão o do Caçador (+25%) enquanto a dívida não o tirar
    static void updateQuickDraw(ServerPlayer player) {
        int level = Focus.isActive(player) ? 2 : Ledger.stage(player) < Ledger.STAGE_NO_QUICK_DRAW ? 1 : 0;
        Modifiers.setOrRemove(player, MercenarioRegistry.QUICK_DRAW, QUICK_DRAW_ID, level,
                AttributeModifier.Operation.ADD_VALUE);
    }

    private static void cleanup(ServerPlayer player) {
        Modifiers.remove(player, Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK_ID);
        Modifiers.remove(player, MercenarioRegistry.QUICK_DRAW, QUICK_DRAW_ID);
        EncridVision.removeOurs(player, MobEffects.NIGHT_VISION);
        Focus.stop(player);
    }

    // ===== Carga rápida =====

    // Nos dois lados (o cliente desenha a puxada pelo mesmo contador): a cada PERIOD de progresso, um tick a mais. Conta
    // pelo próprio progresso, e não pelo relógio, para o cliente e o servidor pularem sempre nos mesmos ticks. Arco,
    // tridente e besta nunca terminam sozinhos ao zerar, mas o último tick fica de fora por garantia.
    @SubscribeEvent
    public static void onUseTick(LivingEntityUseItemEvent.Tick event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        Item item = event.getItem().getItem();
        if (!(item instanceof ProjectileWeaponItem) && !(item instanceof TridentItem)) {
            return;
        }
        int level = (int) Math.round(player.getAttributeValue(MercenarioRegistry.QUICK_DRAW));
        if (level <= 0 || event.getDuration() <= 1) {
            return;
        }
        int period = DRAW_PERIOD[Math.min(level, DRAW_PERIOD.length - 1)];
        int progress = event.getItem().getUseDuration(player) - event.getDuration();
        if (progress % period == period - 1) {
            event.setDuration(event.getDuration() - 1);
        }
    }

    // ===== Passos sem som e sem vibração =====

    // Os passos que o servidor tocaria para os outros jogadores (os dele o próprio cliente toca: MercenaryClient)
    @SubscribeEvent
    public static void onPlaySound(PlayLevelSoundEvent.AtPosition event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.getSource() != SoundSource.PLAYERS
                || event.getSound() == null) {
            return;
        }
        for (ServerPlayer player : level.players()) {
            if (TricksterShadow.isStepOf(event, player) && isMercenary(player)) {
                event.setCanceled(true);
                return;
            }
        }
    }

    // HIGH: antes de quem escuta as vibrações (a Audição Aguçada do Sculk Demon)
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onGameEvent(VanillaGameEvent event) {
        Entity source = event.getCause();
        if (source instanceof Player player && event.getVanillaEvent().is(GameEvent.STEP.key()) && isMercenary(player)) {
            event.setCanceled(true);
        }
    }

    // ===== O dano que ele causa =====

    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer attacker) || event.getEntity() == attacker
                || !isMercenary(attacker)) {
            return;
        }
        float factor = Ledger.damageFactor(attacker) * Focus.bonus(attacker, event.getEntity());
        if (factor != 1.0f) {
            event.setAmount(event.getAmount() * factor);
        }
    }
}
