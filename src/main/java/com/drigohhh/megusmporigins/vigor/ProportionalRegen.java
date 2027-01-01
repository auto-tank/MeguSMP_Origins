package com.drigohhh.megusmporigins.vigor;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.vigor.VigorRegistry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

// Cura proporcional (power oculto megusmp_origins:vigor/cura_proporcional; hoje Superior Um e Skyborn): a regeneração
// natural da comida cura na proporção da vida máxima, então com a mesma comida a barra enche no mesmo tempo que a de
// um jogador normal (10 corações). Com 40 corações cura 4x; com 30, 3x.
// Por cima da cura vanilla, nas mesmas condições dela (FoodData.tick), sem gastar comida a mais:
// - fileira cheia e saturação: a cada 0,5s, até meio coração por 6 de saturação, vezes o que a vida passa de 10 corações;
// - sem saturação e fome em 18 ou mais: a cada 4s, meio coração, vezes o mesmo.
// Respeita a regra naturalRegeneration e passa pelo player.heal (os cortes de cura, como o Corta-Cura, valem nela).
// Só no servidor.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class ProportionalRegen {
    private static final float BASE_MAX_HEALTH = 20.0f;
    private static final int SATURATED_INTERVAL = 10;
    private static final int SLOW_INTERVAL = 80;
    private static final float MAX_REGEN_SATURATION = 6.0f;
    private static final int FULL_FOOD = 20;
    private static final int SLOW_REGEN_FOOD = 18;

    private ProportionalRegen() {}

    public static boolean hasProportionalRegen(ServerPlayer player) {
        return player.getAttributeValue(VigorRegistry.PROPORTIONAL_REGEN) > 0.5;
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % SATURATED_INTERVAL != 0
                || !hasProportionalRegen(player) || !player.isHurt() || !player.isAlive()
                || !player.level().getGameRules().getBoolean(GameRules.RULE_NATURAL_REGENERATION)) {
            return;
        }
        // O que a cura vanilla ganha a mais: 40 corações = 3 vezes a mais (4x no total)
        float extra = player.getMaxHealth() / BASE_MAX_HEALTH - 1.0f;
        if (extra <= 0.0f) {
            return;
        }
        FoodData food = player.getFoodData();
        float saturation = food.getSaturationLevel();
        if (food.getFoodLevel() >= FULL_FOOD && saturation > 0.0f) {
            player.heal(Math.min(saturation, MAX_REGEN_SATURATION) / MAX_REGEN_SATURATION * extra);
        } else if (food.getFoodLevel() >= SLOW_REGEN_FOOD && player.tickCount % SLOW_INTERVAL == 0) {
            player.heal(extra);
        }
    }
}
