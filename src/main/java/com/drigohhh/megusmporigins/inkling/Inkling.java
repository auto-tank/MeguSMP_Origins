package com.drigohhh.megusmporigins.inkling;

import com.drigohhh.megusmporigins.registry.inkling.InklingRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

// Inklings: o que todas as skills dela perguntam. A origem:
// - Escurecer (Darken, tecla 1): um toque cria uma área de tinta (InkZones / InkZone) ou, com ela queimando, cobre o fogo;
//   segurar abre o menu (client/InkWheelScreen): Fechar Zona (InkWalls), Tsunami de Tinta (InkTide), Soldados de Tinta
//   (InkSoldiers), Alternância Local e Descarte de Tinta (InkTravel).
// - O que a área faz com quem está nela: InkSight.
// - Fusão à Tinta (InkFusion, tecla 2).
// - Corpo de Tinta (InkBody): o fogo, a água, a comida e a fome.
public final class Inkling {
    private Inkling() {}

    // Vale nos dois lados: o atributo é sincronizado
    public static boolean isInkling(Player player) {
        return player.getAttributeValue(InklingRegistry.INKLING) > 0 && !player.isSpectator();
    }

    // Água, chuva ou bolhas no corpo: nenhuma skill sai
    static boolean isWet(ServerPlayer player) {
        return player.isInWaterRainOrBubble();
    }

    // Pode usar uma skill agora? Se não, avisa por quê
    static boolean canUse(ServerPlayer player) {
        if (!isInkling(player) || !player.isAlive()) {
            return false;
        }
        if (isWet(player)) {
            notice(player, "wet");
            player.playNotifySound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.PLAYERS, 1.0f, 0.6f);
            return false;
        }
        return true;
    }

    static void notice(ServerPlayer player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("message.megusmp_origins.inkling." + key, args)
                .withStyle(ChatFormatting.LIGHT_PURPLE), true);
    }

    static String time(long ticks) {
        long seconds = (ticks + 19) / 20;
        return String.format("%d:%02d", seconds / 60, seconds % 60);
    }
}
