package com.drigohhh.megusmporigins.superiorum;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.superiorum.SuperiorUmRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

// Os relógios do Superior Um acima da fome (SkillClocks): o Hakkai Satsu (os 2 min da técnica e depois o resto da recarga
// de 3 min, contada desde o uso), a Velocidade Mortal e o Ouroboros (só a recarga) e a Lua Crescente do Céu (os golpes e
// depois o resto da recarga de 30s)
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class SuperiorUmClocks {
    private SuperiorUmClocks() {}

    // LOW: depois das skills deste tick
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean show = SuperiorUm.isSuperiorUm(player);
        if (show) {
            SkillClocks.clampStoredTime(player, SuperiorUmRegistry.HAKKAI_USED, 0L);
            SkillClocks.clampStoredTime(player, SuperiorUmRegistry.HAKKAI_END, HakkaiSatsu.DURATION_TICKS);
            SkillClocks.clampStoredTime(player, SuperiorUmRegistry.LETHAL_SPEED_USED, 0L);
            SkillClocks.clampStoredTime(player, SuperiorUmRegistry.OUROBOROS_USED, 0L);
            SkillClocks.clampStoredTime(player, SuperiorUmRegistry.CRESCENT_MOON_USED, 0L);
        }
        SkillClocks.sync(player, SkillClock.HAKKAI_SATSU, show, HakkaiSatsu.activeEnd(player), HakkaiSatsu.DURATION_TICKS,
                0L, 0, endOf(player.getData(SuperiorUmRegistry.HAKKAI_USED), HakkaiSatsu.COOLDOWN_TICKS),
                HakkaiSatsu.COOLDOWN_TICKS - HakkaiSatsu.DURATION_TICKS);
        SkillClocks.sync(player, SkillClock.LETHAL_SPEED, show, 0L, 0, 0L, 0,
                endOf(player.getData(SuperiorUmRegistry.LETHAL_SPEED_USED), LethalSpeed.COOLDOWN_TICKS),
                LethalSpeed.COOLDOWN_TICKS);
        SkillClocks.sync(player, SkillClock.OUROBOROS, show, 0L, 0, 0L, 0,
                endOf(player.getData(SuperiorUmRegistry.OUROBOROS_USED), Ouroboros.COOLDOWN_TICKS),
                Ouroboros.COOLDOWN_TICKS);
        SkillClocks.sync(player, SkillClock.CRESCENT_MOON, show, CrescentMoonCalamity.activeEnd(player),
                CrescentMoonCalamity.STORM_TICKS, 0L, 0,
                endOf(player.getData(SuperiorUmRegistry.CRESCENT_MOON_USED), CrescentMoonCalamity.COOLDOWN_TICKS),
                CrescentMoonCalamity.COOLDOWN_TICKS - CrescentMoonCalamity.STORM_TICKS);
    }

    private static long endOf(long used, int cooldownTicks) {
        return used == 0L ? 0L : used + cooldownTicks;
    }
}
