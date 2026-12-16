package com.drigohhh.megusmporigins.oraculo;

import com.drigohhh.megusmporigins.registry.oraculo.OraculoRegistry;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Vector3f;

// Sangramento (a Execução da Machadinha, ver Execution): 2 de dano por segundo, atravessando a armadura (o tipo de dano
// megusmp_origins:bleeding está em minecraft:bypasses_armor), com gotas vermelhas caindo do alvo. Sem textura própria: o ícone é o
// do Dano Instantâneo vanilla (CaduceusClient)
public class BleedingEffect extends MobEffect {
    public static final float DAMAGE = 2.0f;
    private static final int INTERVAL_TICKS = 20;

    public BleedingEffect() {
        super(MobEffectCategory.HARMFUL, 0x8A0303, new DustParticleOptions(new Vector3f(0.6f, 0.0f, 0.0f), 1.0f));
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return duration % INTERVAL_TICKS == 0;
    }

    @Override
    public boolean applyEffectTick(LivingEntity entity, int amplifier) {
        DamageSource source = new DamageSource(entity.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(OraculoRegistry.BLEEDING_DAMAGE));
        entity.hurt(source, DAMAGE);
        return true;
    }
}
