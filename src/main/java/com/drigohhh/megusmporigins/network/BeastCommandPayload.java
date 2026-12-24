package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.monarca.BeastOrders;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Cliente → servidor: o botão apertado no menu do Comando das Bestas (um dos BeastOrders.ORDER_*). O servidor confere
// tudo de novo (origem, bestas em campo, alvo) antes de obedecer.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record BeastCommandPayload(byte order) implements CustomPacketPayload {
    public static final Type<BeastCommandPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "beast_command"));
    public static final StreamCodec<ByteBuf, BeastCommandPayload> STREAM_CODEC =
            ByteBufCodecs.BYTE.map(BeastCommandPayload::new, BeastCommandPayload::order);

    @Override
    public Type<BeastCommandPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("2").playToServer(TYPE, STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                BeastOrders.order(player, payload.order());
            }
        });
    }
}
