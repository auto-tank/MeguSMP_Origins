package com.drigohhh.megusmporigins.tochaescura;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.tochaescura.TochaEscuraRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

// Corpo da Sombra (passiva da Tocha Escura e sua Fome), e as regras de luz que as skills dela usam:
// - escuro: luz 7 ou menos na altura dos olhos (a do céu já conta a noite), como o vanilla considera escuro;
// - sol: de dia, céu aberto na altura dos olhos, sem chuva, água nem neve fofa. Escondido na sombra do marcado
//   (ShadowCommand) ele nunca está no sol;
// - as skills só saem no escuro; tentar no sol queima por 2s (canActivate);
// - no sol: Fraqueza II, Lentidão I e Fome I; à noite (nas dimensões com dia e noite): Visão Noturna e Velocidade I;
// - 1 coração a menos (attribute_modifier no power).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class ShadowBody {
    public static final int DARK_LIGHT = 7;
    private static final int UPDATE_TICKS = 20;
    private static final int EFFECT_TICKS = 40;
    // A Visão Noturna pisca com menos de 10s: fica sempre acima disso
    private static final int NIGHT_VISION_TICKS = 15 * 20;
    private static final int NIGHT_VISION_RENEW = 11 * 20;
    private static final int TRY_IN_SUN_FIRE_SECONDS = 2;

    private ShadowBody() {}

    // Vale nos dois lados: o atributo é sincronizado
    public static boolean isDarkTorch(Player player) {
        return player.getAttributes().hasAttribute(TochaEscuraRegistry.DARK_TORCH)
                && player.getAttributeValue(TochaEscuraRegistry.DARK_TORCH) > 0.5;
    }

    public static boolean isDark(Player player) {
        return player.level().getMaxLocalRawBrightness(BlockPos.containing(player.getEyePosition())) <= DARK_LIGHT;
    }

    public static boolean inSun(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BlockPos eyes = BlockPos.containing(player.getEyePosition());
        return level.isDay() && !ShadowCommand.isHidden(player) && !player.isInWaterRainOrBubble()
                && !player.isInPowderSnow && !player.wasInPowderSnow && level.canSeeSky(eyes);
    }

    // As skills só saem no escuro: no sol ele queima por 2s, em outro lugar claro só é avisado
    public static boolean canActivate(ServerPlayer player) {
        if (inSun(player)) {
            player.igniteForSeconds(TRY_IN_SUN_FIRE_SECONDS);
            player.displayClientMessage(Component.literal("O sol queima a sua sombra").withStyle(ChatFormatting.GOLD), true);
            return false;
        }
        if (!isDark(player)) {
            player.displayClientMessage(Component.literal("Sua sombra só age no escuro").withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        return true;
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % UPDATE_TICKS != 0
                || !isDarkTorch(player) || player.isSpectator() || !player.isAlive()) {
            return;
        }
        if (inSun(player)) {
            keep(player, MobEffects.WEAKNESS, 1, EFFECT_TICKS, EFFECT_TICKS);
            keep(player, MobEffects.MOVEMENT_SLOWDOWN, 0, EFFECT_TICKS, EFFECT_TICKS);
            keep(player, MobEffects.HUNGER, 0, EFFECT_TICKS, EFFECT_TICKS);
        }
        if (player.serverLevel().isNight()) {
            keep(player, MobEffects.NIGHT_VISION, 0, NIGHT_VISION_TICKS, NIGHT_VISION_RENEW);
            keep(player, MobEffects.MOVEMENT_SPEED, 0, EFFECT_TICKS, EFFECT_TICKS);
        }
    }

    // O efeito (ambiente, sem partículas nem ícone) renovado quando está para acabar. Um mais forte (uma poção) fica
    private static void keep(ServerPlayer player, Holder<MobEffect> effect, int amplifier, int ticks, int renewBelow) {
        MobEffectInstance current = player.getEffect(effect);
        if (current != null && (current.getAmplifier() > amplifier || (current.getAmplifier() == amplifier
                && (current.isInfiniteDuration() || current.getDuration() > renewBelow)))) {
            return;
        }
        player.addEffect(new MobEffectInstance(effect, ticks, amplifier, true, false, false));
    }
}
