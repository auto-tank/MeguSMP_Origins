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

// Corrupção: o Anjo (ou o Pinóquio) perto de um Corrompido (ver Corrupted.corruptAngel). O nível vem da distância até o
// Corrompido mais perto: I de 10 a 16 blocos, II de 5 a 10, III a menos de 5. Os castigos são do próprio efeito, não
// efeitos vanilla, então passam por cima do Corpo Vazio e de qualquer imunidade a efeitos:
// - lentidão de 20%/30%/40%, -4/-6/-8 de dano de ataque e -70% na velocidade de quebrar blocos (em todos os níveis),
//   pelos modificadores abaixo (a curva do NeoForge, não a conta vanilla de multiplicar pelo nível);
// - a vinheta escura em pulsos em todos os níveis, e a Escuridão (a névoa preta fechando) em pulsos a cada 12s no II e
//   contínua, pulsando, no III, desenhadas na tela dele (CorruptedClient);
// - no II e no III, meio coração a cada 5s/3s, atravessando armadura, que não mata (para em 1 coração; Corrupted);
// - a regeneração natural para (Corrupted.onHeal).
// Leite e mel não tiram: só sair de perto (o efeito dura 10s depois de sair do raio, no nível I).
public class CorruptionEffect extends MobEffect {
    public static final int COLOR = 0x52246B;

    public CorruptionEffect() {
        super(MobEffectCategory.HARMFUL, COLOR);
        addAttributeModifier(Attributes.MOVEMENT_SPEED, id("slowness"), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL,
                amplifier -> -0.1 * (level(amplifier) + 2));
        addAttributeModifier(Attributes.ATTACK_DAMAGE, id("weakness"), AttributeModifier.Operation.ADD_VALUE,
                amplifier -> -2.0 * (level(amplifier) + 2));
        addAttributeModifier(Attributes.BLOCK_BREAK_SPEED, id("mining_fatigue"), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL,
                amplifier -> -0.7);
    }

    // O nível III é o máximo (um nível maior, por comando, fica igual a ele)
    private static int level(int amplifier) {
        return Math.clamp(amplifier, 0, 2);
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "effect.corruption." + name);
    }

    // Nada cura: nem leite, nem mel, nem totem
    @Override
    public void fillEffectCures(Set<EffectCure> cures, MobEffectInstance effectInstance) {}
}
