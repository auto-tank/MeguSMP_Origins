package com.drigohhh.megusmporigins.fragmentado;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.compat.PlayerReviveCompat;
import com.drigohhh.megusmporigins.entity.fragmentado.FragmentedRemainsEntity;
import com.drigohhh.megusmporigins.item.fragmentado.ArayashikiItem;
import com.drigohhh.megusmporigins.pinoquio.ClockworkBody;
import com.drigohhh.megusmporigins.registry.fragmentado.FragmentadoRegistry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingUseTotemEvent;

// Quem morre por um golpe da Arayashiki desembainhada é fragmentado:
// - o Totem da Imortalidade não o salva, e ele não fica caído esperando o PlayerRevive: morre de vez, com a mensagem de
//   fragmentado. As passivas das origens que seguram a morte continuam valendo (o Pinóquio petrifica, o golpe salvo dos
//   Anjos acontece antes); e quem tem a forma espectral (Fragmentado, Phantom Fantasia) segue as regras do espírito;
// - o corpo se despedaça: num jogador, a cabeça, o tronco, os braços e as pernas (com a skin dele) racham com um brilho
//   branco-azulado, voam para longe girando e se desfazem em luz e almas (FragmentedRemainsEntity); num mob, estilhaços
//   de luz e almas explodem do corpo. Com um estalo de vidro e um eco grave.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Fragmentation {
    private Fragmentation() {}

    // O golpe veio da Arayashiki desembainhada (e não é a própria morte de fragmentado, refeita abaixo)
    private static boolean isBladeStrike(DamageSource source) {
        if (source.is(FragmentadoRegistry.FRAGMENTED) || !(source.getEntity() instanceof ServerPlayer attacker)
                || !Arayashiki.isUnsheathed(attacker)) {
            return false;
        }
        ItemStack weapon = source.getWeaponItem();
        return weapon != null && weapon.getItem() instanceof ArayashikiItem;
    }

    @SubscribeEvent
    public static void onTotem(LivingUseTotemEvent event) {
        if (isBladeStrike(event.getSource())) {
            event.setCanceled(true);
        }
    }

    // HIGHEST, registrado antes do PlayerRevive (também HIGHEST): a morte de um jogador é refeita como a de fragmentado,
    // de vez
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onPlayerDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer victim) || !isBladeStrike(event.getSource())
                || ClockworkBody.isClockwork(victim) || SpectralForm.isFantasma(victim)) {
            return;
        }
        ServerPlayer killer = (ServerPlayer) event.getSource().getEntity();
        event.setCanceled(true);
        shatter(victim);
        DamageSource fragmented = new DamageSource(victim.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(FragmentadoRegistry.FRAGMENTED), killer);
        PlayerReviveCompat.killNow(victim, fragmented);
    }

    // Os mobs: só o efeito (a morte é a normal)
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onMobDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (!(victim instanceof ServerPlayer) && !(victim instanceof ArmorStand) && isBladeStrike(event.getSource())) {
            shatter(victim);
        }
    }

    private static void shatter(LivingEntity victim) {
        ServerLevel level = (ServerLevel) victim.level();
        double y = victim.getY() + victim.getBbHeight() * 0.5;
        if (victim instanceof ServerPlayer player) {
            level.addFreshEntity(FragmentedRemainsEntity.of(player));
        } else {
            double spread = Math.max(0.3, victim.getBbWidth() * 0.5);
            level.sendParticles(ParticleTypes.END_ROD, victim.getX(), y, victim.getZ(), 40, spread, victim.getBbHeight() * 0.4,
                    spread, 0.12);
            level.sendParticles(ParticleTypes.SOUL, victim.getX(), y, victim.getZ(), 20, spread, victim.getBbHeight() * 0.4,
                    spread, 0.05);
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, victim.getX(), y, victim.getZ(), 25, spread,
                    victim.getBbHeight() * 0.4, spread, 0.2);
            level.sendParticles(ParticleTypes.FLASH, victim.getX(), y, victim.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
        }
        level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS,
                1.5f, 0.6f);
        level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.AMETHYST_CLUSTER_BREAK,
                SoundSource.PLAYERS, 1.2f, 0.7f);
        level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.BEACON_DEACTIVATE,
                SoundSource.PLAYERS, 1.5f, 0.5f);
    }
}
