package com.drigohhh.megusmporigins.pinoquio.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;

// Um som em loop preso a um jogador enquanto uma condição valer (o motor do Dar Corda, o relógio do corpo petrificado,
// a ambiência dos backrooms do Phantom Fantasia): segue o jogador, abaixa com a distância como qualquer som vanilla e
// para na hora em que a condição deixa de valer ou ele some. Um por jogador: quem usa guarda num mapa o que está
// tocando. Toca no volume de Jogadores, a não ser que quem usa escolha outro.
public final class PlayerLoopSound extends AbstractTickableSoundInstance {
    private final Player player;
    private final Predicate<Player> active;

    private PlayerLoopSound(SoundEvent sound, SoundSource source, Player player, Predicate<Player> active, float volume) {
        super(sound, source, SoundInstance.createUnseededRandom());
        this.player = player;
        this.active = active;
        this.looping = true;
        this.delay = 0;
        this.volume = volume;
        this.x = player.getX();
        this.y = player.getY();
        this.z = player.getZ();
    }

    // A cada tick do cliente: começa o som de quem passou a precisar dele (ou que o Minecraft cortou). O som vem como
    // Supplier (o DeferredHolder do registro) e só é lido com um mundo aberto: o tick do cliente também roda na tela de
    // carregamento e na de erro, e se outro mod falhou ao carregar os sons nunca foram registrados; ler o som ali
    // derrubava o jogo com um erro nosso por cima do erro de verdade
    static void update(Map<Player, PlayerLoopSound> playing, Supplier<SoundEvent> sound, Predicate<Player> active,
                       float volume) {
        update(playing, sound, SoundSource.PLAYERS, active, volume);
    }

    public static void update(Map<Player, PlayerLoopSound> playing, Supplier<SoundEvent> sound, SoundSource source,
                              Predicate<Player> active, float volume) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            playing.clear();
            return;
        }
        for (AbstractClientPlayer player : minecraft.level.players()) {
            if (!active.test(player)) {
                continue;
            }
            PlayerLoopSound current = playing.get(player);
            if (current == null || current.isStopped()) {
                current = new PlayerLoopSound(sound.get(), source, player, active, volume);
                playing.put(player, current);
                minecraft.getSoundManager().play(current);
            }
        }
    }

    @Override
    public void tick() {
        if (player.isRemoved() || !active.test(player)) {
            stop();
            return;
        }
        x = player.getX();
        y = player.getY();
        z = player.getZ();
    }
}
