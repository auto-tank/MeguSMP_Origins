package com.drigohhh.megusmporigins.tecelao;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.tecelao.TecelaoRegistry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;

// Presença Escorregadia (passiva): os mobs enxergam o Tecelão de metade da distância de sempre, e agachado os passos
// dele não fazem barulho.
// A outra metade da passiva (agachar sem perder velocidade) é só JSON: o power soma 0,7 ao atributo vanilla
// player.sneaking_speed, levando-o ao máximo (1,0 = velocidade normal).
// Os passos: o vanilla só os cala agachado E no chão, e isso só funciona no cliente dele (o que ele mesmo ouve). Os que
// os outros ouvem são tocados pelo servidor, que no meio do movimento num chão plano o vê como fora do chão (o pacote de
// movimento não desce nada, então não há colisão por baixo) e toca o passo. No vanilla quase não se nota (agachado é
// devagar); andando agachado na velocidade normal, sim. Então o servidor cala os passos dele agachado.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class SlipperyPresence {
    // Multiplica a "visibilidade" que os mobs usam para achar alvos: o alcance de detecção cai na mesma proporção
    // (e se soma às reduções do vanilla, como agachar e a Invisibilidade da Sombra do Trapaceiro)
    public static final double MOB_VISIBILITY = 0.5;

    private SlipperyPresence() {}

    public static boolean has(Player player) {
        return player.getAttributeValue(TecelaoRegistry.SLIPPERY_PRESENCE) > 0;
    }

    // Roda em toda checagem de alvo de todo mob, então testa primeiro o que é mais barato
    @SubscribeEvent
    public static void onVisibility(LivingEvent.LivingVisibilityEvent event) {
        if (event.getEntity() instanceof Player player && event.getLookingEntity() instanceof Mob && has(player)) {
            event.modifyVisibility(MOB_VISIBILITY);
        }
    }

    // Agachado (e sem voar), os passos que o servidor tocaria para os outros jogadores não tocam
    @SubscribeEvent
    public static void onPlaySound(PlayLevelSoundEvent.AtPosition event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.getSource() != SoundSource.PLAYERS
                || event.getSound() == null) {
            return;
        }
        for (ServerPlayer player : level.players()) {
            if (player.isShiftKeyDown() && !player.getAbilities().flying && has(player)
                    && TricksterShadow.isStepOf(event, player)) {
                event.setCanceled(true);
                return;
            }
        }
    }
}
