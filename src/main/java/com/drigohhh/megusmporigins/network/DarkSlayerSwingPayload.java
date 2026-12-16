package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.darkslayer.client.YamatoClient;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Servidor → cliente: o próprio Dark Slayer anima o golpe com a mão da Yamato (o corte de uma skill). O pacote de
// animação do vanilla, mandado de volta ao dono, faria o cliente responder com outro golpe, que no servidor zera a força
// do próximo ataque; este só mexe no braço.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record DarkSlayerSwingPayload() implements CustomPacketPayload {
    public static final DarkSlayerSwingPayload INSTANCE = new DarkSlayerSwingPayload();
    public static final Type<DarkSlayerSwingPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "dark_slayer_swing"));
    public static final StreamCodec<ByteBuf, DarkSlayerSwingPayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<DarkSlayerSwingPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (payload, context) -> YamatoClient.swingYamato());
    }
}
