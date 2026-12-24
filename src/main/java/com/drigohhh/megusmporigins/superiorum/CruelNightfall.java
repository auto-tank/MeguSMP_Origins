package com.drigohhh.megusmporigins.superiorum;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

// Anoitecer Cruel, passiva do Superior Um (de dia e de noite): os jogadores inimigos numa área de 5x5 em volta dela
// (até 2 blocos acima e abaixo) congelam como se estivessem na neve fofa. O congelamento do vanilla desce 2 por tick fora
// da neve: aqui sobe FREEZE_PER_TICK, sobrando +1 por tick, até o necessário +2 (para o dano de congelamento do vanilla
// funcionar, 1 de dano a cada 2s com a tela coberta de gelo, e a lentidão do frio). Fora da área ele derrete sozinho.
// Qualquer peça de couro protege (Entity.canFreeze, como na neve fofa). Flocos de neve flutuam em volta dela.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class CruelNightfall {
    private static final double HALF_WIDTH = 2.0;
    private static final double HALF_HEIGHT = 2.0;
    private static final int FREEZE_PER_TICK = 3;
    private static final int PARTICLE_INTERVAL = 5;

    private CruelNightfall() {}

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !SuperiorUm.isSuperiorUm(player) || !player.isAlive()
                || player.isSpectator()) {
            return;
        }
        ServerLevel level = player.serverLevel();
        AABB area = player.getBoundingBox().inflate(HALF_WIDTH, HALF_HEIGHT, HALF_WIDTH);
        for (Player other : level.getEntitiesOfClass(Player.class, area,
                other -> other != player && other.canFreeze() && SuperiorUm.isFoe(player, other))) {
            int frozen = other.getTicksFrozen();
            int cap = other.getTicksRequiredToFreeze() + 2;
            if (frozen < cap) {
                other.setTicksFrozen(Math.min(cap, frozen + FREEZE_PER_TICK));
            }
        }
        if (player.tickCount % PARTICLE_INTERVAL == 0) {
            level.sendParticles(ParticleTypes.SNOWFLAKE, player.getX(), player.getY() + 1.0, player.getZ(), 3,
                    HALF_WIDTH * 0.8, 0.8, HALF_WIDTH * 0.8, 0.0);
        }
    }
}
