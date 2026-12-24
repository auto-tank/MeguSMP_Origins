package com.drigohhh.megusmporigins.abysswalker;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;

import java.util.Set;

// Voz de gato do Abysswalker: quando ele toma dano, no lugar do som de dano do jogador toca o de dano do gato, que já
// sorteia um dos sons de gato do vanilla a cada vez. O servidor toca o som de dano para os outros jogadores e o próprio
// cliente toca o que ele mesmo ouve; o evento roda dos dois lados, então este handler cobre os dois (o mesmo jeito do
// TricksterShadow de achar o som do jogador: tocado na posição exata dele). O som de Espinhos continua o normal.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class CatVoice {
    private static final Set<SoundEvent> PLAYER_HURT = Set.of(
            SoundEvents.PLAYER_HURT,
            SoundEvents.PLAYER_HURT_DROWN,
            SoundEvents.PLAYER_HURT_FREEZE,
            SoundEvents.PLAYER_HURT_ON_FIRE,
            SoundEvents.PLAYER_HURT_SWEET_BERRY_BUSH
    );
    private static final Holder<SoundEvent> CAT_HURT = BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.CAT_HURT);

    private CatVoice() {}

    @SubscribeEvent
    public static void onPlaySound(PlayLevelSoundEvent.AtPosition event) {
        if (event.getSound() == null || event.getSource() != SoundSource.PLAYERS
                || !PLAYER_HURT.contains(event.getSound().value())) {
            return;
        }
        for (Player player : event.getLevel().players()) {
            if (event.getPosition().distanceToSqr(player.position()) < 1.0E-4 && VoidKeyCrafting.isAbysswalker(player)) {
                event.setSound(CAT_HURT);
                return;
            }
        }
    }
}
