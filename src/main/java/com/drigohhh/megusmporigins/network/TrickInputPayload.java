package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.darkslayer.Trickster;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Cliente → servidor: as teclas de movimento seguradas por um Dark Slayer (FORWARD, BACK, LEFT e RIGHT), mandadas assim
// que mudam. O Truque de Esquiva vai na direção delas (ver Trickster): o movimento do jogador é do cliente, e o servidor
// só sabe para onde ele andou, não para onde ele quer ir.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record TrickInputPayload(byte keys) implements CustomPacketPayload {
    public static final byte FORWARD = 1;
    public static final byte BACK = 2;
    public static final byte LEFT = 4;
    public static final byte RIGHT = 8;

    public static final Type<TrickInputPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "trick_input"));
    public static final StreamCodec<ByteBuf, TrickInputPayload> STREAM_CODEC =
            ByteBufCodecs.BYTE.map(TrickInputPayload::new, TrickInputPayload::keys);

    @Override
    public Type<TrickInputPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                Trickster.setInput(player, payload.keys());
            }
        });
    }
}
