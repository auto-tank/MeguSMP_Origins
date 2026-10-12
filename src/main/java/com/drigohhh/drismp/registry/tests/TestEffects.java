package com.drigohhh.drismp.registry.tests;

import com.drigohhh.drismp.DriSMP;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public class TestEffects {
    public static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(BuiltInRegistries.MOB_EFFECT, DriSMP.MODID);

    // Corta-Cura: enquanto durar, o alvo não recupera vida de nenhuma fonte (regeneração natural, poções, skills)
    public static final DeferredHolder<MobEffect, MobEffect> HEAL_CUT = EFFECTS.register(
            "test_heal_cut",
            () -> new MobEffect(MobEffectCategory.HARMFUL, 0x6B0000) {}
    );

    public static void register(IEventBus modBus) {
        EFFECTS.register(modBus);
        NeoForge.EVENT_BUS.addListener(TestEffects::onHeal);
    }

    private static void onHeal(LivingHealEvent event) {
        if (event.getEntity().hasEffect(HEAL_CUT)) {
            event.setCanceled(true);
        }
    }
}
