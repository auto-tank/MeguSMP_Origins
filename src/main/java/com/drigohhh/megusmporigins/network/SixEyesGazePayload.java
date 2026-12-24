package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.superiorum.client.SixEyesOverlay;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Servidor → vítima: o olhar dos Seis Olhos do Superior Um a pegou (ver SixEyes). O cliente mostra os seis olhos abrindo
// na tela, com as batidas do coração (SixEyesOverlay).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record SixEyesGazePayload() implements CustomPacketPayload {
    public static final SixEyesGazePayload INSTANCE = new SixEyesGazePayload();
    public static final Type<SixEyesGazePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "six_eyes_gaze"));
    public static final StreamCodec<ByteBuf, SixEyesGazePayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    public static void send(ServerPlayer victim) {
        if (!victim.hasDisconnected()) {
            PacketDistributor.sendToPlayer(victim, INSTANCE);
        }
    }

    @Override
    public Type<SixEyesGazePayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (payload, context) -> SixEyesOverlay.trigger());
    }
}
