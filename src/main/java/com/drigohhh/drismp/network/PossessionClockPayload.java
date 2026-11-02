package com.drigohhh.drismp.network;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.fantasma.PossessionClock;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Servidor → cliente: o gameTime em que o corpo possuído pelo Fantasma explode (0 = sem corpo), para o relógio do HUD
@EventBusSubscriber(modid = DriSMP.MODID)
public record PossessionClockPayload(long endGameTime) implements CustomPacketPayload {
    public static final Type<PossessionClockPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "possession_clock"));
    public static final StreamCodec<ByteBuf, PossessionClockPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, PossessionClockPayload::endGameTime,
            PossessionClockPayload::new);

    public static void send(ServerPlayer player, long endGameTime) {
        if (!player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, new PossessionClockPayload(endGameTime));
        }
    }

    @Override
    public Type<PossessionClockPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC,
                (payload, context) -> PossessionClock.set(payload.endGameTime()));
    }
}
