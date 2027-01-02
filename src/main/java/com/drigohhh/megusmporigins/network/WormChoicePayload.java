package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.minhoca.Adapt;
import com.drigohhh.megusmporigins.minhoca.DesertTouch;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Cliente → servidor: o que foi escolhido na roda do Adaptar...: uma forma (touch = false) ou o toque da Deserta. O
// servidor confere tudo de novo.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record WormChoicePayload(boolean touch, byte choice) implements CustomPacketPayload {
    public static final Type<WormChoicePayload> TYPE = new Type<>(MeguSMPOrigins.id("worm_choice"));
    public static final StreamCodec<ByteBuf, WormChoicePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, WormChoicePayload::touch,
            ByteBufCodecs.BYTE, WormChoicePayload::choice,
            WormChoicePayload::new);

    @Override
    public Type<WormChoicePayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, STREAM_CODEC, (payload, context) -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (payload.touch()) {
                DesertTouch.choose(player, payload.choice());
            } else {
                Adapt.choose(player, payload.choice());
            }
        });
    }
}
