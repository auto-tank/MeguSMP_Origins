package com.drigohhh.megusmporigins.fragmentado;

import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.fragmentado.FragmentadoRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import com.drigohhh.megusmporigins.util.WeaponSkills;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.List;

// Erasing me Erasing you: o clique direito com a Arayashiki desembainhada (ArayashikiItem.use). Cortes brancos em todo o
// redor, num raio de 10 blocos: cada ser atingido (menos os aliados dele, o time do FTB Teams, e os pets deles) leva 2
// corações de dano que atravessam a armadura (tipo megusmp_origins:erasing), com os encantamentos da Arayashiki (WeaponSkills), e recebe o Defragmentation. Se acertou alguém, o Fragmentado também recebe o Defragmentation (uma vez por uso, não importa
// quantos acertou), sem perder os buffs da espada. Cada uso soma 15 de Muga. Recarga de 15s desde o uso, salva com o
// jogador (o relógio da tecla 3).
public final class ErasingSlash {
    private static final double RADIUS = 10.0;
    private static final int COOLDOWN_TICKS = 15 * 20;
    private static final double MUGA_COST = 15.0;
    private static final float DAMAGE = 4.0f;

    private ErasingSlash() {}

    public static void use(ServerPlayer player) {
        if (!Arayashiki.isUnsheathed(player) || !Arayashiki.inBody(player)) {
            return;
        }
        if (SkillClocks.refuseIfCooling(player, player.getData(FragmentadoRegistry.ERASING_USED), COOLDOWN_TICKS,
                "Erasing me Erasing you")) {
            return;
        }
        ServerLevel level = player.serverLevel();
        player.setData(FragmentadoRegistry.ERASING_USED, level.getGameTime());

        List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(RADIUS),
                e -> e != player && e.isAlive() && !e.isSpectator() && !(e instanceof ArmorStand)
                        && !(e instanceof Player p && p.isCreative()) && !MediadorAllies.isAlly(player, e)
                        && e.distanceToSqr(player) <= RADIUS * RADIUS);
        ItemStack blade = player.getMainHandItem();
        DamageSource source = level.damageSources().source(FragmentadoRegistry.ERASING, player);
        for (LivingEntity target : targets) {
            if (target.hurt(source, WeaponSkills.damage(player, blade, target, DAMAGE))) {
                WeaponSkills.afterHit(player, blade, target, target.position().subtract(player.position()));
            }
            Defragmentation.apply(target, player, false);
            cutMark(level, target);
        }
        if (!targets.isEmpty()) {
            Defragmentation.apply(player, player, true);
        }
        Arayashiki.addMuga(player, MUGA_COST);
        slashes(level, player);
    }

    // Os cortes: arcos brancos em volta dele, do perto ao longe, com o som de várias lâminas cortando o ar
    private static void slashes(ServerLevel level, ServerPlayer player) {
        RandomSource random = player.getRandom();
        double y = player.getY() + player.getBbHeight() * 0.5;
        ParticleBatch batch = new ParticleBatch(level);
        for (int ring = 1; ring <= 4; ring++) {
            double radius = RADIUS * ring / 4.0;
            int points = 6 + ring * 4;
            double offset = random.nextDouble() * Mth.TWO_PI;
            for (int i = 0; i < points; i++) {
                double angle = offset + i * Mth.TWO_PI / points;
                double x = player.getX() + Math.cos(angle) * radius;
                double z = player.getZ() + Math.sin(angle) * radius;
                batch.add(ParticleTypes.SWEEP_ATTACK, x, y + (random.nextDouble() - 0.5), z, 1, 0.0, 0.0, 0.0, 0.0);
                batch.add(ParticleTypes.END_ROD, x, y, z, 1, 0.2, 0.3, 0.2, 0.02);
            }
        }
        batch.add(ParticleTypes.FLASH, player.getX(), y, player.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
        batch.send();
        for (int i = 0; i < 3; i++) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP,
                    SoundSource.PLAYERS, 1.2f, 0.6f + i * 0.35f);
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_CLUSTER_BREAK,
                SoundSource.PLAYERS, 1.5f, 0.5f);
    }

    // Em quem foi apagado: um corte e o brilho frio saindo dele
    private static void cutMark(ServerLevel level, LivingEntity target) {
        double y = target.getY() + target.getBbHeight() * 0.5;
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), y, target.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
        level.sendParticles(ParticleTypes.END_ROD, target.getX(), y, target.getZ(), 8, 0.3, 0.5, 0.3, 0.05);
        level.sendParticles(ParticleTypes.SOUL, target.getX(), y, target.getZ(), 4, 0.3, 0.4, 0.3, 0.02);
    }

    // O relógio da tecla 3: só a recarga
    public static void syncClock(ServerPlayer player) {
        long used = player.getData(FragmentadoRegistry.ERASING_USED);
        long cooldownEnd = used == 0L ? 0L : used + COOLDOWN_TICKS;
        SkillClocks.sync(player, SkillClock.ERASING, Arayashiki.isEvolved(player), 0L, 0, 0L, 0, cooldownEnd,
                COOLDOWN_TICKS);
    }
}
