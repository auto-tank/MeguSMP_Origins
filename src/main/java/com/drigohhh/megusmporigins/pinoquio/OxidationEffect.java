package com.drigohhh.megusmporigins.pinoquio;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;

// Oxidação: o "veneno" do corpo de metal do Pinóquio, a única forma de veneno que o atinge (ele é imune ao vanilla).
// Toda poção que tenta fazer efeito nele vira 5s disto (ver RustingBody). Funciona como o Veneno I vanilla: 1 de vida a
// cada 25 ticks (dano mágico), sem nunca matar (para em meio coração).
public class OxidationEffect extends MobEffect {
    private static final int RUST_COLOR = 0x8B3A0E;
    private static final int TICK_INTERVAL = 25;

    public OxidationEffect() {
        super(MobEffectCategory.HARMFUL, RUST_COLOR);
    }

    @Override
    public boolean applyEffectTick(LivingEntity entity, int amplifier) {
        if (entity.getHealth() > 1.0f) {
            entity.hurt(entity.damageSources().magic(), 1.0f);
        }
        return true;
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        int interval = TICK_INTERVAL >> amplifier;
        return interval <= 0 || duration % interval == 0;
    }
}
