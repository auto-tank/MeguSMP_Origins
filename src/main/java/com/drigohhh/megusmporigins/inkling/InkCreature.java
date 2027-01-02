package com.drigohhh.megusmporigins.inkling;

import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TraceableEntity;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

// A tinta viva dos Soldados de Tinta (InkSoldiers): os clones e os bichos. Nenhum deles causa dano; cada golpe deles dá um
// efeito ruim sorteado. Conta como do Inkling para as skills dos aliados (OwnableEntity) e passa pela parede dele.
public interface InkCreature extends OwnableEntity {
    int CURSE_TICKS = 5 * 20;
    List<Holder<MobEffect>> CURSES = List.of(MobEffects.BLINDNESS, MobEffects.MOVEMENT_SLOWDOWN, MobEffects.DARKNESS);

    // A área de tinta de onde saiu
    int zoneId();

    // O golpe dela (ou a bola de tinta que ela atirou)
    static void curse(LivingEntity target, @Nullable UUID ownerId, Entity from) {
        if (!(target.level() instanceof ServerLevel level)) {
            return;
        }
        ServerPlayer owner = ownerId == null ? null : level.getServer().getPlayerList().getPlayer(ownerId);
        Holder<MobEffect> curse = CURSES.get(level.random.nextInt(CURSES.size()));
        target.addEffect(new MobEffectInstance(curse, CURSE_TICKS, 0, false, true, true), owner);
        level.sendParticles(ParticleTypes.SQUID_INK, target.getX(), target.getY(0.6), target.getZ(), 8,
                target.getBbWidth() * 0.4, target.getBbHeight() * 0.25, target.getBbWidth() * 0.4, 0.03);
        level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.SLIME_ATTACK, SoundSource.PLAYERS,
                0.7f, 0.7f + level.random.nextFloat() * 0.3f);
    }

    // Vira uma poça
    static void splash(Entity entity) {
        if (entity.isRemoved() || !(entity.level() instanceof ServerLevel level)) {
            return;
        }
        level.sendParticles(ParticleTypes.SQUID_INK, entity.getX(), entity.getY(0.5), entity.getZ(), 18,
                entity.getBbWidth() * 0.4, entity.getBbHeight() * 0.3, entity.getBbWidth() * 0.4, 0.06);
        level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.SLIME_DEATH_SMALL,
                SoundSource.PLAYERS, 0.9f, 0.6f + level.random.nextFloat() * 0.3f);
        entity.discard();
    }

    // Quem bateu de verdade (o dono de um projétil)
    @Nullable
    static Entity attacker(@Nullable Entity entity) {
        return entity instanceof TraceableEntity traced && traced.getOwner() != null ? traced.getOwner() : entity;
    }
}
