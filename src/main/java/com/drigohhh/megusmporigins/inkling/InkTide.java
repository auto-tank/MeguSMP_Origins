package com.drigohhh.megusmporigins.inkling;

import com.drigohhh.megusmporigins.entity.inkling.InkWaveEntity;
import com.drigohhh.megusmporigins.registry.inkling.InklingRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

// Tsunami de Tinta (a 2ª opção do menu): com ele em cima da tinta, uma onda sai dele para onde ele olha (InkWaveEntity, que
// cuida do caminho e de quem ela encontra). Cada inimigo atingido, uma vez só: pouco dano, um empurrão e, por
// EFFECT_TICKS (2min), Cegueira forte e Lentidão. Os aliados não sentem nada.
public final class InkTide {
    public static final int COOLDOWN_TICKS = 90 * 20;
    private static final float DAMAGE = 3.0f;
    private static final int EFFECT_TICKS = 2 * 60 * 20;
    private static final int BLINDNESS = 4;
    private static final int SLOWNESS = 1;
    private static final double PUSH = 0.9;

    private InkTide() {}

    static long remaining(ServerPlayer owner) {
        return Math.max(0L, owner.getData(InklingRegistry.TSUNAMI_COOLDOWN_END) - owner.level().getGameTime());
    }

    static void cast(ServerPlayer owner) {
        ServerLevel level = owner.serverLevel();
        InkWaveEntity wave = InkWaveEntity.create(owner);
        level.addFreshEntity(wave);
        owner.setData(InklingRegistry.TSUNAMI_COOLDOWN_END, level.getGameTime() + COOLDOWN_TICKS);
        level.sendParticles(ParticleTypes.SQUID_INK, owner.getX(), owner.getY() + 0.5, owner.getZ(), 80, 3.0, 0.4, 3.0, 0.1);
        level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.SQUID_SQUIRT, SoundSource.PLAYERS, 3.0f, 0.4f);
        level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.PLAYER_SPLASH_HIGH_SPEED,
                SoundSource.PLAYERS, 3.0f, 0.5f);
    }

    public static void hit(InkWaveEntity wave, LivingEntity target, ServerPlayer owner, Vec3 direction) {
        target.hurt(new DamageSource(target.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(InklingRegistry.TSUNAMI_DAMAGE), wave, owner), DAMAGE);
        target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, EFFECT_TICKS, BLINDNESS, false, true, true), owner);
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, EFFECT_TICKS, SLOWNESS, false, true, true), owner);
        target.setDeltaMovement(direction.x * PUSH, 0.35, direction.z * PUSH);
        target.hurtMarked = true;
        if (target.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.SQUID_INK, target.getX(), target.getY(0.5), target.getZ(), 20,
                    0.4, 0.5, 0.4, 0.06);
        }
    }

    public static void syncClock(ServerPlayer player) {
        SkillClocks.sync(player, SkillClock.INK_TSUNAMI, Inkling.isInkling(player), 0L, 0, 0L, 0,
                player.getData(InklingRegistry.TSUNAMI_COOLDOWN_END), COOLDOWN_TICKS);
    }
}
