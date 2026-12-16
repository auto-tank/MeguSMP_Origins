package com.drigohhh.megusmporigins.clowntown;

import com.drigohhh.megusmporigins.registry.clowntown.ClownTownRegistry;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;

// O WASD embaralhado dos presentes alucinógenos do Delusion's Gift (vale nos dois lados). As 4 teclas de movimento
// (0 = frente, 1 = trás, 2 = esquerda, 3 = direita) trocam de função conforme uma das 24 ordens possíveis; a ordem fica no
// nível do efeito escondido megusmp_origins:scrambled_controls, que o Minecraft já manda ao cliente do jogador. A ordem 0 é a
// normal e nunca é sorteada.
public final class ScrambledControls {
    public static final int FORWARD = 0;
    public static final int BACK = 1;
    public static final int LEFT = 2;
    public static final int RIGHT = 3;

    // ORDERS[i][tecla] = a direção que a tecla faz na ordem i (todas as permutações, a normal primeiro)
    private static final int[][] ORDERS = buildOrders();

    private ScrambledControls() {}

    private static int[][] buildOrders() {
        List<int[]> orders = new ArrayList<>();
        permute(new int[] {FORWARD, BACK, LEFT, RIGHT}, 0, orders);
        orders.sort((a, b) -> {
            for (int i = 0; i < a.length; i++) {
                if (a[i] != b[i]) {
                    return Integer.compare(a[i], b[i]);
                }
            }
            return 0;
        });
        return orders.toArray(new int[0][]);
    }

    private static void permute(int[] values, int from, List<int[]> out) {
        if (from == values.length) {
            out.add(values.clone());
            return;
        }
        for (int i = from; i < values.length; i++) {
            swap(values, from, i);
            permute(values, from + 1, out);
            swap(values, from, i);
        }
    }

    private static void swap(int[] values, int a, int b) {
        int temp = values[a];
        values[a] = values[b];
        values[b] = temp;
    }

    // Uma ordem embaralhada ao acaso (nunca a normal)
    public static int randomOrder(RandomSource random) {
        return 1 + random.nextInt(ORDERS.length - 1);
    }

    // A direção que a tecla faz na ordem dada (fora da tabela = a normal)
    public static int direction(int order, int key) {
        if (order <= 0 || order >= ORDERS.length) {
            return key;
        }
        return ORDERS[order][key];
    }

    // A ordem do jogador agora: 0 se ele não está com o efeito
    public static int orderOf(Player player) {
        MobEffectInstance effect = player.getEffect(ClownTownRegistry.SCRAMBLED_CONTROLS);
        return effect == null ? 0 : effect.getAmplifier();
    }

    // Só no servidor: embaralha as teclas do jogador por esse tempo, com uma ordem nova (a anterior sai antes: o nível
    // é a ordem, e o vanilla só troca um efeito por outro de nível maior)
    public static void apply(Player player, int ticks, Entity source) {
        player.removeEffect(ClownTownRegistry.SCRAMBLED_CONTROLS);
        player.addEffect(new MobEffectInstance(ClownTownRegistry.SCRAMBLED_CONTROLS, ticks,
                randomOrder(player.getRandom()), false, false, false), source);
    }
}
