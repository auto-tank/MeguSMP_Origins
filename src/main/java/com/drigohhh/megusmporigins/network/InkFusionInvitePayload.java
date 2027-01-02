package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.inkling.client.InkFusionScreen;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import io.netty.buffer.ByteBuf;

import java.util.UUID;

// Servidor → cliente: um Inkling quer se fundir com este jogador (inkling/InkFusion): abre a tela dos Brincos de Tinta.
// invite identifica o pedido na resposta (InkFusionAnswerPayload); ticks = quanto tempo ele vale.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record InkFusionInvitePayload(UUID invite, UUID host, String hostName, int ticks) implements CustomPacketPayload {
    public static final Type<InkFusionInvitePayload> TYPE = new Type<>(MeguSMPOrigins.id("ink_fusion_invite"));
    public static final StreamCodec<ByteBuf, InkFusionInvitePayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, InkFusionInvitePayload::invite,
            UUIDUtil.STREAM_CODEC, InkFusionInvitePayload::host,
            ByteBufCodecs.STRING_UTF8, InkFusionInvitePayload::hostName,
            ByteBufCodecs.VAR_INT, InkFusionInvitePayload::ticks,
            InkFusionInvitePayload::new);

    @Override
    public Type<InkFusionInvitePayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (payload, context) -> InkFusionScreen.open(payload));
    }
}
