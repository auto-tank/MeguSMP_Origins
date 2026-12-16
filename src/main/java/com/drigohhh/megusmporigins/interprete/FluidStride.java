package com.drigohhh.megusmporigins.interprete;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Intermédio: para o Intérprete dos Ventos, qualquer água ou lava é sólida como um bloco inteiro, em qualquer nível do
// fluxo. Quem faz a colisão é o power neoorigins:walk_on_fluid (megusmp_origins:interprete_dos_ventos/pisar_nos_liquidos), que o
// MeguSMP Origins concede e revoga com /power grant|revoke, como o voo da Réplica de Ícarus:
// - Concedido enquanto ele tem a origem e está fora de qualquer líquido. Caindo num líquido, ele bate como no chão e leva
//   dano de queda (o vanilla só zera a queda de quem entra na água).
// - Em pé em cima de um líquido e agachado: revogado, e ele afunda. Dentro do líquido continua revogado (o power
//   também tira a física de nado de quem está nele), e ao sair o líquido volta a ser chão.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class FluidStride {
    private static final String WALK_POWER = "megusmp_origins:interprete_dos_ventos/pisar_nos_liquidos";

    // Se o power está concedido agora (só no servidor). Sem entrada não se sabe (acabou de entrar ou renasceu), e o
    // comando vai de novo: o power concedido fica salvo pelo NeoOrigins, inclusive em quem trocou de origem offline.
    private static final Map<UUID, Boolean> GRANTED = new HashMap<>();

    private FluidStride() {}

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean walk = WindFlight.isInterpreter(player) && !player.isSpectator()
                && !player.isInWater() && !player.isInLava()
                && !(player.isShiftKeyDown() && standingOnFluid(player));
        Boolean granted = GRANTED.put(player.getUUID(), walk);
        if (granted == null || granted != walk) {
            powerCommand(player, walk ? "grant" : "revoke");
        }
    }

    // Em pé no chão com um líquido logo abaixo do meio dos pés
    private static boolean standingOnFluid(ServerPlayer player) {
        if (!player.onGround()) {
            return false;
        }
        FluidState fluid = player.level().getFluidState(BlockPos.containing(player.getX(), player.getY() - 0.05, player.getZ()));
        return fluid.is(FluidTags.WATER) || fluid.is(FluidTags.LAVA);
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        GRANTED.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        GRANTED.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        GRANTED.clear();
    }

    private static void powerCommand(ServerPlayer player, String action) {
        MinecraftServer server = player.server;
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
                "power " + action + " " + player.getStringUUID() + " " + WALK_POWER);
    }
}
