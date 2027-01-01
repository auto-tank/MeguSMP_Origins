package com.drigohhh.megusmporigins.compat;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;

import java.util.Optional;

// O Iron's Spellbooks (sem depender do mod). As esquivas dele, os efeitos Evasão e Manto Abissal (Evasion e Abyssal
// Shroud), cancelam o golpe no LivingIncomingDamageEvent com prioridade NORMAL e teleportam quem esquivou. Os nossos
// handlers que reagem a um golpe antes disso (prioridade HIGH ou HIGHEST: quebrar uma conjuração, tirar do espírito do
// Phantom Fantasia) perguntam aqui antes, e deixam o golpe esquivado para o Iron's.
// A regra é a do Iron's (EvasionEffect.doEffect e AbyssalShroudEffect.doEffect, 3.16.4): no servidor, com um dos
// efeitos, todo dano esquiva, menos o de queda, o que ignora invencibilidade (void, /kill) e o da tag
// irons_spellbooks:bypass_evasion.
public final class IronsSpellbooksCompat {
    private static final ResourceLocation EVASION = ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "evasion");
    private static final ResourceLocation ABYSSAL_SHROUD =
            ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "abyssal_shroud");
    private static final TagKey<DamageType> BYPASS_EVASION = TagKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "bypass_evasion"));

    private IronsSpellbooksCompat() {}

    // Se o Iron's vai esquivar este golpe (sem o mod, nunca)
    public static boolean wouldEvade(LivingEntity entity, DamageSource source) {
        if (entity.level().isClientSide || source.is(DamageTypeTags.IS_FALL)
                || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || source.is(BYPASS_EVASION)) {
            return false;
        }
        return has(entity, EVASION) || has(entity, ABYSSAL_SHROUD);
    }

    private static boolean has(LivingEntity entity, ResourceLocation effect) {
        Optional<Holder.Reference<MobEffect>> holder = BuiltInRegistries.MOB_EFFECT.getHolder(effect);
        return holder.isPresent() && entity.hasEffect(holder.get());
    }
}
