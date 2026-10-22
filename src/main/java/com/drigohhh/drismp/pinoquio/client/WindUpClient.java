package com.drigohhh.drismp.pinoquio.client;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.pinoquio.WindUp;
import com.drigohhh.drismp.registry.pinoquio.PinoquioRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.Map;
import java.util.WeakHashMap;

// Dar Corda, lado do cliente: enquanto a corda de um Pinóquio está solta (atributo drismp:wind_up maior que 0), o motor
// do coração zumbe em loop a 70% do volume, preso a ele, e para na hora em que a corda desenrola, trava ou ele some.
// Os arquivos de som são estéreo, e o Minecraft não abaixa sozinho o volume de som estéreo com a distância: por isso o
// volume cai aqui mesmo, até sumir a 16 blocos (o mesmo alcance de um som vanilla de volume 1).
@EventBusSubscriber(modid = DriSMP.MODID, value = Dist.CLIENT)
public final class WindUpClient {
    private static final float MOTOR_VOLUME = 0.7f;
    private static final double HEARING_RANGE = 16.0;

    private static final Map<Player, MotorSound> PLAYING = new WeakHashMap<>();

    private WindUpClient() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            PLAYING.clear();
            return;
        }
        for (AbstractClientPlayer player : minecraft.level.players()) {
            if (!WindUp.isWound(player)) {
                continue;
            }
            MotorSound sound = PLAYING.get(player);
            if (sound == null || sound.isStopped()) {
                sound = new MotorSound(player);
                PLAYING.put(player, sound);
                minecraft.getSoundManager().play(sound);
            }
        }
    }

    private static float volumeFor(Player player) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me == null || me == player) {
            return MOTOR_VOLUME;
        }
        return (float) (MOTOR_VOLUME * Math.max(0.0, 1.0 - me.distanceTo(player) / HEARING_RANGE));
    }

    // O motor preso ao jogador: segue ele, ajusta o volume pela distância e para quando a corda deixa de estar solta
    private static final class MotorSound extends AbstractTickableSoundInstance {
        private final Player player;

        private MotorSound(Player player) {
            super(PinoquioRegistry.WIND_UP_MOTOR.get(), SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
            this.player = player;
            this.looping = true;
            this.delay = 0;
            this.attenuation = SoundInstance.Attenuation.NONE;
            this.volume = volumeFor(player);
            this.x = player.getX();
            this.y = player.getY();
            this.z = player.getZ();
        }

        @Override
        public void tick() {
            if (player.isRemoved() || !WindUp.isWound(player)) {
                stop();
                return;
            }
            x = player.getX();
            y = player.getY();
            z = player.getZ();
            volume = volumeFor(player);
        }

        // Pode começar mudo (longe demais) e ir ficando audível
        @Override
        public boolean canStartSilent() {
            return true;
        }
    }
}
