package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.icarus.IcarusFlap;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Cliente → servidor: a Réplica de Ícarus apertou o pulo duas vezes rápido planando (ver IcarusFlap)
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record IcarusFlapKeyPayload() implements CustomPacketPayload {
    public static final IcarusFlapKeyPayload INSTANCE = new IcarusFlapKeyPayload();
    public static final Type<IcarusFlapKeyPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "icarus_flap_key"));
    public static final StreamCodec<ByteBuf, IcarusFlapKeyPayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<IcarusFlapKeyPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                IcarusFlap.flap(player);
            }
        });
    }
}
