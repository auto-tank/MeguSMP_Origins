package com.drigohhh.megusmporigins.mercenario;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.compat.PlayerReviveCompat;
import com.drigohhh.megusmporigins.skillclock.Cooldowns;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

// Resiliência (passiva do Mercenário): abaixo de 7 corações, Regeneração I e Resistência I por 5s; abater um mob hostil
// ou um jogador (Ledger.onDeath) cura 2 corações, se faltar vida. As duas dividem uma recarga de 45s, ou de 30s se ele
// estiver perto de quem pagou a última cobrança (Ledger.signerNearby). Os 30% de resistência a repulsão ficam em
// Mercenary. A dívida tira a cura por abate (Ledger.STAGE_NO_KILL_HEAL) e, no fim, a Resiliência inteira.
// O relógio (SkillClock.MERC_RESILIENCE) mostra a recarga.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Resilience {
    private static final float LOW_HEALTH = 14.0f;
    private static final float KILL_HEAL = 4.0f;
    private static final int EFFECT_TICKS = 5 * 20;
    private static final int COOLDOWN_TICKS = 45 * 20;
    private static final int SIGNER_COOLDOWN_TICKS = 30 * 20;
    private static final int CHECK_TICKS = 10;

    private static final Cooldowns COOLDOWN = new Cooldowns();

    private Resilience() {}

    // A vida pode cair sem dano (a fome, o /attribute): confere também de tempos em tempos
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && (player.tickCount + player.getId()) % CHECK_TICKS == 0
                && Mercenary.isMercenary(player)) {
            checkLowHealth(player);
        }
    }

    @SubscribeEvent
    public static void onDamaged(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && Mercenary.isMercenary(player)) {
            checkLowHealth(player);
        }
    }

    private static void checkLowHealth(ServerPlayer player) {
        if (!player.isAlive() || player.getHealth() >= LOW_HEALTH || COOLDOWN.remaining(player) > 0
                || Ledger.stage(player) >= Ledger.MAX_STAGE || PlayerReviveCompat.isDowned(player)) {
            return;
        }
        player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, EFFECT_TICKS, 0));
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, EFFECT_TICKS, 0));
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_IRON,
                SoundSource.PLAYERS, 1.0f, 0.8f);
        player.displayClientMessage(Component.literal("Resiliência").withStyle(ChatFormatting.GOLD), true);
        start(player);
    }

    // Um abate dele (mob hostil ou jogador): 2 corações, se faltar vida
    static void onKill(ServerPlayer player) {
        if (player.getHealth() >= player.getMaxHealth() || COOLDOWN.remaining(player) > 0
                || Ledger.stage(player) >= Ledger.STAGE_NO_KILL_HEAL) {
            return;
        }
        player.heal(KILL_HEAL);
        player.displayClientMessage(Component.literal("Resiliência: +2 corações").withStyle(ChatFormatting.GOLD), true);
        start(player);
    }

    private static void start(ServerPlayer player) {
        COOLDOWN.start(player, Ledger.signerNearby(player) ? SIGNER_COOLDOWN_TICKS : COOLDOWN_TICKS);
    }

    public static void syncClock(ServerPlayer player) {
        SkillClocks.sync(player, SkillClock.MERC_RESILIENCE, Mercenary.isMercenary(player), 0L, 0, 0L, 0,
                COOLDOWN.end(player), COOLDOWN.total(player, COOLDOWN_TICKS));
    }
}
