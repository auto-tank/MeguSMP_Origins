package com.drigohhh.drismp.registry.inacabado;

import com.drigohhh.drismp.DriSMP;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.EffectCure;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.Set;

public class InacabadoRegistry {
    public static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(BuiltInRegistries.MOB_EFFECT, DriSMP.MODID);

    // Fora do Rascunho: marca quem está fora (os powers prevent_entity_render do NeoOrigins escondem quem tem o
    // efeito) e dá +60% de velocidade. Só o OutOfDraft tira: leite e totem não curam.
    public static final DeferredHolder<MobEffect, MobEffect> OUT_OF_DRAFT = EFFECTS.register(
            "out_of_draft",
            () -> new MobEffect(MobEffectCategory.NEUTRAL, 0xBFBFBF) {
                @Override
                public void fillEffectCures(Set<EffectCure> cures, MobEffectInstance effectInstance) {
                }
            }.addAttributeModifier(Attributes.MOVEMENT_SPEED,
                    ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "effect.out_of_draft"),
                    0.6, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL)
    );

    public static void register(IEventBus modBus) {
        EFFECTS.register(modBus);
    }
}
