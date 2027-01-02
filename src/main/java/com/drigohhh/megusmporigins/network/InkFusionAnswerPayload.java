package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.inkling.InkFusion;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.UUID;

// Cliente → servidor: a resposta ao pedido de Fusão à Tinta. O servidor confere se o pedido ainda vale.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record InkFusionAnswerPayload(UUID invite, boolean accept) implements CustomPacketPayload {
    public static final Type<InkFusionAnswerPayload> TYPE = new Type<>(MeguSMPOrigins.id("ink_fusion_answer"));
    public static final StreamCodec<ByteBuf, InkFusionAnswerPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, InkFusionAnswerPayload::invite,
            ByteBufCodecs.BOOL, InkFusionAnswerPayload::accept,
            InkFusionAnswerPayload::new);

    @Override
    public Type<InkFusionAnswerPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                InkFusion.answer(player, payload.invite(), payload.accept());
            }
        });
    }
}
