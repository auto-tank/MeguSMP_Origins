package com.drigohhh.megusmporigins.skillclock;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.abysswalker.AbyssVeil;
import com.drigohhh.megusmporigins.abysswalker.HollowBreak;
import com.drigohhh.megusmporigins.abysswalker.RiftAnchor;
import com.drigohhh.megusmporigins.abysswalker.Riftwalk;
import com.drigohhh.megusmporigins.clowntown.Eggshell;
import com.drigohhh.megusmporigins.elderdragon.BurningRequiem;
import com.drigohhh.megusmporigins.fragmentodragao.PurpleBreath;
import com.drigohhh.megusmporigins.icarus.IcarusFlap;
import com.drigohhh.megusmporigins.icarus.IcarusKnowledge;
import com.drigohhh.megusmporigins.inkling.InkFusion;
import com.drigohhh.megusmporigins.inkling.InkTide;
import com.drigohhh.megusmporigins.mediador.Gluon;
import com.drigohhh.megusmporigins.mediador.Photon;
import com.drigohhh.megusmporigins.megalodon.AbyssalEchoes;
import com.drigohhh.megusmporigins.minhoca.Adapt;
import com.drigohhh.megusmporigins.monarca.SpectralMist;
import com.drigohhh.megusmporigins.oraculo.Shin;
import com.drigohhh.megusmporigins.particula.Repatriation;
import com.drigohhh.megusmporigins.particula.TarDomain;
import com.drigohhh.megusmporigins.particula.TarDrain;
import com.drigohhh.megusmporigins.registry.abysswalker.AbysswalkerRegistry;
import com.drigohhh.megusmporigins.registry.aversaozelo.AversaoZeloRegistry;
import com.drigohhh.megusmporigins.registry.clowntown.ClownTownRegistry;
import com.drigohhh.megusmporigins.registry.darkslayer.DarkSlayerRegistry;
import com.drigohhh.megusmporigins.registry.dwemer.DwemerRegistry;
import com.drigohhh.megusmporigins.registry.elderdragon.ElderDragonRegistry;
import com.drigohhh.megusmporigins.registry.encrid.EncridRegistry;
import com.drigohhh.megusmporigins.registry.fragmentado.FragmentadoRegistry;
import com.drigohhh.megusmporigins.registry.fragmentodragao.FragmentoDragaoRegistry;
import com.drigohhh.megusmporigins.registry.icarus.IcarusRegistry;
import com.drigohhh.megusmporigins.registry.inacabado.InacabadoRegistry;
import com.drigohhh.megusmporigins.registry.inkling.InklingRegistry;
import com.drigohhh.megusmporigins.registry.interprete.InterpreteRegistry;
import com.drigohhh.megusmporigins.registry.mediador.MediadorRegistry;
import com.drigohhh.megusmporigins.registry.megalodon.MegalodonRegistry;
import com.drigohhh.megusmporigins.registry.mercenario.MercenarioRegistry;
import com.drigohhh.megusmporigins.registry.minhoca.MinhocaRegistry;
import com.drigohhh.megusmporigins.registry.monarca.MonarcaRegistry;
import com.drigohhh.megusmporigins.registry.oraculo.OraculoRegistry;
import com.drigohhh.megusmporigins.registry.particula.ParticulaRegistry;
import com.drigohhh.megusmporigins.registry.pinoquio.PinoquioRegistry;
import com.drigohhh.megusmporigins.registry.resenha.GuanoRegistry;
import com.drigohhh.megusmporigins.registry.sculkdemon.SculkDemonRegistry;
import com.drigohhh.megusmporigins.registry.skyborn.SkybornRegistry;
import com.drigohhh.megusmporigins.registry.superiorum.SuperiorUmRegistry;
import com.drigohhh.megusmporigins.registry.tochaescura.TochaEscuraRegistry;
import com.drigohhh.megusmporigins.registry.weaponmaster.WeaponMasterRegistry;
import com.drigohhh.megusmporigins.registry.windweaver.WindweaverRegistry;
import com.drigohhh.megusmporigins.skyborn.CloudLament;
import com.drigohhh.megusmporigins.skyborn.DreamLance;
import com.drigohhh.megusmporigins.skyborn.SecondSun;
import com.drigohhh.megusmporigins.skyborn.Ultimatum;
import com.drigohhh.megusmporigins.superiorum.HakkaiSatsu;
import com.drigohhh.megusmporigins.tochaescura.DarkTorch;
import com.drigohhh.megusmporigins.tochaescura.ShadowCommand;
import com.drigohhh.megusmporigins.weaponmaster.DullEdge;
import com.drigohhh.megusmporigins.weaponmaster.Rendezvous;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.List;
import java.util.function.Supplier;

// Todos os gameTimes salvos com o jogador (usos, recargas e fins de skill), num lugar só: TODO ATTACHMENT NOVO QUE GUARDA
// UM GAMETIME ENTRA NESTA LISTA.
// O relógio do mundo pode voltar: o servidor caiu antes de salvar o mundo, o mapa foi trocado mantendo os jogadores... O
// que foi guardado antes fica então "no futuro", e a recarga dura o que o relógio voltou (minutos ou horas), ou o que conta
// o tempo desde o uso para. Como isso só acontece com o servidor parado, basta conferir quando o jogador entra:
// - used: o momento de algo que já aconteceu, nunca depois de agora;
// - until: o fim de algo, nunca mais longe que a maior duração dele.
// 0 = nada guardado, fica como está.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class StoredTimes {
    private record Stored(Supplier<AttachmentType<Long>> type, long maxAhead) {}

    private static final List<Stored> ALL = List.of(
            // Abysswalker
            until(AbysswalkerRegistry.RIFTWALK_COOLDOWN_END, Riftwalk.MAX_COOLDOWN_TICKS),
            until(AbysswalkerRegistry.RIFT_ANCHOR_COOLDOWN_END, RiftAnchor.COOLDOWN_TICKS),
            until(AbysswalkerRegistry.ABYSS_VEIL_COOLDOWN_END, AbyssVeil.COOLDOWN_TICKS),
            until(AbysswalkerRegistry.HOLLOW_BREAK_COOLDOWN_END, HollowBreak.ARENA_TICKS + HollowBreak.COOLDOWN_TICKS),
            used(AbysswalkerRegistry.ABYSSAL_INVITATION_USED),
            // Aversão e Zelo
            used(AversaoZeloRegistry.AVERSION_COOLDOWN_FROM),
            used(AversaoZeloRegistry.ZEAL_COOLDOWN_FROM),
            used(AversaoZeloRegistry.GUARD_USED),
            used(AversaoZeloRegistry.PARASITISM_USED),
            // Clown Town
            used(ClownTownRegistry.GIFT_USED),
            until(ClownTownRegistry.EGGSHELL_COOLDOWN_END, Eggshell.COUNTER_COOLDOWN_TICKS),
            // Dark Slayer
            used(DarkSlayerRegistry.PORTAL_USED),
            used(DarkSlayerRegistry.JUDGEMENT_CUT_USED),
            used(DarkSlayerRegistry.TRICK_USED),
            used(DarkSlayerRegistry.RING_USED),
            used(DarkSlayerRegistry.BLADE_TELEPORT_USED),
            // Dwemer
            used(DwemerRegistry.FORGE_IMPACT_USED),
            // Elder Dragon
            until(ElderDragonRegistry.FORM_END, BurningRequiem.DURATION_TICKS),
            used(ElderDragonRegistry.FORM_USED),
            until(ElderDragonRegistry.PRICE_END, BurningRequiem.PRICE_TICKS),
            // Encrid
            used(EncridRegistry.ECHO_COOLDOWN_FROM),
            // Fragmentado
            used(FragmentadoRegistry.ERASING_USED),
            // Fragmento do Dragão
            used(FragmentoDragaoRegistry.CLAWS_RETRACTED),
            until(FragmentoDragaoRegistry.BREATH_COOLDOWN_END, PurpleBreath.MAX_CHARGE_TICKS + PurpleBreath.FLAMES_COOLDOWN),
            used(FragmentoDragaoRegistry.SIPHON_USED),
            // Réplica de Ícarus
            used(IcarusRegistry.FLIGHT_USED),
            used(IcarusRegistry.KNOWLEDGE_USED),
            until(IcarusRegistry.KNOWLEDGE_PRICE_END, IcarusKnowledge.BLACKOUT_TICKS),
            until(IcarusRegistry.FLAPS_FULL_AT, (long) IcarusFlap.MAX_CHARGES * IcarusFlap.CHARGE_TICKS),
            // Inacabado
            used(InacabadoRegistry.RETURN_TRACE_USED),
            used(InacabadoRegistry.PARADOX_HEART_USED),
            // Inklings
            until(InklingRegistry.TSUNAMI_COOLDOWN_END, InkTide.COOLDOWN_TICKS),
            until(InklingRegistry.FUSION_COOLDOWN_END, InkFusion.COOLDOWN_TICKS),
            until(InklingRegistry.WEAK_END, InkFusion.WEAK_TICKS),
            // Intérprete do Vento
            used(InterpreteRegistry.CUSHION_USED),
            used(InterpreteRegistry.INTERVENTION_USED),
            used(InterpreteRegistry.FLOAT_DOWN_USED),
            // Mediador Fundamental
            used(MediadorRegistry.HIGGS_LAST_GAIN),
            until(MediadorRegistry.PHOTON_COOLDOWN_END, Photon.COOLDOWN_TICKS),
            until(MediadorRegistry.GLUON_COOLDOWN_END, Gluon.COOLDOWN_TICKS),
            // Megalodon
            until(MegalodonRegistry.ECHO_COOLDOWN_END, AbyssalEchoes.COOLDOWN_TICKS),
            // Mercenário (o Livro de Contas conta em ticks jogados, não no relógio do mundo: fica de fora)
            used(MercenarioRegistry.FOCUS_USED),
            // Minhoca Cósmica
            until(MinhocaRegistry.ADAPT_COOLDOWN_END, Adapt.LONGEST_COOLDOWN),
            // Monarca Espectral
            until(MonarcaRegistry.MIST_WEAK_END, SpectralMist.WEAK_TICKS),
            // Oráculo do Indicador
            used(OraculoRegistry.SHIN_LAST_HIT),
            until(OraculoRegistry.SHIN_TIRED_END, Shin.TIRED_TICKS),
            used(OraculoRegistry.CADUCEUS_SWAP_USED),
            used(OraculoRegistry.CADUCEUS_LAST_USE),
            used(OraculoRegistry.EXECUTION_LAST_HIT),
            // Partícula de Deus
            until(ParticulaRegistry.TAR_DOMAIN_COOLDOWN_END, TarDomain.COOLDOWN_TICKS),
            until(ParticulaRegistry.ALCATRAO_COOLDOWN_END, TarDrain.COOLDOWN_TICKS),
            until(ParticulaRegistry.REPATRIATION_COOLDOWN_END, Repatriation.COOLDOWN_TICKS),
            // Pinóquio
            used(PinoquioRegistry.TRUE_FORM_ENDED),
            // Resenha
            used(GuanoRegistry.GUANO_EATEN),
            // Sculk Demon
            used(SculkDemonRegistry.ABYSS_ECHO_USED),
            // Skyborn
            until(SkybornRegistry.SUN_COOLDOWN_END, SecondSun.COOLDOWN_TICKS),
            until(SkybornRegistry.LANCE_COOLDOWN_END, DreamLance.COOLDOWN_TICKS),
            until(SkybornRegistry.LAMENT_COOLDOWN_END, CloudLament.COOLDOWN_TICKS),
            until(SkybornRegistry.ULTIMATUM_COOLDOWN_END, Ultimatum.COOLDOWN_TICKS),
            // Superior Um
            used(SuperiorUmRegistry.HAKKAI_USED),
            until(SuperiorUmRegistry.HAKKAI_END, HakkaiSatsu.DURATION_TICKS),
            used(SuperiorUmRegistry.LETHAL_SPEED_USED),
            used(SuperiorUmRegistry.OUROBOROS_USED),
            used(SuperiorUmRegistry.CRESCENT_MOON_USED),
            // Tocha Escura e sua Fome
            used(TochaEscuraRegistry.PROOF_USED),
            until(TochaEscuraRegistry.COMMAND_COOLDOWN_END, ShadowCommand.COOLDOWN_TICKS),
            until(TochaEscuraRegistry.MARK_UNTIL, DarkTorch.MARK_TICKS),
            // Weapon Master
            until(WeaponMasterRegistry.DULL_EDGE_COOLDOWN_END, DullEdge.COOLDOWN_TICKS),
            until(WeaponMasterRegistry.RENDEZVOUS_COOLDOWN_END, Rendezvous.LONGEST_TICKS),
            // Windweaver
            used(WindweaverRegistry.BREEZE_USED));

    private StoredTimes() {}

    private static Stored used(Supplier<AttachmentType<Long>> type) {
        return new Stored(type, 0L);
    }

    private static Stored until(Supplier<AttachmentType<Long>> type, long longestTicks) {
        return new Stored(type, longestTicks);
    }

    // HIGHEST: antes de qualquer skill ler o que está guardado
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        long now = player.level().getGameTime();
        for (Stored stored : ALL) {
            // hasData: o getData criaria o valor padrão de todas as skills de todas as origens em cada jogador
            if (!player.hasData(stored.type())) {
                continue;
            }
            long time = player.getData(stored.type());
            long limit = now + stored.maxAhead();
            if (time != 0L && time > limit) {
                player.setData(stored.type(), limit);
            }
        }
    }
}
