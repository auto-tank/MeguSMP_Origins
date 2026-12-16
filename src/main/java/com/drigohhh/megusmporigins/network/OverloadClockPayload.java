package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.fragmentado.OverloadClock;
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

// Servidor → cliente: o relógio do Além do Limite (ver OverloadClock). endGameTime = 0 desliga o relógio.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record OverloadClockPayload(long endGameTime, int stageTicks, int level) implements CustomPacketPayload {
    public static final Type<OverloadClockPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "overload_clock"));
    public static final StreamCodec<ByteBuf, OverloadClockPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, OverloadClockPayload::endGameTime,
            ByteBufCodecs.VAR_INT, OverloadClockPayload::stageTicks,
            ByteBufCodecs.VAR_INT, OverloadClockPayload::level,
            OverloadClockPayload::new);

    public static void send(ServerPlayer player, long endGameTime, int stageTicks, int level) {
        if (!player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, new OverloadClockPayload(endGameTime, stageTicks, level));
        }
    }

    @Override
    public Type<OverloadClockPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC,
                (payload, context) -> OverloadClock.set(payload.endGameTime(), payload.stageTicks(), payload.level()));
    }
}
