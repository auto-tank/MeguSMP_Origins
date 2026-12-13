package com.drigohhh.drismp.skillclock;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

// Os relógios de skill que aparecem acima da barra de fome (ver SkillClocks): o ícone no meio do anel e de qual skill
// da origem ele é (a ordem na fileira: a skill 1 fica à esquerda da 2)
public enum SkillClock {
    // Chooser of the Elder Dragon
    BURNING_REQUIEM(Items.DRAGON_HEAD, 1),
    // A Réplica de Ícarus
    ICARUS_FLIGHT(Items.ELYTRA, 1),
    ICARUS_KNOWLEDGE(Items.SPYGLASS, 2),
    // Intérprete dos Ventos (a Queda é passiva: o relógio só mostra a recarga)
    WIND_CUSHION(Items.WIND_CHARGE, 1),
    // Encrid
    SEISMIC_ECHO(Items.AMETHYST_SHARD, 1),
    // Aversão e Zelo (as correntes: ligadas enquanto presas no alvo, depois a recarga; e a Proteção de Corrente, a passiva)
    AVERSION(Items.CHAIN, 1),
    ZEAL(Items.GLISTERING_MELON_SLICE, 2),
    CHAIN_GUARD(Items.CHAINMAIL_CHESTPLATE, 3),
    // Clown Town (o presente: só a recarga; a Casca de Ovo: a pose e depois a recarga)
    DELUSIONS_GIFT(Items.CHEST, 1),
    EGGSHELL(Items.EGG, 2),
    // Fragmento de Dragão (as garras: para fora e depois a recarga; o hálito: as chamas e depois a recarga; a passiva: os
    // 5s perto de algo vivo e depois a recarga)
    DRAGON_CLAWS(Items.SHULKER_SHELL, 1),
    PURPLE_BREATH(Items.DRAGON_BREATH, 2),
    THINGS_THAT_REMAIN(Items.POPPY, 3),
    // Oráculo do Indicador (o Shin: o cansaço e depois o resto do minuto sem encher a barra; o Caduceus: o minuto da arma
    // moldada e a recarga da troca)
    SHIN(Items.GOLD_NUGGET, 1),
    CADUCEUS(Items.GOLDEN_SWORD, 2),
    // Dark Slayer (a tecla 1: o Portal da Yamato e o Judgement Cut, só a recarga; a tecla 2: o anel de lâminas, girando e
    // depois a recarga, e o teleporte da Lâmina Ilusória, só a recarga; a tecla 4: o Truque de Esquiva, só a recarga)
    YAMATO_PORTAL(Items.ENDER_EYE, 1),
    JUDGEMENT_CUT(Items.IRON_SWORD, 1),
    BLADE_RING(Items.PRISMARINE_SHARD, 2),
    BLADE_TELEPORT(Items.CHORUS_FRUIT, 2),
    TRICKSTER(Items.ENDER_PEARL, 4);

    public final Item icon;
    public final int skill;

    SkillClock(Item icon, int skill) {
        this.icon = icon;
        this.skill = skill;
    }

    public static SkillClock byIndex(int index) {
        SkillClock[] values = values();
        return values[Math.floorMod(index, values.length)];
    }
}
