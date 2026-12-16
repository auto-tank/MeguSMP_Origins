package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.aversaozelo.AversionZeal;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Cliente → servidor: com a Aversão presa num alvo, o jogador deu um clique de ataque (no ar, num bloco ou numa
// criatura). O servidor não fica sabendo de golpes no ar, então o cliente avisa; o servidor arremessa o alvo para onde
// o jogador olha (e ignora se a corrente não estiver mais presa).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record AversionFlingPayload() implements CustomPacketPayload {
    public static final AversionFlingPayload INSTANCE = new AversionFlingPayload();
    public static final Type<AversionFlingPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "aversion_fling"));
    public static final StreamCodec<ByteBuf, AversionFlingPayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<AversionFlingPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                AversionZeal.fling(player);
            }
        });
    }
}
