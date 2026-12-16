package com.drigohhh.megusmporigins.sculkdemon;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.CriticalHitEvent;

// Olhos atrofiados (parte da Audição Aguçada): o Sculk Demon fica com a Cegueira vanilla escondida, para os shaders
// (Iris) também desenharem a cegueira. O NeoOrigins reaplica 3s dela a cada 1s em vez de usar duração infinita:
// o BCLib (Better End/Nether) recalcula a névoa pela duração restante e, com -1 (infinita), a névoa some.
// Ela não deve tirar o crítico: quando a Cegueira é o único motivo de o golpe não ser crítico, ele volta a ser.
// A corrida, que a Cegueira também bloqueia, é devolvida no cliente (client/AtrophiedEyesClient).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class AtrophiedEyes {
    private static final float VANILLA_CRIT_MULTIPLIER = 1.5f;

    private AtrophiedEyes() {}

    // Roda no cliente e no servidor, como o próprio cálculo do crítico, para os dois concordarem
    @SubscribeEvent
    public static void onCriticalHit(CriticalHitEvent event) {
        Player player = event.getEntity();
        if (event.isCriticalHit() || !player.hasEffect(MobEffects.BLINDNESS) || !KeenHearing.hasKeenHearing(player)) {
            return;
        }
        if (wouldCritIgnoringBlindness(player, event)) {
            event.setCriticalHit(true);
            event.setDamageMultiplier(VANILLA_CRIT_MULTIPLIER);
        }
    }

    // Mesmas condições do Player.attack vanilla, sem a da Cegueira. O NeoForge só zera a força do golpe
    // no fim do attack(), então ela ainda é a do golpe atual aqui.
    private static boolean wouldCritIgnoringBlindness(Player player, CriticalHitEvent event) {
        return player.getAttackStrengthScale(0.5f) > 0.9f
                && player.fallDistance > 0.0f
                && !player.onGround()
                && !player.onClimbable()
                && !player.isInWater()
                && !player.isPassenger()
                && event.getTarget() instanceof LivingEntity
                && !player.isSprinting();
    }
}
