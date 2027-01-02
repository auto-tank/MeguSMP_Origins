package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.inkling.Darken;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Cliente → servidor: a opção clicada no menu do Escurecer (Darken.Option), para a área zone. O servidor confere de novo.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record InkChoicePayload(int zone, byte option) implements CustomPacketPayload {
    public static final Type<InkChoicePayload> TYPE = new Type<>(MeguSMPOrigins.id("ink_choice"));
    public static final StreamCodec<ByteBuf, InkChoicePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, InkChoicePayload::zone,
            ByteBufCodecs.BYTE, InkChoicePayload::option,
            InkChoicePayload::new);

    @Override
    public Type<InkChoicePayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                Darken.choose(player, payload.zone(), payload.option());
            }
        });
    }
}
