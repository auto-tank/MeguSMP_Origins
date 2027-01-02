package com.drigohhh.megusmporigins.mercenario.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.mercenario.Mercenary;
import com.drigohhh.megusmporigins.tecelao.TricksterShadow;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;

// Os próprios passos do Mercenário, que o cliente toca sozinho, também não tocam (os que os outros ouviriam o servidor
// já corta em Mercenary.onPlaySound)
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class MercenaryClient {
    private MercenaryClient() {}

    @SubscribeEvent
    public static void onPlaySound(PlayLevelSoundEvent.AtPosition event) {
        if (!event.getLevel().isClientSide() || event.getSource() != SoundSource.PLAYERS || event.getSound() == null) {
            return;
        }
        Player player = Minecraft.getInstance().player;
        if (player != null && TricksterShadow.isStepOf(event, player) && Mercenary.isMercenary(player)) {
            event.setCanceled(true);
        }
    }
}
