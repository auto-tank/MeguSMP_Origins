package com.drigohhh.megusmporigins.monarca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.item.monarca.SpectralOrbItem;
import com.drigohhh.megusmporigins.registry.monarca.MonarcaRegistry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Captura da Posse do Absurdo: quem morre até 3s depois de ser atingido pela magia vira um Orbe Espectral
// com o nome dele, desde que seja um mob hostil capturável e que o golpe final seja de quem conjurou a magia
// ou de um espectro dele.
// Só esse jogador consegue pegar o orbe do chão.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Possession {
    private static final int CAPTURE_WINDOW_TICKS = 3 * 20;

    private record Mark(UUID caster, long closesAt) {}

    // Alvo atingido → quem conjurou e o gameTime em que a janela de captura fecha (só no servidor)
    private static final Map<UUID, Mark> MARKED = new HashMap<>();

    private Possession() {}

    // Chamado antes do dano da magia, para que a morte pelo próprio golpe já conte
    public static void mark(LivingEntity target, Player caster) {
        long now = target.level().getGameTime();
        MARKED.values().removeIf(mark -> mark.closesAt() < now);
        MARKED.put(target.getUUID(), new Mark(caster.getUUID(), now + CAPTURE_WINDOW_TICKS));
    }

    // Só mobs hostis. Ficam de fora chefes (tag megusmp_origins:uncapturable), espectros e mobs com IA de "cérebro"
    // (piglin, hoglin, warden, breeze...), porque o cérebro escolhe alvos sozinho e o espectro atacaria o dono.
    public static boolean isCapturable(Mob mob) {
        return mob instanceof Enemy
                && !mob.getType().is(MonarcaRegistry.UNCAPTURABLE)
                && !Spectres.isSpectre(mob)
                && mob.getBrain().getMemories().isEmpty();
    }

    // Conta como kill do conjurador: a própria magia, um golpe ou flecha dele, ou qualquer ataque de um espectro dele
    // (inclusive flechas de esqueletos e explosões de creepers espectrais). Outros jogadores, mobs ou queda não contam.
    private static boolean isCasterKill(@Nullable Entity killer, UUID caster) {
        if (killer == null) {
            return false;
        }
        if (killer.getUUID().equals(caster)) {
            return true;
        }
        ServerPlayer owner = Spectres.ownerOf(killer);
        return owner != null && owner.getUUID().equals(caster);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity entity = event.getEntity();
        if (!(entity.level() instanceof ServerLevel level)) {
            return;
        }
        Mark mark = MARKED.remove(entity.getUUID());
        if (mark == null || level.getGameTime() > mark.closesAt() || !(entity instanceof Mob mob) || !isCapturable(mob)) {
            return;
        }
        if (!isCasterKill(event.getSource().getEntity(), mark.caster())) {
            return;
        }

        ItemStack orb = SpectralOrbItem.capture(mob);
        if (orb.isEmpty()) {
            return;
        }
        ItemEntity drop = new ItemEntity(level, mob.getX(), mob.getY() + mob.getBbHeight() / 2, mob.getZ(), orb);
        drop.setDefaultPickUpDelay();
        // Recurso do próprio ItemEntity do vanilla: só o jogador com esse UUID consegue pegar o item. Ao entrar no mundo
        // ele vira um SpectralOrbEntity, que mantém essa regra e não deixa nenhum mob pegar
        drop.setTarget(mark.caster());
        level.addFreshEntity(drop);

        level.sendParticles(ParticleTypes.SCULK_SOUL, mob.getX(), mob.getY() + mob.getBbHeight() / 2, mob.getZ(),
                25, mob.getBbWidth() / 2, mob.getBbHeight() / 2, mob.getBbWidth() / 2, 0.05);
        level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.2f, 0.6f);
    }
}
