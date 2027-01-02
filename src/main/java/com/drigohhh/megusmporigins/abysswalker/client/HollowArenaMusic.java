package com.drigohhh.megusmporigins.abysswalker.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.abysswalker.HollowArena;
import com.drigohhh.megusmporigins.pinoquio.client.PlayerLoopSound;
import com.drigohhh.megusmporigins.registry.abysswalker.AbysswalkerRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.SelectMusicEvent;

import java.util.Map;
import java.util.WeakHashMap;

// A música da arena do Hollow Break: toca em loop para cada jogador enquanto ele estiver numa arena (HollowArena), do
// começo ao fim da skill. Quando a arena acaba, quem morre ou sai dela volta para casa, e a música para na hora. Cada
// cliente toca a sua: ninguém precisa de pacote novo, a posição já diz se ele está lá.
// No volume Geral, como a ambiência dos backrooms: toca mesmo com Música e Ambiente zerados. O volume de 25% fica no
// sounds.json. Enquanto ela toca, a música do jogo fica parada.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class HollowArenaMusic {
    private static final Map<Player, PlayerLoopSound> PLAYING = new WeakHashMap<>();

    private HollowArenaMusic() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        PlayerLoopSound.update(PLAYING, AbysswalkerRegistry.HOLLOW_BREAK_MUSIC, SoundSource.MASTER,
                HollowArenaMusic::hearsMusic, 1.0f);
    }

    // Só o próprio jogador: a música de cada um que está lá tocaria de novo, por cima
    private static boolean hearsMusic(Player player) {
        return player == Minecraft.getInstance().player && HollowArena.isIn(player);
    }

    // A música do jogo (e a de outros mods) não toca por cima: fica parada enquanto ele está na arena. Ao sair, o jogo
    // escolhe a próxima na hora, como o NeoForge faz quando a música volta. LOWEST: depois de quem troca a música
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onSelectMusic(SelectMusicEvent event) {
        Player player = Minecraft.getInstance().player;
        if (player != null && HollowArena.isIn(player)) {
            event.setMusic(null);
        }
    }
}
