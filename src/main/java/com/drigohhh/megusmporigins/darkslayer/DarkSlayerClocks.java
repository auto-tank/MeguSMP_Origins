package com.drigohhh.megusmporigins.darkslayer;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.darkslayer.DarkSlayerRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

// Os relógios do Dark Slayer acima da fome (SkillClocks): a recarga do Portal da Yamato, do Judgement Cut (depois da
// sequência de cortes), do Truque de Esquiva e do teleporte da Lâmina Ilusória, e o anel de lâminas (girando e depois o
// resto da recarga de 40s)
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class DarkSlayerClocks {
    private DarkSlayerClocks() {}

    // LOW: depois das skills deste tick
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean show = DarkSlayer.isDarkSlayer(player);
        SkillClocks.sync(player, SkillClock.YAMATO_PORTAL, show, 0L, 0, 0L, 0,
                YamatoPortal.cooldownEnd(player), YamatoPortal.COOLDOWN_TICKS);
        SkillClocks.sync(player, SkillClock.JUDGEMENT_CUT, show, 0L, 0, 0L, 0,
                JudgementCut.cooldownEnd(player), JudgementCut.COOLDOWN_TICKS);
        SkillClocks.sync(player, SkillClock.TRICKSTER, show, 0L, 0, 0L, 0,
                endOf(player.getData(DarkSlayerRegistry.TRICK_USED), Trickster.COOLDOWN_TICKS), Trickster.COOLDOWN_TICKS);
        SkillClocks.sync(player, SkillClock.BLADE_RING, show, IllusoryBlades.ringActiveEnd(player), IllusoryBlades.RING_TICKS,
                0L, 0, endOf(player.getData(DarkSlayerRegistry.RING_USED), IllusoryBlades.RING_COOLDOWN_TICKS),
                IllusoryBlades.RING_COOLDOWN_TICKS - IllusoryBlades.RING_TICKS);
        SkillClocks.sync(player, SkillClock.BLADE_TELEPORT, show, 0L, 0, 0L, 0,
                endOf(player.getData(DarkSlayerRegistry.BLADE_TELEPORT_USED), IllusoryBlades.TELEPORT_COOLDOWN_TICKS),
                IllusoryBlades.TELEPORT_COOLDOWN_TICKS);
    }

    private static long endOf(long used, int cooldownTicks) {
        return used == 0L ? 0L : used + cooldownTicks;
    }
}
