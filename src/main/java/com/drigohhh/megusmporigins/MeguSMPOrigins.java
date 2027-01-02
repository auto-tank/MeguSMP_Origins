package com.drigohhh.megusmporigins;

import net.minecraft.resources.ResourceLocation;
import com.drigohhh.megusmporigins.compat.FtbQuestsCompat;
import com.drigohhh.megusmporigins.registry.abysswalker.AbysswalkerRegistry;
import com.drigohhh.megusmporigins.registry.aversaozelo.AversaoZeloRegistry;
import com.drigohhh.megusmporigins.registry.bruxa.BruxaRegistry;
import com.drigohhh.megusmporigins.registry.clowntown.ClownTownRegistry;
import com.drigohhh.megusmporigins.registry.olajones.OlajonesRegistry;
import com.drigohhh.megusmporigins.registry.oraculo.OraculoRegistry;
import com.drigohhh.megusmporigins.registry.combat.CombatRegistry;
import com.drigohhh.megusmporigins.registry.darkslayer.DarkSlayerRegistry;
import com.drigohhh.megusmporigins.registry.dwemer.DwemerRegistry;
import com.drigohhh.megusmporigins.registry.efeitos.EfeitosRegistry;
import com.drigohhh.megusmporigins.registry.elderdragon.ElderDragonRegistry;
import com.drigohhh.megusmporigins.registry.encrid.EncridRegistry;
import com.drigohhh.megusmporigins.registry.fragmentado.FragmentadoRegistry;
import com.drigohhh.megusmporigins.registry.fragmentodragao.FragmentoDragaoRegistry;
import com.drigohhh.megusmporigins.registry.icarus.IcarusRegistry;
import com.drigohhh.megusmporigins.registry.inacabado.InacabadoRegistry;
import com.drigohhh.megusmporigins.registry.interprete.InterpreteRegistry;
import com.drigohhh.megusmporigins.registry.itens.ItensRegistry;
import com.drigohhh.megusmporigins.registry.maskeman.MaskemanRegistry;
import com.drigohhh.megusmporigins.registry.oath.OathRegistry;
import com.drigohhh.megusmporigins.registry.particula.ParticulaRegistry;
import com.drigohhh.megusmporigins.registry.mediador.MediadorRegistry;
import com.drigohhh.megusmporigins.pinoquio.compat.CpmCompat;
import com.drigohhh.megusmporigins.registry.monarca.MonarcaRegistry;
import com.drigohhh.megusmporigins.registry.phantomfantasia.PhantomFantasiaRegistry;
import com.drigohhh.megusmporigins.registry.pinoquio.PinoquioRegistry;
import com.drigohhh.megusmporigins.registry.resenha.GuanoRegistry;
import com.drigohhh.megusmporigins.registry.resenha.MiracleCandyRegistry;
import com.drigohhh.megusmporigins.registry.sculkdemon.SculkDemonRegistry;
import com.drigohhh.megusmporigins.registry.skyborn.SkybornRegistry;
import com.drigohhh.megusmporigins.registry.superiorum.SuperiorUmRegistry;
import com.drigohhh.megusmporigins.registry.tochaescura.TochaEscuraRegistry;
import com.drigohhh.megusmporigins.registry.mercenario.MercenarioRegistry;
import com.drigohhh.megusmporigins.registry.anjo.AnjoRegistry;
import com.drigohhh.megusmporigins.registry.corrompido.CorrompidoRegistry;
import com.drigohhh.megusmporigins.registry.inkling.InklingRegistry;
import com.drigohhh.megusmporigins.registry.megalodon.MegalodonRegistry;
import com.drigohhh.megusmporigins.registry.minhoca.MinhocaRegistry;
import com.drigohhh.megusmporigins.registry.tecelao.TecelaoRegistry;
import com.drigohhh.megusmporigins.registry.tests.TestEntities;
import com.drigohhh.megusmporigins.registry.weaponmaster.WeaponMasterRegistry;
import com.drigohhh.megusmporigins.registry.windweaver.WindweaverRegistry;
import com.mojang.logging.LogUtils;
import com.drigohhh.megusmporigins.registry.ygvar.YgvarRegistry;
import com.drigohhh.megusmporigins.registry.imunidade.ImunidadeRegistry;
import com.drigohhh.megusmporigins.registry.vigor.VigorRegistry;
import com.drigohhh.megusmporigins.ygvar.YgvarConfig;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import org.slf4j.Logger;

@Mod(MeguSMPOrigins.MODID)
public class MeguSMPOrigins {
    public static final String MODID = "megusmp_origins";
    public static final Logger LOGGER = LogUtils.getLogger();

    // megusmp_origins:<path>
    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }

    public MeguSMPOrigins(IEventBus modEventBus, ModContainer modContainer) {
        LOGGER.info("[MeguSMP Origins] Inicializando registros modulares...");

        // === CONFIG DE SERVIDOR (megusmp_origins-server.toml) ===
        // Por enquanto só a restrição do Cristal de Ygvar (ygvar/YgvarRestriction, que se registra sozinho via
        // @EventBusSubscriber)
        modContainer.registerConfig(ModConfig.Type.SERVER, YgvarConfig.SPEC);
        // O espaço do Cristal de Ygvar (ygvar/YgvarSlot, a API para o KubeJS): o atributo que o liga e a contagem salva.
        // YgvarSlot, os pacotes YgvarSlotSyncPayload e YgvarSlotClickPayload e o cliente (YgvarSlotClient) se registram
        // sozinhos
        YgvarRegistry.register(modEventBus);

        // === IMUNIDADES COMPARTILHADAS ===
        // O atributo da Anulação Mágica (power imunidade/anulacao_magica, para qualquer origin). imunidade/MagicImmunity
        // se registra sozinho
        ImunidadeRegistry.register(modEventBus);
        // O atributo da cura proporcional (power vigor/cura_proporcional, para origins com muita vida).
        // vigor/ProportionalRegen se registra sozinho
        VigorRegistry.register(modEventBus);

        // === QUESTS INDIVIDUAIS (FTB Quests, opcional) ===
        FtbQuestsCompat.register();

        // === MÓDULO: EFEITOS COMPARTILHADOS (Corta-Cura etc.) ===
        EfeitosRegistry.register(modEventBus);

        // === MÓDULO: SKILLS DE TESTE ===
        TestEntities.register(modEventBus);

        // === MÓDULO: MONARCA ESPECTRAL ===
        // Possession, Spectres, UtopiaMenu e SkillKeyPayload se registram sozinhos via @EventBusSubscriber.
        MonarcaRegistry.register(modEventBus);

        // === MÓDULO: O INACABADO ===
        // ReturnTrace, LagGlitches e OutOfDraft se registram sozinhos via @EventBusSubscriber.
        InacabadoRegistry.register(modEventBus);

        // === MÓDULO: ABYSSWALKER ===
        // Riftwalk e TheHollow se registram sozinhos via @EventBusSubscriber.
        AbysswalkerRegistry.register(modEventBus);

        // === MÓDULO: SCULK DEMON ===
        // KeenHearing, AtrophiedEyes, CorruptedHeart, OldSeal, SubterraneanHaunt e os do cliente se registram sozinhos
        // via @EventBusSubscriber.
        SculkDemonRegistry.register(modEventBus);

        // === MÓDULO: TECELÃO DE ILUSÕES ===
        // DuplicateProjection, CloneStrikePayload e CloneStrikeInput se registram sozinhos via @EventBusSubscriber.
        TecelaoRegistry.register(modEventBus);

        // === MÓDULO: PINÓQUIO ===
        // WindUp (Dar Corda), ClockworkBody, ClockworkRules e HeartTracker (Posso me mexer! Posso falar!) e RustingBody
        // (Minha boneca de lata...) se registram sozinhos via @EventBusSubscriber. O CPM recebe pelo IMC o plugin que
        // troca o modelo na forma de coração.
        PinoquioRegistry.register(modEventBus);
        modEventBus.addListener(CpmCompat::onInterModEnqueue);

        // === MÓDULO: MASKEMAN ===
        // Masks (as máscaras como modos), CowardMask e Lasso (Máscara do Covarde), PsychopathMask (Máscara do Psicopata),
        // BareFace (Abaixo às Máscaras) e os do cliente se registram sozinhos via @EventBusSubscriber.
        MaskemanRegistry.register(modEventBus);

        // === MÓDULO: DWEMER ===
        // ForgeImpact (Impacto de Forja), LordOfTheDepths (Senhor das Profundezas) e ArtificerInstinct (Instinto do
        // Artífice Dwemer) se registram sozinhos via @EventBusSubscriber.
        DwemerRegistry.register(modEventBus);

        // === MÓDULO: WINDWEAVER ===
        // HauntedSibilantBreeze (Haunted Sibilant Breeze) se registra sozinho via @EventBusSubscriber.
        // Registra a marca da origem e o último uso da skill (a recarga é do MeguSMP Origins).
        WindweaverRegistry.register(modEventBus);

        // === MÓDULO: FRAGMENTADO (base das classes de fantasma) ===
        // SpectralForm (Forma Espectral), Overload (Além do Limite, a skill 2), OverloadClockPayload e os do cliente se
        // registram sozinhos via @EventBusSubscriber. A skill 1 e a passiva são o Poltergeist e a Composição
        // Fantasmagórica, as mesmas do Phantom Fantasia (no módulo de baixo).
        FragmentadoRegistry.register(modEventBus);

        // === MÓDULO: PHANTOM FANTASIA (usa a forma espectral do Fragmentado como base) ===
        // GhostlyComposition (Composição Fantasmagórica), Poltergeist, SpiritDuel e PoltergeistDisguise (Poltergeist),
        // MindlessDungeon, Psychosis e BackroomsMap (Mindless Dungeon, com a dimensão megusmp_origins:backrooms e o mapa dela), ThirdEyeTango (Third Eye Tango), os pacotes DisguisePayload,
        // SpiritDuelKeyPayload e InsanityPayload e os do cliente se registram sozinhos via @EventBusSubscriber.
        PhantomFantasiaRegistry.register(modEventBus);

        // === MÓDULO: WEAPON MASTER ===
        // BladeDomain (Blade Domain, Non-ending Arsenal e a passiva), BladeDomainMenu, DullEdge (Dull Edge / Severing
        // Requiem), ThrownWeaponEntity e os do cliente se registram sozinhos via @EventBusSubscriber.
        WeaponMasterRegistry.register(modEventBus);

        // === MÓDULO: A RÉPLICA DE ÍCARUS ===
        // IcarusFlight (Alcançar os céus?), IcarusFlap (o bater de asas, com os pacotes dele), IcarusKnowledge (O conhecimento é o seu sol), IcarusWings (sem capa e sem
        // outra elytra) e os do cliente (as asas de metal e a névoa do apagão) se registram sozinhos via @EventBusSubscriber. As passivas e a fraqueza à água são
        // persistent_effect do NeoOrigins; IcarusWater só marca quando ela está molhada (efeito escondido megusmp_origins:wet).
        IcarusRegistry.register(modEventBus);

        // === MÓDULO: PARTÍCULA DE DEUS ===
        // TarStock (Estoque de Piche), TarEmissary, TarWeapons e TarDomain (Emissário do Piche: o piche na arma e o
        // Domínio de Piche), TarDrain (O Senhor da Praia dos Mortos, com o AlcatraoItem), Repatriation (Repatriação, na
        // praia dos mortos TheSeam, dentro da dimensão dos backrooms) e os do cliente (TarClient e TarItemModels) se
        // registram sozinhos via @EventBusSubscriber.
        // Os aliados vêm do FTB Teams (FtbTeamsCompat, opcional).
        ParticulaRegistry.register(modEventBus);

        // === MÓDULO: O MEDIADOR FUNDAMENTAL ===
        // HiggsMeter (Medidor de Criticalidade de Higgs: a barra e a criticalidade), Graviton, Photon (Fóton, com o
        // caminho em PhotonPath), Gluon (Glúon) e os do cliente (HiggsClient, a barra; PhotonClient, a investida, o sumiço
        // e o silêncio; GravitonClient, o puxão no próprio jogador) se registram sozinhos via @EventBusSubscriber. Os
        // aliados (MediadorAllies) vêm do FTB Teams.
        MediadorRegistry.register(modEventBus);

        // === MÓDULO: BRUXA CORAÇÃO ===
        // SpectralBroom (Locomotiva Espectral: o comando e o Shift que desce em vez de desmontar), BroomEntity (o voo),
        // Familiar (Pacto com Familiar: o gato eterno, a IA dele e o menu de ordens, com os dados em FamiliarData),
        // BloodWicca (Wicca Sanguinária), os pacotes FamiliarMenuPayload e FamiliarCommandPayload e os do cliente
        // (BroomClient, a bruxa sentada de lado; BroomRenderer; FamiliarScreen) se registram sozinhos via
        // @EventBusSubscriber.
        BruxaRegistry.register(modEventBus);

        // === MÓDULO: CHOOSER OF THE ELDER DRAGON ===
        // BurningRequiem (a transformação: cauda, chifres e escamas pelo atributo megusmp_origins:dragon_form, e o relógio acima
        // da fome), AncientKnowledge (sem mesa de encantamentos), Ignidraco (a lança no espaço exclusivo: sacar,
        // arremessar, puxar, bigorna), os pacotes IgnidracoSyncPayload e IgnidracoSlotPayload e os do cliente
        // (IgnidracoClient, o espaço exclusivo e o puxão; DragonFormLayer; ThrownIgnidracoRenderer) se registram sozinhos
        // via @EventBusSubscriber.
        ElderDragonRegistry.register(modEventBus);

        // === MÓDULO: INTÉRPRETE DOS VENTOS ===
        // WindFlight (Ascensão: o voo pelo atributo neoforge:creative_flight, gastando a barra de ar), FluidStride
        // (Intermédio: o power neoorigins:walk_on_fluid concedido e revogado, agachar em cima para entrar) e WindCushion
        // (Queda: a wind charge nos pés) se registram sozinhos via @EventBusSubscriber.
        InterpreteRegistry.register(modEventBus);

        // === MÓDULO: ENCRID ===
        // SeismicEcholocation (Ecolocalização Sísmica: o pulso, o contorno lilás por util/PrivateGlowTracker e o relógio),
        // DepthsChild (Filho das Profundezas: a Pressa e a velocidade na caverna e o extra das comidas das cavernas),
        // QuartzEyes (Olhos de Quartzo: o sol e a noite fora de caverna) e EncridVision (a Visão Noturna das duas e os
        // efeitos escondidos renovados) se registram sozinhos via @EventBusSubscriber.
        EncridRegistry.register(modEventBus);

        // === MÓDULO: AVERSÃO E ZELO ===
        // AversionZeal (as teclas: carregar e lançar as correntes, trazer/arremessar com a Aversão, soltar o Zelo, trocar o
        // receptor do Zelo, e os relógios), ChainEntity (a corrente: voo, dreno da Aversão e cura/Força do Zelo),
        // StoredHearts (os corações guardados e a sede de sangue), ChainGuard (Proteção de Corrente, a passiva), o pacote
        // AversionFlingPayload (o clique de ataque que arremessa) e o do cliente (AversionZealClient: as correntes, a barra
        // de corações e a de carga) se registram sozinhos via @EventBusSubscriber.
        AversaoZeloRegistry.register(modEventBus);

        // === MÓDULO: CLOWN TOWN ===
        // DelusionsGift (Delusion's Gift: o arremesso, o sorteio, os efeitos, as poções dos presentes, a bolha presa e o
        // relógio), ScrambledControls (o WASD embaralhado), Eggshell (Casca de Ovo: a pose, o counter e o relógio), as
        // entidades BigGiftEntity, SmallGiftEntity e SoapBubbleEntity e os do cliente (ClownTownClient: GiftRenderer,
        // SoapBubbleRenderer e o WASD trocado; EggshellClient: os braços erguidos) se registram sozinhos via
        // @EventBusSubscriber. Os aliados vêm do FTB Teams (MediadorAllies).
        ClownTownRegistry.register(modEventBus);

        // === MÓDULO: FRAGMENTO DO DRAGÃO ===
        // DragonFragment (a marca, os bits sincronizados e a boca), DragonClaws (Me Dá a Mão?: as garras, a garrada, o
        // agarrão e o arremesso pelo util/Fling, o mesmo da Aversão), PurpleBreath (Hálito Púrpura Flamejante: o fôlego, o
        // espirro, a bola de fogo e o lança-chamas), ThingsThatRemain (Coisas que Continuam Aqui: a vida roubada de
        // criaturas e flores), as entidades ClawGripEntity e PurpleFireballEntity, o pacote DragonClawPayload e os do
        // cliente (DragonFragmentClient: os cliques, a pose de braços e a barra do fôlego; DragonClawsLayer: as garras) se
        // registram sozinhos via @EventBusSubscriber. Os aliados vêm do FTB Teams (MediadorAllies).
        FragmentoDragaoRegistry.register(modEventBus);

        // === MÓDULO: ORÁCULO DO INDICADOR ===
        // Shin (a barra dourada, os golpes que enchem, o Shin ligado com Força e Resistência, o cansaço e o relógio),
        // Caduceus (o cabo que sempre fica com ele, a troca de arma, a volta à forma neutra e o relógio), Execution (os
        // stacks, o dash do Escudo, o Sangramento da Machadinha, a Rapieira e a Foice) e os do cliente (ShinClient: a
        // barra e a aura dourada; CaduceusClient: o escudo vanilla, o ícone do Sangramento e os stacks na mira) se
        // registram sozinhos via @EventBusSubscriber. Os itens ficam em item/oraculo. Os aliados vêm do FTB Teams
        // (MediadorAllies).
        OraculoRegistry.register(modEventBus);

        // === MÓDULO: OLAJONES RATÃO ===
        // O resto da origem é JSON do NeoOrigins. ShrinkRay (Raio Encolhedor: a arma do Create: Pocket Sized, achada pelo
        // ID, infinita e presa a ele pelo util/Soulbound, o mesmo do Caduceus) se registra sozinho via
        // @EventBusSubscriber.
        OlajonesRegistry.register(modEventBus);

        // === MÓDULO: DARK SLAYER ===
        // Yamato (a katana na bainha, sacar para a hotbar como a Ignidraco, a tecla 1 que alterna Portal / Judgement Cut),
        // JudgementCut, Trickster (Truque de Esquiva), IllusoryBlades (as lâminas, a marca, o teleporte e o anel),
        // YamatoPortal (a escolha de dimensão, a canalização, o portal e a chegada), DarkSlayerClocks e os do cliente
        // (YamatoClient: o espaço da Yamato e as teclas de movimento; YamatoHipLayer: a bainha na cintura; Afterimages: a
        // imagem residual; YamatoPortalScreen e os desenhos das lâminas, do anel, dos cortes e do portal) se registram
        // sozinhos via @EventBusSubscriber. A Yamato fica em item/darkslayer; as entidades em entity/darkslayer.
        DarkSlayerRegistry.register(modEventBus);

        // === MÓDULO: SKYBORN (ANJOS DO CAELUM) ===
        // SecondSun (Segundo Sol), DreamLance (Paradeiro dos Sonhos), CloudLament (Lamento das Nuvens), Ultimatum
        // (Ultimato, só no Evolved), WhiteFire (quem queima com fogo branco), Stun (atordoado), WhiteFirePayload e
        // SkybornClient (os desenhos, a corrente, a chama branca) se registram sozinhos via @EventBusSubscriber. O fogo
        // branco fica em block/skyborn; as entidades (o sol, a lança, a bolha) em entity/skyborn.
        SkybornRegistry.register(modEventBus);

        // === MÓDULO: ANJOS (A RAÇA) ===
        // A camada escondida megusmp_origins:race (como a dos juramentos), com as origens megusmp_origins:race_angel (Anjo: o Cordeiro de
        // Deus) e megusmp_origins:race_angel_lore (Anjo de Lore: o Cordeiro de Deus e o Construto). Angels (os golpes fatais, a
        // morte em estátua, o fogo, o ar e a comida) e AngelsClient (a estátua de pedra, StoneSkins) se registram
        // sozinhos via @EventBusSubscriber. A estátua fica em entity/anjo.
        AnjoRegistry.register(modEventBus);

        // === MÓDULO: CORROMPIDOS (A RAÇA) ===
        // A terceira origem da camada escondida megusmp_origins:race (megusmp_origins:race_corrupted). Corrupted (a Barra de
        // Corrupção, o cristal como comida, os cristais presos ao corpo, a Corrupção nos Anjos, a Maçã Divina recusada e
        // a cor do nome) e o lado do cliente (corrompido/client: a barra, o espaço preto, o embaçado, as partículas, as
        // rachaduras, os cristais brotando e a auréola) se registram sozinhos via @EventBusSubscriber.
        CorrompidoRegistry.register(modEventBus);

        // === MÓDULO: MEGALODON ===
        // AbyssalEchoes (Ecos Abissais), SeaKing (Rei dos Mares), Megalodon (os efeitos de quem está molhado, o ar do
        // Peixe, a metade da comida e a queda depois do dash) e MegalodonClient (os anéis azuis e as mãos para a frente)
        // se registram sozinhos via @EventBusSubscriber.
        MegalodonRegistry.register(modEventBus);

        // === MÓDULO: MINHOCA CÓSMICA ===
        // CosmicWorm (o centro: a forma, o estágio pelo nível de XP e o tick de todas), Adapt (Adaptar..., a roda das
        // formas), WormInstinct (Instinto, a segunda tecla: cada forma faz uma coisa), as formas (CosmicForm, AquaticForm,
        // DesertForm, InfernalForm e SpatialForm), o que elas usam (WormFlight: o voo com tempo; StructureSense: as
        // estruturas por perto; DesertTouch: Fortuna ou Toque Suave; WormGrab: o arremesso; Catalysts e CatalystDomain: os
        // catalisadores e o que eles fazem; WormPose: o corpo deitado) e o lado do cliente (minhoca/client: a roda, os
        // movimentos, a cauda, as barras, o alcance dos catalisadores, a vista debaixo da terra e os sons) se registram
        // sozinhos via @EventBusSubscriber. Os blocos ficam em block/minhoca; o item, em item/minhoca; as duas minhocas da
        // Infernal, em entity/minhoca.
        MinhocaRegistry.register(modEventBus);

        // === MÓDULO: INKLINGS ===
        // Darken (Escurecer, a primeira tecla: o toque e as cinco opções do menu), InkZones (as áreas de tinta, salvas com o
        // mundo; InkZone é uma delas e InkGround, o chão por onde ela escorre), o que cada opção faz (InkWalls: fechar a
        // zona; InkTide: o tsunami; InkSoldiers: os soldados; InkTravel: a alternância e o descarte), InkSight (a marca
        // roxa e os efeitos do dono), InkFusion (Fusão à Tinta, a segunda tecla) e InkBody (Corpo de Tinta, a passiva). O
        // lado do cliente (inkling/client: o desenho da tinta, o menu, o convite dos brincos e as entidades) se registra
        // sozinho via @EventBusSubscriber. Os blocos ficam em block/inkling; as entidades, em entity/inkling.
        InklingRegistry.register(modEventBus);

        // === MÓDULO: SUPERIOR UM (origin de chefão, a Lua Superior Um) ===
        // EnvySword (a Espada da Inveja, sacada como a Yamato, que à noite ganha as lâminas cheias de olhos), HakkaiSatsu
        // (a bússola de sangue), LethalSpeed (Velocidade Mortal), Ouroboros, CrescentMoonCalamity (Lua Crescente do Céu),
        // OmenOfDestruction (Presságio da Destruição: o dia, o sol, a noite, a comida e a penalidade), SixEyes (Seis Olhos),
        // CruelNightfall (Anoitecer Cruel), SunscreenCrafting (o Protetor Solar só para ela), SuperiorUmClocks e os do
        // cliente (EnvySwordClient: o espaço da espada e os desenhos; EnvySwordHipLayer: a bainha na cintura;
        // SixEyesOverlay: os olhos na tela da vítima) se registram sozinhos via @EventBusSubscriber. Os itens ficam em
        // item/superiorum; as entidades (a bússola, o corte e o vórtice) em entity/superiorum.
        SuperiorUmRegistry.register(modEventBus);

        // === MÓDULO: TOCHA ESCURA E SUA FOME ===
        // DarkTorch (Prova da Tocha: a tocha, a Marca e a lista de quem acendeu), ShadowCommand (Comando da Tocha: o pacto
        // e a sombra do marcado), ShadowBody (Corpo da Sombra: o escuro, o sol e a noite) e DarkTorchClient (o espaço da
        // tocha ao lado da hotbar e a sombra) se registram sozinhos via @EventBusSubscriber. A lista no canto da tela é a
        // TrackerListPayload, a mesma do Parasitismo.
        TochaEscuraRegistry.register(modEventBus);

        // === MÓDULO: MERCENÁRIO ===
        // Mercenary (o Caçador: a Visão Noturna, os passos sem som e a carga rápida; a repulsão e o dano que ele causa),
        // Focus (o Foco: o contorno privado, a batida e a Lentidão II), Resilience (as curas da Resiliência), Ledger (o
        // Livro de Contas: os modos, as cobranças, as penalidades e os pagamentos) e os do cliente (LedgerScreen: o livro
        // desenhado; MercenaryClient: os próprios passos) se registram sozinhos via @EventBusSubscriber. O livro vai e
        // volta pelo LedgerMenuPayload e pelo LedgerPayPayload.
        MercenarioRegistry.register(modEventBus);

        // === RELÓGIOS DE SKILL (Burning Requiem, as duas skills da Réplica de Ícarus, a Queda do Intérprete, a
        // Ecolocalização Sísmica da Encrid, as correntes e a Proteção de Corrente da Aversão e Zelo, o Delusion's Gift
        // da Clown Town, as três do Fragmento de Dragão, o Shin e o Caduceus do Oráculo do Indicador e as cinco do Dark
        // Slayer) ===
        // SkillClocks (as fases, a recarga feita pelo MeguSMP Origins e o sync), SkillClockPayload e SkillClockHud (os anéis acima
        // da fome) se registram sozinhos via @EventBusSubscriber.

        // === MÓDULO: JURAMENTOS (Oath, a devoção a um Deus; vale para todos os jogadores) ===
        // Oaths (as Maçãs Divinas e a cor do nome) e OathClient se registram sozinhos via @EventBusSubscriber. Os
        // juramentos são a camada megusmp_origins:oath do NeoOrigins.
        OathRegistry.register(modEventBus);

        // === MÓDULO: RESENHA (easter eggs e memes) ===
        // Banquete de Guano: GuanoEating se registra sozinho via @EventBusSubscriber.
        GuanoRegistry.register(modEventBus);
        // Doce Milagroso: MiracleCandy e MiracleCandyTooltip se registram sozinhos via @EventBusSubscriber.
        MiracleCandyRegistry.register(modEventBus);

        // === MÓDULO: ITENS EXCLUSIVOS (só criativo / comando) ===
        ItensRegistry.register(modEventBus);

        // === MÓDULO: ADMIN ===
        // TabHide e NameHide se registram sozinhos via @EventBusSubscriber.

        // === MÓDULO: COMBATE (vale para todos os jogadores) ===
        // InCombat (o In-Combat e o combat log), CombatLogRestore (/megusmp_origins_restore) e InCombatHud (o letreiro) se
        // registram sozinhos via @EventBusSubscriber.
        CombatRegistry.register(modEventBus);

        // === FUTUROS MÓDULOS DE CLASSES / JOGADORES ===
        // PaladinSounds.register(modEventBus);
        // PaladinEntities.register(modEventBus);
    }
}
