package com.drigohhh.megusmporigins.corrompido;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.common.EffectCure;

import java.util.Set;

// Corrupção: o Anjo (ou o Pinóquio) perto de um Corrompido (ver Corrupted.corruptAngels). Os castigos são do próprio efeito, não
// efeitos vanilla, então passam por cima do Corpo Vazio e de qualquer imunidade a efeitos:
// - Lentidão I, Fraqueza I e Fadiga de Mineração I (os mesmos números dos vanilla), pelos modificadores abaixo;
// - a Escuridão em pulsos é desenhada na tela dele (CorruptedClient);
// - a regeneração natural para (Corrupted.onHeal).
// Leite e mel não tiram: só sair de perto (o efeito dura 10s depois de sair do raio).
public class CorruptionEffect extends MobEffect {
    public static final int COLOR = 0x52246B;

    public CorruptionEffect() {
        super(MobEffectCategory.HARMFUL, COLOR);
        addAttributeModifier(Attributes.MOVEMENT_SPEED, id("slowness"), -0.15,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        addAttributeModifier(Attributes.ATTACK_DAMAGE, id("weakness"), -4.0, AttributeModifier.Operation.ADD_VALUE);
        addAttributeModifier(Attributes.BLOCK_BREAK_SPEED, id("mining_fatigue"), -0.7,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "effect.corruption." + name);
    }

    // Nada cura: nem leite, nem mel, nem totem
    @Override
    public void fillEffectCures(Set<EffectCure> cures, MobEffectInstance effectInstance) {}
}
