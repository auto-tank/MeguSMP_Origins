package com.drigohhh.megusmporigins.fragmentado;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.common.EffectCure;

import java.util.Set;

// Defragmentation: o que o Erasing me Erasing you apaga de quem atinge, por 60s: 2 corações de vida máxima e 4 de
// armadura (pelos modificadores abaixo). Os efeitos bons que ele tinha são guardados e voltam no fim, e por 10s as
// habilidades ativas das origens não saem (ver Defragmentation). Leite e mel não tiram.
public class DefragmentationEffect extends MobEffect {
    public static final int COLOR = 0xC8E6FF;

    public DefragmentationEffect() {
        super(MobEffectCategory.HARMFUL, COLOR);
        addAttributeModifier(Attributes.MAX_HEALTH, id("max_health"), -4.0, AttributeModifier.Operation.ADD_VALUE);
        addAttributeModifier(Attributes.ARMOR, id("armor"), -4.0, AttributeModifier.Operation.ADD_VALUE);
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "effect.defragmentation." + name);
    }

    @Override
    public void fillEffectCures(Set<EffectCure> cures, MobEffectInstance effectInstance) {}
}
