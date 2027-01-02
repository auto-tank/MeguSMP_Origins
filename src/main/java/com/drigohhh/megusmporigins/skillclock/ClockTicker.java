package com.drigohhh.megusmporigins.skillclock;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.abysswalker.AbyssalInvitation;
import com.drigohhh.megusmporigins.abysswalker.RiftAnchor;
import com.drigohhh.megusmporigins.abysswalker.Riftwalk;
import com.drigohhh.megusmporigins.abysswalker.VoidKeyCrafting;
import com.drigohhh.megusmporigins.aversaozelo.Parasitism;
import com.drigohhh.megusmporigins.bruxa.BruxaCoracao;
import com.drigohhh.megusmporigins.bruxa.Familiar;
import com.drigohhh.megusmporigins.bruxa.SpectralBroom;
import com.drigohhh.megusmporigins.clowntown.DelusionsGift;
import com.drigohhh.megusmporigins.darkslayer.DarkSlayer;
import com.drigohhh.megusmporigins.darkslayer.DarkSlayerClocks;
import com.drigohhh.megusmporigins.dwemer.ForgeImpact;
import com.drigohhh.megusmporigins.encrid.SeismicEcholocation;
import com.drigohhh.megusmporigins.fragmentado.SpectralForm;
import com.drigohhh.megusmporigins.icarus.IcarusFlight;
import com.drigohhh.megusmporigins.inacabado.OutOfDraft;
import com.drigohhh.megusmporigins.inacabado.ParadoxHeart;
import com.drigohhh.megusmporigins.inacabado.ReturnTrace;
import com.drigohhh.megusmporigins.inkling.InkFusion;
import com.drigohhh.megusmporigins.inkling.InkTide;
import com.drigohhh.megusmporigins.inkling.InkTravel;
import com.drigohhh.megusmporigins.inkling.InkWalls;
import com.drigohhh.megusmporigins.inkling.Inkling;
import com.drigohhh.megusmporigins.interprete.FloatDown;
import com.drigohhh.megusmporigins.interprete.WindFlight;
import com.drigohhh.megusmporigins.mediador.Gluon;
import com.drigohhh.megusmporigins.mediador.HiggsMeter;
import com.drigohhh.megusmporigins.mediador.Photon;
import com.drigohhh.megusmporigins.megalodon.AbyssalEchoes;
import com.drigohhh.megusmporigins.megalodon.Megalodon;
import com.drigohhh.megusmporigins.mercenario.Focus;
import com.drigohhh.megusmporigins.mercenario.Ledger;
import com.drigohhh.megusmporigins.mercenario.Mercenary;
import com.drigohhh.megusmporigins.mercenario.Resilience;
import com.drigohhh.megusmporigins.minhoca.Adapt;
import com.drigohhh.megusmporigins.minhoca.CosmicWorm;
import com.drigohhh.megusmporigins.minhoca.DesertForm;
import com.drigohhh.megusmporigins.minhoca.SpatialForm;
import com.drigohhh.megusmporigins.minhoca.StructureSense;
import com.drigohhh.megusmporigins.minhoca.WormFlight;
import com.drigohhh.megusmporigins.minhoca.WormGrab;
import com.drigohhh.megusmporigins.monarca.GreatSplit;
import com.drigohhh.megusmporigins.monarca.MistBar;
import com.drigohhh.megusmporigins.monarca.PossessionCaster;
import com.drigohhh.megusmporigins.monarca.SpectralMist;
import com.drigohhh.megusmporigins.particula.TarDomain;
import com.drigohhh.megusmporigins.particula.TarDrain;
import com.drigohhh.megusmporigins.particula.TarStock;
import com.drigohhh.megusmporigins.phantomfantasia.MindlessDungeon;
import com.drigohhh.megusmporigins.phantomfantasia.Poltergeist;
import com.drigohhh.megusmporigins.pinoquio.ClockworkBody;
import com.drigohhh.megusmporigins.pinoquio.WindUp;
import com.drigohhh.megusmporigins.registry.icarus.IcarusRegistry;
import com.drigohhh.megusmporigins.registry.phantomfantasia.PhantomFantasiaRegistry;
import com.drigohhh.megusmporigins.sculkdemon.CorruptedHeart;
import com.drigohhh.megusmporigins.sculkdemon.SubterraneanHaunt;
import com.drigohhh.megusmporigins.skyborn.CloudLament;
import com.drigohhh.megusmporigins.skyborn.DreamLance;
import com.drigohhh.megusmporigins.skyborn.SecondSun;
import com.drigohhh.megusmporigins.skyborn.Skyborn;
import com.drigohhh.megusmporigins.skyborn.Ultimatum;
import com.drigohhh.megusmporigins.superiorum.SuperiorUm;
import com.drigohhh.megusmporigins.superiorum.SuperiorUmClocks;
import com.drigohhh.megusmporigins.tecelao.DuplicateProjection;
import com.drigohhh.megusmporigins.tecelao.SlipperyPresence;
import com.drigohhh.megusmporigins.tecelao.TricksterShadow;
import com.drigohhh.megusmporigins.tochaescura.DarkTorch;
import com.drigohhh.megusmporigins.tochaescura.ShadowBody;
import com.drigohhh.megusmporigins.tochaescura.ShadowCommand;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import com.drigohhh.megusmporigins.weaponmaster.BladeDomain;
import com.drigohhh.megusmporigins.weaponmaster.DullEdge;
import com.drigohhh.megusmporigins.weaponmaster.Irreverence;
import com.drigohhh.megusmporigins.weaponmaster.Rendezvous;
import com.drigohhh.megusmporigins.windweaver.HauntedSibilantBreeze;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

// Um tick só para os relógios das skills (SkillClocks) que não fazem mais nada além de mostrar o tempo. Antes cada skill
// tinha o seu PlayerTickEvent, e os de todas as origens rodavam para todos os jogadores, a cada tick. Agora cada jogador
// só roda os da origem dele: a cada CHECK_TICKS confere de quais grupos ele é, e só esses contam a cada tick. Ao deixar
// de ser de um grupo, os relógios dele rodam uma última vez, para sumirem da tela.
// Skill nova: um syncClock(ServerPlayer) nela e uma linha no grupo da origem aqui. As skills que têm lógica própria a cada
// tick continuam com o evento delas, e chamam o SkillClocks.sync de lá.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class ClockTicker {
    private static final int CHECK_TICKS = 10;

    private record Group(Predicate<ServerPlayer> owner, List<Consumer<ServerPlayer>> clocks) {}

    // Até 64 (um bit de ACTIVE cada)
    private static final List<Group> GROUPS = List.of(
            group(VoidKeyCrafting::isAbysswalker, Riftwalk::syncClock, RiftAnchor::syncClock),
            group(VoidKeyCrafting::isEvolved, AbyssalInvitation::syncClock),
            group(Parasitism::isEvolved, Parasitism::syncClock),
            group(BruxaCoracao::isWitch, Familiar::syncClock, SpectralBroom::syncClock),
            group(DelusionsGift::isClownTown, DelusionsGift::syncClock),
            group(DarkSlayer::isDarkSlayer, DarkSlayerClocks::syncClock),
            group(ForgeImpact::isDwemer, ForgeImpact::syncClock),
            group(SeismicEcholocation::isEncrid, SeismicEcholocation::syncClock),
            group(player -> player.getAttributeValue(IcarusRegistry.METAL_WINGS) >= 1, IcarusFlight::syncClock),
            group(ReturnTrace::isInacabado, OutOfDraft::syncClock, ReturnTrace::syncClock),
            group(ParadoxHeart::isEvolved, ParadoxHeart::syncClock),
            group(Inkling::isInkling, InkWalls::syncClock, InkTide::syncClock, InkTravel::syncClock, InkFusion::syncClock),
            group(WindFlight::isInterpreter, FloatDown::syncClock),
            group(HiggsMeter::isMediador, Gluon::syncClock, Photon::syncClock),
            group(Megalodon::isMegalodon, AbyssalEchoes::syncClock),
            group(CosmicWorm::isWorm, Adapt::syncClock, WormFlight::syncClock, StructureSense::syncClock,
                    DesertForm::syncClock, WormGrab::syncClock, SpatialForm::syncClock),
            group(PossessionCaster::isMonarca, PossessionCaster::syncClock),
            group(MistBar::isEvolved, SpectralMist::syncClock, GreatSplit::syncClock),
            group(TarStock::isParticula, TarDomain::syncClock, TarDrain::syncClock),
            group(player -> player.getAttributeValue(PhantomFantasiaRegistry.THIRD_EYE) > 0, MindlessDungeon::syncClock),
            group(SpectralForm::isFantasma, Poltergeist::syncClock),
            group(ClockworkBody::isClockwork, WindUp::syncClock),
            group(CorruptedHeart::hasCorruptedHeart, SubterraneanHaunt::syncClock),
            group(Skyborn::isSkyborn, SecondSun::syncClock, DreamLance::syncClock, CloudLament::syncClock,
                    Ultimatum::syncClock),
            group(SuperiorUm::isSuperiorUm, SuperiorUmClocks::syncClock),
            group(SlipperyPresence::has, DuplicateProjection::syncClock, TricksterShadow::syncClock),
            group(BladeDomain::isWeaponMaster, DullEdge::syncClock),
            group(Rendezvous::isEvolved, Irreverence::syncClock, Rendezvous::syncClock),
            group(HauntedSibilantBreeze::isWindweaver, HauntedSibilantBreeze::syncClock),
            group(ShadowBody::isDarkTorch, DarkTorch::syncClock, ShadowCommand::syncClock),
            group(Mercenary::isMercenary, Focus::syncClock, Ledger::syncClock, Resilience::syncClock));

    // Os grupos de cada jogador, um bit para cada
    private static final Map<UUID, Long> ACTIVE = PlayerMemory.untilLogout();

    private ClockTicker() {}

    @SafeVarargs
    private static Group group(Predicate<ServerPlayer> owner, Consumer<ServerPlayer>... clocks) {
        return new Group(owner, List.of(clocks));
    }

    // LOW: depois das skills deste tick
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Long known = ACTIVE.get(player.getUUID());
        long running = known == null ? 0L : known;
        // O id espalha a conferência dos jogadores entre os ticks
        if (known == null || (player.tickCount + player.getId()) % CHECK_TICKS == 0) {
            long owned = 0L;
            for (int i = 0; i < GROUPS.size(); i++) {
                if (GROUPS.get(i).owner().test(player)) {
                    owned |= 1L << i;
                }
            }
            if (known == null || owned != running) {
                ACTIVE.put(player.getUUID(), owned);
            }
            // Também os que ele acabou de deixar: a última vez deles
            running |= owned;
        }
        for (long left = running; left != 0L; left &= left - 1) {
            for (Consumer<ServerPlayer> clock : GROUPS.get(Long.numberOfTrailingZeros(left)).clocks()) {
                clock.accept(player);
            }
        }
    }
}
