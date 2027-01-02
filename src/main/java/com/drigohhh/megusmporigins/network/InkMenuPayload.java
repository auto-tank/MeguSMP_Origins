package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.inkling.client.InkWheelScreen;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.List;

// Servidor → cliente: abre o menu do Escurecer (inkling/Darken) com as áreas de tinta dele, a primeira já escolhida.
// - Zone: distance em blocos (0 = está nela, -1 = outra dimensão); percent = quanto dela está pintado; mode = a ordem de
//   InkZone.Mode; refusals = para cada opção (Darken.Option), por que não pode agora (Darken.Refusal);
// - closeCooldown / tsunamiCooldown: quantos ticks faltam.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record InkMenuPayload(List<Zone> zones, int closeCooldown, int tsunamiCooldown) implements CustomPacketPayload {
    public record Zone(int id, String place, int distance, int percent, boolean closed, byte mode, List<Byte> refusals) {
        private static final StreamCodec<ByteBuf, Zone> STREAM_CODEC = StreamCodec.of((buffer, zone) -> {
            ByteBufCodecs.VAR_INT.encode(buffer, zone.id);
            ByteBufCodecs.STRING_UTF8.encode(buffer, zone.place);
            ByteBufCodecs.INT.encode(buffer, zone.distance);
            ByteBufCodecs.VAR_INT.encode(buffer, zone.percent);
            ByteBufCodecs.BOOL.encode(buffer, zone.closed);
            ByteBufCodecs.BYTE.encode(buffer, zone.mode);
            REFUSALS.encode(buffer, zone.refusals);
        }, buffer -> new Zone(ByteBufCodecs.VAR_INT.decode(buffer), ByteBufCodecs.STRING_UTF8.decode(buffer),
                ByteBufCodecs.INT.decode(buffer), ByteBufCodecs.VAR_INT.decode(buffer), ByteBufCodecs.BOOL.decode(buffer),
                ByteBufCodecs.BYTE.decode(buffer), REFUSALS.decode(buffer)));
    }

    private static final StreamCodec<ByteBuf, List<Byte>> REFUSALS = ByteBufCodecs.BYTE.apply(ByteBufCodecs.list(16));
    public static final Type<InkMenuPayload> TYPE = new Type<>(MeguSMPOrigins.id("ink_menu"));
    public static final StreamCodec<ByteBuf, InkMenuPayload> STREAM_CODEC = StreamCodec.composite(
            Zone.STREAM_CODEC.apply(ByteBufCodecs.list(8)), InkMenuPayload::zones,
            ByteBufCodecs.VAR_INT, InkMenuPayload::closeCooldown,
            ByteBufCodecs.VAR_INT, InkMenuPayload::tsunamiCooldown,
            InkMenuPayload::new);

    @Override
    public Type<InkMenuPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (payload, context) -> InkWheelScreen.open(payload));
    }
}
