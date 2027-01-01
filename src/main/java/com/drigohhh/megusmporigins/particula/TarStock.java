package com.drigohhh.megusmporigins.particula;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.particula.ParticulaRegistry;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

// Estoque de Piche (passiva da Partícula de Deus): a barra de piche, de 0 a 100%, embaixo da mira (TarClient).
// Matar um mob hostil dá 5% (20 mobs enchem a barra) e matar um jogador dá 10%; o piche sai do corpo e vai até ele,
// como um rastro de Wither. A barra zera ao morrer. Quem gasta é o Emissário do Piche (TarCoat e TarDomain).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class TarStock {
    public static final double MAX = 100.0;
    private static final double PER_MOB = 5.0;
    private static final double PER_PLAYER = 10.0;
    private static final int TRAIL_POINTS = 12;

    private TarStock() {}

    // Vale nos dois lados: os atributos são sincronizados
    public static boolean isParticula(Player player) {
        return player.getAttributeValue(ParticulaRegistry.PARTICULA) > 0;
    }

    public static double tar(Player player) {
        return player.getAttributeBaseValue(ParticulaRegistry.TAR);
    }

    public static void set(ServerPlayer player, double value) {
        AttributeInstance instance = player.getAttribute(ParticulaRegistry.TAR);
        if (instance != null) {
            instance.setBaseValue(Math.clamp(value, 0.0, MAX));
        }
    }

    // Gasta a quantidade, se tiver; se não tiver, nada muda
    public static boolean spend(ServerPlayer player, double amount) {
        if (tar(player) < amount) {
            return false;
        }
        set(player, tar(player) - amount);
        return true;
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (!(event.getSource().getEntity() instanceof ServerPlayer killer) || killer == victim || !isParticula(killer)) {
            return;
        }
        double gain;
        if (victim instanceof Player) {
            gain = PER_PLAYER;
        } else if (victim instanceof Enemy || victim.getType().getCategory() == MobCategory.MONSTER) {
            gain = PER_MOB;
        } else {
            return;
        }
        set(killer, tar(killer) + gain);
        trail((ServerLevel) killer.level(), victim, killer);
    }

    // O piche saindo do corpo até quem matou
    private static void trail(ServerLevel level, LivingEntity from, ServerPlayer to) {
        Vec3 start = from.position().add(0, from.getBbHeight() / 2, 0);
        Vec3 end = to.position().add(0, to.getBbHeight() / 2, 0);
        ParticleBatch batch = new ParticleBatch(level);
        for (int i = 0; i <= TRAIL_POINTS; i++) {
            Vec3 point = start.lerp(end, (double) i / TRAIL_POINTS);
            batch.add(ParticleTypes.SQUID_INK, point.x, point.y, point.z, 1, 0.05, 0.05, 0.05, 0.0);
        }
        batch.add(ParticleTypes.LARGE_SMOKE, start.x, start.y, start.z, 6,
                from.getBbWidth() / 2, from.getBbHeight() / 3, from.getBbWidth() / 2, 0.01);
        batch.send();
    }

    // O valor base dos atributos passa para o jogador que renasce: a barra zera na morte (por enquanto; uma passiva
    // futura vai mantê-la)
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (event.isWasDeath() && event.getEntity() instanceof ServerPlayer player) {
            set(player, 0.0);
        }
    }
}
