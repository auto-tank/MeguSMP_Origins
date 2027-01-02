package com.drigohhh.megusmporigins.skillclock;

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
    // Intérprete dos Ventos (a Queda é passiva: o relógio só mostra a recarga; no Evoluído, o We all float down here, só
    // a recarga, e a Intervenção, a passiva: a barreira e depois a recarga)
    WIND_CUSHION(Items.WIND_CHARGE, 1),
    FLOAT_DOWN(Items.SHULKER_SHELL, 1),
    WIND_INTERVENTION(Items.BREEZE_ROD, 2),
    // Encrid
    SEISMIC_ECHO(Items.AMETHYST_SHARD, 1),
    // Aversão e Zelo (as correntes: ligadas enquanto presas no alvo, depois a recarga; e a Proteção de Corrente, a passiva)
    AVERSION(Items.CHAIN, 1),
    ZEAL(Items.GLISTERING_MELON_SLICE, 2),
    CHAIN_GUARD(Items.CHAINMAIL_CHESTPLATE, 3),
    // No Evoluído: o Parasitismo (só a recarga; a tecla 4)
    PARASITISM(Items.FERMENTED_SPIDER_EYE, 4),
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
    TRICKSTER(Items.ENDER_PEARL, 4),
    // Abysswalker (o Riftwalk: a fenda aberta e depois a recarga; o Rift Anchor: os 3s de fixar, a âncora de 1h e a
    // recarga depois de usá-la; o Abyss Veil, a skill 2, não tem relógio: a barra de combustível já mostra o tempo. No
    // Evoluído, o Abyssal Invitation: só a recarga; o Hollow Break: os 5 min da arena e depois a recarga)
    RIFTWALK(Items.ENDER_EYE, 1),
    RIFT_ANCHOR(Items.RESPAWN_ANCHOR, 3),
    ABYSSAL_INVITATION(Items.CHORUS_FRUIT, 4),
    HOLLOW_BREAK(Items.END_CRYSTAL, 5),
    // Bruxa do Coração (a Locomotiva Espectral: só os 10s de recarga de quando ela é derrubada da vassoura; o Pacto com
    // Familiar: o minuto até o gato morto voltar)
    BROOM(Items.FEATHER, 1),
    FAMILIAR(Items.COD, 2),
    // Fragmentado e Phantom Fantasia: o Errante e o Poltergeist (o mesmo código, Poltergeist), só a recarga depois de
    // sair de um corpo. O Além do Limite do Fragmentado tem o relógio próprio (OverloadClockHud)
    ERRANTE(Items.PHANTOM_MEMBRANE, 1),
    // Fragmentado Evoluído: a recarga do Erasing me Erasing you (o clique direito com a Arayashiki desembainhada)
    ERASING(Items.NETHERITE_SWORD, 3),
    POLTERGEIST(Items.GHAST_TEAR, 1),
    // Inacabado (o Traço de Retorno: os 5s de imunidade e depois o resto dos 30s de recarga; o Fora do Rascunho: os 5s
    // seguros, o vermelho enquanto ele se desfaz e os 20s de recarga ao sair; no Evoluído, o Coração do Paradoxo: os 15s
    // e depois o resto da recarga)
    RETURN_TRACE(Items.RECOVERY_COMPASS, 1),
    OUT_OF_DRAFT(Items.PAPER, 2),
    PARADOX_HEART(Items.HEART_OF_THE_SEA, 3),
    // Mediador Fundamental (o Fóton e o Glúon: só a recarga, desde o uso)
    PHOTON(Items.GLOWSTONE_DUST, 1),
    GLUON(Items.HEAVY_CORE, 2),
    // Monarca Espectral (a Posse do Absurdo: só a recarga; a canalização fica na barra embaixo da mira. A Utopia
    // Assombrada não tem relógio). No Evoluído, a tecla 4: o Spectral Mist (a canalização, o que falta para a forma se
    // desfazer sem ele causar dano e depois a fraqueza) e, na forma, o Great Split: Horizontal (só a recarga)
    POSSESSION(Items.SOUL_LANTERN, 1),
    SPECTRAL_MIST(Items.SOUL_CAMPFIRE, 4),
    GREAT_SPLIT(Items.NETHERITE_SWORD, 4),
    // Partícula de Deus (o Emissário do Piche: o Domínio de Piche e depois a recarga; o Senhor da Praia dos Mortos: só a
    // recarga do Alcatrão)
    TAR_EMISSARY(Items.BLACK_DYE, 1),
    ALCATRAO(Items.GOLDEN_APPLE, 2),
    // Phantom Fantasia (o Mindless Dungeon: a conjuração e a psicose do alvo, e depois a recarga; o Poltergeist, a skill
    // 1, fica lá em cima, junto com o Errante)
    MINDLESS_DUNGEON(Items.FERMENTED_SPIDER_EYE, 2),
    // Pinóquio (o Dar Corda: numa falha, o superaquecimento e o resto da recarga; o Soltar a Corda: o minuto dos buffs;
    // no Evoluído, a Forma Verdadeira: o windup e a forma, depois a recarga)
    WIND_UP(Items.TRIPWIRE_HOOK, 1),
    WIND_UP_RELEASE(Items.CLOCK, 2),
    TRUE_FORM(Items.WITHER_ROSE, 3),
    // Sculk Demon (a Assombração Subterrânea: o tempo submerso e depois a recarga; no ArchWarden, o Eco do Abismo: os 6s
    // do efeito e depois o resto da recarga)
    BURROW(Items.SCULK_SENSOR, 1),
    ABYSS_ECHO(Items.ECHO_SHARD, 2),
    // Tecelão das Ilusões (a Projeção de Duplicatas: a duplicata e depois a recarga; a Sombra do Trapaceiro: a
    // invisibilidade e depois a recarga)
    DUPLICATE_PROJECTION(Items.ARMOR_STAND, 1),
    TRICKSTER_SHADOW(Items.EMERALD, 2),
    // Weapon Master (o Dull Edge, a 3ª tecla: a canalização e a proteção, e depois a recarga). No Evoluído, a passiva
    // Magnum Opus: Rendezvous: os 3s parado, o minuto da forma e depois a recarga; e, só na forma, o Irreverence and
    // Opposition (a tecla 1: cheio no ar e depois a recarga) e a janela do Severing Requiem, no relógio do Dull Edge
    IRREVERENCE(Items.MACE, 1),
    DULL_EDGE(Items.SHIELD, 3),
    RENDEZVOUS(Items.HEAVY_CORE, 4),
    // Windweaver (a Haunted Sibilant Breeze: a canalização e o vento, a exaustão e o resto da recarga)
    HAUNTED_BREEZE(Items.WIND_CHARGE, 1),
    // Dwemer (o Impacto de Forja: só a recarga, desde o uso)
    FORGE_IMPACT(Items.ANVIL, 1),
    // Skyborn (o Segundo Sol: a canalização e a recarga; o Paradeiro dos Sonhos: a corrente presa e a recarga; o Lamento
    // das Nuvens: o windup e a tempestade, e a recarga; o Ultimato, só no Evolved: as lanças e a recarga)
    SECOND_SUN(Items.GLOWSTONE, 1),
    DREAM_LANCE(Items.TRIDENT, 2),
    CLOUD_LAMENT(Items.WIND_CHARGE, 3),
    ULTIMATUM(Items.TOTEM_OF_UNDYING, 4),
    // Megalodon (os Ecos Abissais: o feixe e a recarga; o Rei dos Mares não tem recarga e nunca mostra o relógio, a
    // entrada só separa os apertos de tecla dele, SkillClocks.freshPress)
    ABYSSAL_ECHOES(Items.ECHO_SHARD, 1),
    SEA_KING(Items.TRIDENT, 2),
    // Superior Um (o Hakkai Satsu: os 2 min da técnica e o resto da recarga de 3 min; a Velocidade Mortal e o Ouroboros:
    // só a recarga; a Lua Crescente do Céu: os golpes e depois o resto da recarga)
    HAKKAI_SATSU(Items.COMPASS, 1),
    LETHAL_SPEED(Items.FEATHER, 2),
    OUROBOROS(Items.NETHERITE_SWORD, 3),
    CRESCENT_MOON(Items.AMETHYST_CLUSTER, 4),
    // Tocha Escura e sua Fome (a Prova da Tocha: só a recarga; o Comando da Tocha: cheio enquanto o pacto durar e depois a
    // recarga)
    TORCH_PROOF(Items.TORCH, 1),
    TORCH_COMMAND(Items.INK_SAC, 2),
    // Mercenário (o Foco: os 8s e depois a recarga; o Livro de Contas: o tempo até a cobrança e, com ela aberta, até a
    // próxima penalidade, cheio na última; a Resiliência, a passiva: só a recarga)
    MERC_FOCUS(Items.SPECTRAL_ARROW, 1),
    MERC_LEDGER(Items.WRITABLE_BOOK, 2),
    MERC_RESILIENCE(Items.GOLDEN_APPLE, 3),
    // Minhoca Cósmica (o Adaptar...: a recarga que todas as formas dividem; o Instinto, conforme a forma: o voo e depois
    // a recarga, a recarga dos sentidos, a da escavação depois de um combate, a do raio e a do arremesso)
    WORM_ADAPT(Items.ENDER_EYE, 1),
    WORM_FLIGHT(Items.PHANTOM_MEMBRANE, 2),
    WORM_SENSE(Items.COMPASS, 3),
    WORM_DIG(Items.IRON_SHOVEL, 2),
    WORM_LIGHTNING(Items.LIGHTNING_ROD, 2),
    WORM_GRAB(Items.LEAD, 2),
    // Inklings (o Escurecer: a recarga da zona fechada, a do tsunami e os segundos do Alternância Local ou do Descarte; a
    // Fusão à Tinta: os 5 min dela, a fraqueza de quem caiu fundido e a recarga)
    INK_WALLS(Items.BLACK_STAINED_GLASS, 1),
    INK_TSUNAMI(Items.INK_SAC, 1),
    INK_TRAVEL(Items.ENDER_PEARL, 1),
    INK_FUSION(Items.GLOW_INK_SAC, 2);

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
