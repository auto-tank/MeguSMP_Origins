package com.drigohhh.megusmporigins.registry.efeitos;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// Efeitos usados por mais de uma origem
public class EfeitosRegistry {
    public static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(BuiltInRegistries.MOB_EFFECT, MeguSMPOrigins.MODID);

    // Corta-Cura: enquanto durar, o alvo não recupera vida de nenhuma fonte (regeneração natural, poções, skills).
    // Usado pelo Sifão Rúbeo (Vampiro) e pela ametista do Velho Selo (Sculk Demon).
    public static final DeferredHolder<MobEffect, MobEffect> HEAL_CUT = EFFECTS.register(
            "heal_cut",
            () -> new MobEffect(MobEffectCategory.HARMFUL, 0x6B0000) {}
    );

    public static void register(IEventBus modBus) {
        EFFECTS.register(modBus);
        NeoForge.EVENT_BUS.addListener(EfeitosRegistry::onHeal);
    }

    private static void onHeal(LivingHealEvent event) {
        if (event.getEntity().hasEffect(HEAL_CUT)) {
            event.setCanceled(true);
        }
    }
}
