package com.drigohhh.drismp.monarca;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.item.monarca.SpectralOrbItem;
import com.drigohhh.drismp.registry.monarca.MonarcaRegistry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Captura da Posse do Absurdo: quem morre até 3s depois de ser atingido pela magia vira um Orbe Espectral
// com o nome dele, desde que seja um mob hostil capturável.
@EventBusSubscriber(modid = DriSMP.MODID)
public final class Possession {
    private static final int CAPTURE_WINDOW_TICKS = 3 * 20;

    // Alvo atingido → gameTime em que a janela de captura fecha (só no servidor)
    private static final Map<UUID, Long> MARKED = new HashMap<>();

    private Possession() {}

    // Chamado antes do dano da magia, para que a morte pelo próprio golpe já conte
    public static void mark(LivingEntity target) {
        long now = target.level().getGameTime();
        MARKED.values().removeIf(closesAt -> closesAt < now);
        MARKED.put(target.getUUID(), now + CAPTURE_WINDOW_TICKS);
    }

    // Só mobs hostis. Ficam de fora chefes (tag drismp:uncapturable), espectros e mobs com IA de "cérebro"
    // (piglin, hoglin, warden, breeze...), porque o cérebro escolhe alvos sozinho e o espectro atacaria o dono.
    public static boolean isCapturable(Mob mob) {
        return mob instanceof Enemy
                && !mob.getType().is(MonarcaRegistry.UNCAPTURABLE)
                && !Spectres.isSpectre(mob)
                && mob.getBrain().getMemories().isEmpty();
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel level)) {
            return;
        }
        Long closesAt = MARKED.remove(entity.getUUID());
        if (closesAt == null || level.getGameTime() > closesAt || !(entity instanceof Mob mob) || !isCapturable(mob)) {
            return;
        }

        ItemStack orb = SpectralOrbItem.capture(mob);
        if (orb.isEmpty()) {
            return;
        }
        ItemEntity drop = new ItemEntity(level, mob.getX(), mob.getY() + mob.getBbHeight() / 2, mob.getZ(), orb);
        drop.setDefaultPickUpDelay();
        level.addFreshEntity(drop);

        level.sendParticles(ParticleTypes.SCULK_SOUL, mob.getX(), mob.getY() + mob.getBbHeight() / 2, mob.getZ(),
                25, mob.getBbWidth() / 2, mob.getBbHeight() / 2, mob.getBbWidth() / 2, 0.05);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.2f, 0.6f);
    }
}
