package com.drigohhh.megusmporigins.monarca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

import java.util.Map;
import java.util.UUID;

// Arauto das Almas (passiva do Monarca Espectral): cada golpe que uma besta invocada pela Utopia Assombrada acerta
// cura o dono em 1 de vida (meio coração). Vale qualquer golpe que tire vida ou corações de absorção do alvo:
// mordida, flecha de esqueleto, explosão de creeper (1 por alvo atingido) etc.
// O poder megusmp_origins:monarca/arauto_das_almas no NeoOrigins só exibe a passiva; só o Monarca invoca bestas pela Utopia.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class SoulHerald {
    private static final float HEAL_PER_HIT = 1.0f;

    // --- Efeito de cura (som + partículas) ---
    // Vários espectros acertando juntos curam várias vezes no mesmo tick; o som toca no máximo uma vez nesse intervalo
    private static final int SOUND_INTERVAL_TICKS = 4;
    private static final Map<UUID, Long> LAST_SOUND = PlayerMemory.untilServerStops();
    // Sino do bloco de nota subindo a cada cura seguida; depois de COMBO_RESET_TICKS sem curar, volta à primeira nota.
    // Notas no padrão do bloco de nota (0 a 24, tom = 2^((nota − 12) / 12)), em escala pentatônica para soar agradável.
    private static final int[] COMBO_NOTES = {6, 8, 10, 13, 15, 18, 20, 22, 24};
    private static final int COMBO_RESET_TICKS = 30;
    private static final Map<UUID, Integer> COMBO_STEP = PlayerMemory.untilServerStops();

    private SoulHerald() {}

    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        Entity beast = event.getSource().getEntity();
        ServerPlayer owner = Spectres.beastOwnerOf(beast);
        if (owner == null || !owner.isAlive()) {
            return;
        }
        if (event.getNewDamage() > 0 || event.getReduction(DamageContainer.Reduction.ABSORPTION) > 0) {
            owner.heal(HEAL_PER_HIT);
            playHealEffect(owner, beast);
        }
    }

    // Alerta de cura: um rastro de almas saindo da besta até o dono, um coração subindo do dono
    // e um sino que só o dono escuta
    private static void playHealEffect(ServerPlayer owner, Entity beast) {
        ServerLevel level = owner.serverLevel();
        Vec3 to = owner.position().add(0, owner.getBbHeight() * 0.6, 0);
        ParticleBatch batch = new ParticleBatch(level);
        if (beast.level() == level) {
            Vec3 from = beast.position().add(0, beast.getBbHeight() * 0.6, 0);
            int steps = Math.min(12, Math.max(3, (int) (from.distanceTo(to) * 1.5)));
            for (int i = 0; i <= steps; i++) {
                Vec3 point = from.lerp(to, (double) i / steps);
                batch.add(ParticleTypes.SOUL, point.x, point.y, point.z, 1, 0.03, 0.03, 0.03, 0);
            }
        }
        batch.add(ParticleTypes.HEART, owner.getX(), owner.getY() + owner.getBbHeight() + 0.3, owner.getZ(),
                1, 0.2, 0.05, 0.2, 0);
        batch.send();

        long now = level.getGameTime();
        Long last = LAST_SOUND.get(owner.getUUID());
        if (last == null || now - last >= SOUND_INTERVAL_TICKS) {
            int step = last == null || now - last > COMBO_RESET_TICKS
                    ? 0
                    : Math.min(COMBO_STEP.getOrDefault(owner.getUUID(), 0) + 1, COMBO_NOTES.length - 1);
            COMBO_STEP.put(owner.getUUID(), step);
            LAST_SOUND.put(owner.getUUID(), now);
            float pitch = (float) Math.pow(2, (COMBO_NOTES[step] - 12) / 12.0);
            owner.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 0.9f, pitch);
        }
    }
}
