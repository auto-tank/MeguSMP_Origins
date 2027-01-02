package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.minhoca.client.WormHud;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Servidor → cliente: quando cada minhoca morta da forma Infernal volta (gameTime; 0 = está viva). A vida das vivas o
// cliente lê das próprias entidades.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record InfernalStatusPayload(long smallReturns, long mediumReturns) implements CustomPacketPayload {
    public static final Type<InfernalStatusPayload> TYPE = new Type<>(MeguSMPOrigins.id("infernal_status"));
    public static final StreamCodec<ByteBuf, InfernalStatusPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, InfernalStatusPayload::smallReturns,
            ByteBufCodecs.VAR_LONG, InfernalStatusPayload::mediumReturns,
            InfernalStatusPayload::new);

    @Override
    public Type<InfernalStatusPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC,
                (payload, context) -> WormHud.setReturns(payload.smallReturns(), payload.mediumReturns()));
    }
}
