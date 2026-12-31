package com.drigohhh.megusmporigins.util;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;

import java.util.List;

// O tamanho de um jogador pelo Pym (opcional, sem dependência: só roda os comandos dele, como o tamanho do Olajones em
// RatSize). Por baixo o Pym usa a escala base do Pehkui, que também mexe em velocidade, alcance, dano, desenho etc.; os
// tipos de escala do Pehkui passados em "compensated" ficam com o inverso da escala, para continuarem normais. O Pym
// também muda o tom da voz no Simple Voice Chat pela escala (voz mais grossa maior, mais fina menor).
// Usado pelo Pinóquio (a forma de coração e a Forma Verdadeira).
public final class PymScaling {
    private PymScaling() {}

    public static boolean pymLoaded() {
        return ModList.get().isLoaded("pym");
    }

    public static boolean pehkuiLoaded() {
        return ModList.get().isLoaded("pehkui");
    }

    // O Pym com o Pehkui por baixo: dá para compensar o que não deve mudar com o tamanho
    public static boolean available() {
        return pymLoaded() && pehkuiLoaded();
    }

    // Muda o tamanho e compensa os tipos do Pehkui (ex.: "pehkui:motion"), que ficam salvos com o jogador
    public static void apply(ServerPlayer player, double scale, List<String> compensated) {
        run(player, "pym scale entity @s set " + scale);
        double inverse = 1.0 / scale;
        for (String type : compensated) {
            run(player, "scale set " + type + " " + inverse + " @s");
            run(player, "scale persist set " + type + " true @s");
        }
    }

    // Volta ao tamanho normal e desfaz as compensações
    public static void reset(ServerPlayer player, List<String> compensated) {
        run(player, "pym scale entity @s set 1");
        for (String type : compensated) {
            run(player, "scale set " + type + " 1 @s");
            run(player, "scale persist set " + type + " false @s");
        }
    }

    // Como o jogador, com permissão de op e sem mensagens no chat
    private static void run(ServerPlayer player, String command) {
        CommandSourceStack source = player.createCommandSourceStack().withPermission(4).withSuppressedOutput();
        player.server.getCommands().performPrefixedCommand(source, command);
    }
}
