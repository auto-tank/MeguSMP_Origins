# MeguSMP Origins

Addon do [NeoOrigins](https://www.curseforge.com/minecraft/mc-mods/neoorigins) com as origins, os
poderes, os itens e as entidades do modpack MeguSMP. Para Minecraft 1.21.1 com NeoForge.

## O que ele precisa

| Mod | Versão | |
| --- | --- | --- |
| NeoForge | 21.1.252 ou mais nova | obrigatório |
| NeoOrigins | 2.2.40 ou mais nova | obrigatório |
| [Customizable Player Models](https://www.curseforge.com/minecraft/mc-mods/custom-player-models) | 0.6.27a ou mais nova | obrigatório |
| FTB Teams | 2101.1.12 ou mais nova | opcional: aliados do mesmo time |
| FTB Quests | 2101.1.41 ou mais nova | opcional: quests individuais |

O mod vai no servidor e em todos os clientes, na mesma versão. As versões ficam em `gradle.properties`.

## Compilar e testar

É preciso o Java 21.

```
./gradlew build
```

Roda os testes e deixa o jar em `build/libs/megusmp_origins-<versão>.jar`. Só os testes: `./gradlew test`. Para abrir o
jogo ou um servidor de desenvolvimento, `./gradlew runClient` e `./gradlew runServer`, com os jars do NeoOrigins e do CPM
em `run/client/mods` e `run/server/mods`.

Os testes (`src/test`) não abrem o Minecraft. Eles conferem o que o compilador não vê: poderes que uma origin usa e não
existem, comandos que nenhum código registra, textos que faltam num dos idiomas, sons, modelos e texturas com o nome
errado, e as listas que precisam andar junto com o código. A mensagem da falha diz o arquivo e o nome.

## Onde fica cada coisa

Em `src/main/java/com/drigohhh/megusmporigins`:

- uma pasta por origin (`abysswalker`, `pinoquio`, `skyborn`...), com a lógica das skills dela; o que só existe no
  cliente (telas, barras, renderizadores) fica na subpasta `client`;
- `registry`, `entity` e `item`: os registros, as entidades e os itens, também separados por origin;
- `skillclock`: recargas, apertos de tecla e os relógios acima da barra de fome;
- `network`: os pacotes entre servidor e cliente;
- `util`: o que várias origins usam;
- `compat`: as integrações opcionais.

Em `src/main/resources/data/megusmp_origins`:

- `origins`: as origins. Os poderes da evolução ficam em `tier_powers`;
- `powers`: os poderes, uma pasta por origin;
- as listas de origins que aparecem no jogo ficam nas pastas `origin_layers`.

As pastas `tests` são da origin Vampiro (Teste), que ninguém consegue escolher: é onde as skills novas são experimentadas.

Os ids de poderes, origins e atributos ficam salvos com os jogadores. Não renomeie um que já saiu numa versão.

## Uma skill nova

1. O poder, em `powers/<origin>/<skill>.json`: um `neoorigins:active_ability` com `cooldown_ticks` 0 que executa o comando
   `megusmp_origins_<skill>`. O nome e a descrição vão no próprio JSON.
2. O poder na lista da origin, em `origins/<origin>.json`.
3. A classe da skill, que registra o comando e cuida da lógica e da recarga.

O que já existe para não escrever de novo:

| Para | Use |
| --- | --- |
| ignorar a repetição de quem segura a tecla | `SkillClocks.freshPress`, ou `KeyPress` se a skill não tem relógio |
| uma recarga que some quando o servidor para | `Cooldowns` |
| uma recarga salva com o jogador | um attachment com o `gameTime`, **e uma linha em `StoredTimes`** |
| mostrar o relógio acima da fome | uma entrada em `SkillClock`, um `syncClock` na skill **e uma linha em `ClockTicker`** |
| guardar algo de cada jogador na memória | `PlayerMemory`, que se limpa sozinho |
| pôr e tirar modificadores de atributo | `Modifiers` |
| desenhar com muitas partículas (anéis, rastros) | `ParticleBatch`, que manda tudo num pacote só |

Uma classe com `@EventBusSubscriber` precisa de pelo menos um `@SubscribeEvent`, ou o jogo fecha ao abrir.

O mod roda num modpack com mais de 200 mods: antes de um mixin, procure um evento do NeoForge ou um poder do NeoOrigins que
resolva.

## Licença

Todos os direitos reservados. O `TEMPLATE_LICENSE.txt` é a licença do modelo de projeto do NeoForge, de onde este saiu.
