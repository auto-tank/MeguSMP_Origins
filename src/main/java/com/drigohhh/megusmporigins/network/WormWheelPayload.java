package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.minhoca.client.WormWheelScreen;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.List;
import java.util.stream.IntStream;

// Servidor → cliente: abre a roda do Adaptar... (skill 1 da Minhoca Cósmica, ver minhoca/Adapt).
// - form: a forma atual (WormForm); cooldownTicks: quanto falta para poder trocar;
// - refusals / cooldowns: para cada forma, por que ela não pode agora (Adapt.Refusal) e a recarga que ela causa, em segundos;
// - touch: o toque da Deserta (DesertTouch.state; -1 = não mostrar os botões).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record WormWheelPayload(byte form, int cooldownTicks, List<Byte> refusals, List<Integer> cooldowns, byte touch)
        implements CustomPacketPayload {
    public static final Type<WormWheelPayload> TYPE = new Type<>(MeguSMPOrigins.id("worm_wheel"));
    public static final StreamCodec<ByteBuf, WormWheelPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BYTE, WormWheelPayload::form,
            ByteBufCodecs.VAR_INT, WormWheelPayload::cooldownTicks,
            ByteBufCodecs.BYTE.apply(ByteBufCodecs.list(16)), WormWheelPayload::refusals,
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(16)), WormWheelPayload::cooldowns,
            ByteBufCodecs.BYTE, WormWheelPayload::touch,
            WormWheelPayload::new);

    public WormWheelPayload(byte form, int cooldownTicks, byte[] refusals, int[] cooldowns, byte touch) {
        this(form, cooldownTicks, IntStream.range(0, refusals.length).mapToObj(i -> refusals[i]).toList(),
                IntStream.of(cooldowns).boxed().toList(), touch);
    }

    @Override
    public Type<WormWheelPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (payload, context) -> WormWheelScreen.open(payload));
    }
}
