package com.drigohhh.megusmporigins.minhoca;

import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.skillclock.Cooldowns;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.Fling;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;

// O agarrão da forma Infernal (o Instinto dela, nível 25): agarra quem está na mira a até 4 blocos e o segura na frente
// dele por até 2s; apertar de novo (ou o tempo acabar) arremessa o alvo para onde ele olha, a uns 14 blocos, com 3
// corações de dano. Recarga de 20s, a partir do arremesso.
// O alvo é puxado pela velocidade, e não teleportado: com o servidor atrasado, um jogador agarrado desliza em vez de
// ficar piscando. Aliados e quem é grande demais (chefes, a partir de 200 de vida ou 2,5 blocos de largura) não dá para
// agarrar.
public final class WormGrab {
    private static final double REACH = 4.0;
    private static final int HOLD_TICKS = 40;
    private static final double THROW_DISTANCE = 14.0;
    private static final float THROW_DAMAGE = 6.0f;
    private static final int COOLDOWN_TICKS = 20 * 20;
    private static final float TOO_BIG_HEALTH = 200.0f;
    private static final float TOO_WIDE = 2.5f;
    // Longe assim (um teleporte), ele escapou
    private static final double LOST_DISTANCE = 10.0;

    static final Cooldowns COOLDOWN = new Cooldowns();

    private record Grip(UUID target, long until) {}

    private static final Map<UUID, Grip> GRIPS = PlayerMemory.untilLogout();

    private WormGrab() {}

    static void press(ServerPlayer player, int stage) {
        if (stage < 5) {
            WormInstinct.refuseLevel(player, 5);
            return;
        }
        Grip grip = GRIPS.get(player.getUUID());
        if (grip != null) {
            throwTarget(player, grip);
            return;
        }
        long left = COOLDOWN.remaining(player);
        if (left > 0) {
            player.displayClientMessage(Component.translatable("message.megusmp_origins.worm.grab_cooldown", (left + 19) / 20)
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        LivingEntity target = aimed(player);
        if (target == null) {
            player.displayClientMessage(Component.translatable("message.megusmp_origins.worm.grab_nobody")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (target.getMaxHealth() >= TOO_BIG_HEALTH || target.getBbWidth() >= TOO_WIDE) {
            player.displayClientMessage(Component.translatable("message.megusmp_origins.worm.grab_big")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        target.stopRiding();
        GRIPS.put(player.getUUID(), new Grip(target.getUUID(), player.level().getGameTime() + HOLD_TICKS));
        player.serverLevel().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.WARDEN_ATTACK_IMPACT,
                SoundSource.PLAYERS, 0.8f, 1.3f);
    }

    @Nullable
    private static LivingEntity aimed(ServerPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0f).scale(REACH);
        AABB area = player.getBoundingBox().expandTowards(look).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, eye.add(look), area,
                entity -> entity instanceof LivingEntity living && MediadorAllies.isHarmableFoe(player, living), REACH * REACH);
        return hit != null && hit.getEntity() instanceof LivingEntity living && player.hasLineOfSight(living) ? living : null;
    }

    static void tick(ServerPlayer player, long now) {
        Grip grip = GRIPS.get(player.getUUID());
        if (grip == null) {
            return;
        }
        LivingEntity target = target(player, grip);
        if (target == null) {
            release(player);
            return;
        }
        if (now >= grip.until()) {
            throwTarget(player, grip);
            return;
        }
        Vec3 look = player.getViewVector(1.0f);
        Vec3 hold = player.getEyePosition().add(look.scale(1.4 + target.getBbWidth() / 2)).subtract(0, target.getBbHeight() * 0.6, 0);
        Vec3 pull = hold.subtract(target.position()).scale(0.45);
        target.setDeltaMovement(pull.length() > 1.2 ? pull.normalize().scale(1.2) : pull);
        target.resetFallDistance();
        target.hurtMarked = true;
    }

    @Nullable
    private static LivingEntity target(ServerPlayer player, Grip grip) {
        Entity entity = player.serverLevel().getEntity(grip.target());
        return entity instanceof LivingEntity living && living.isAlive() && MediadorAllies.isHarmableFoe(player, living)
                && living.distanceToSqr(player) <= LOST_DISTANCE * LOST_DISTANCE ? living : null;
    }

    private static void throwTarget(ServerPlayer player, Grip grip) {
        LivingEntity target = target(player, grip);
        release(player);
        if (target == null) {
            return;
        }
        target.hurt(player.damageSources().playerAttack(player), THROW_DAMAGE);
        Fling.launch(target, Fling.velocity(target, player.getLookAngle(), THROW_DISTANCE, true));
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.RAVAGER_ATTACK,
                SoundSource.PLAYERS, 1.0f, 0.8f);
        player.serverLevel().sendParticles(ParticleTypes.FLAME, target.getX(), target.getY() + 0.6, target.getZ(), 30,
                0.3, 0.4, 0.3, 0.08);
    }

    static void release(ServerPlayer player) {
        if (GRIPS.remove(player.getUUID()) != null) {
            COOLDOWN.start(player, COOLDOWN_TICKS);
        }
    }

    // O relógio: os 2s segurando e depois a recarga
    public static void syncClock(ServerPlayer player) {
        Grip grip = GRIPS.get(player.getUUID());
        SkillClocks.sync(player, SkillClock.WORM_GRAB, CosmicWorm.isForm(player, WormForm.INFERNAL),
                grip == null ? 0L : grip.until(), HOLD_TICKS, 0L, 0, COOLDOWN.end(player), COOLDOWN_TICKS);
    }
}
