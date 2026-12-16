package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.darkslayer.client.Afterimages;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Servidor → cliente: a imagem residual azul de um Dark Slayer (Truque de Esquiva, teleporte da Lâmina Ilusória,
// backdash do Judgement Cut): o jogador entityId como ele estava, parado em x/y/z, desenhado e se apagando no cliente
// (ver Afterimages)
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record AfterimagePayload(int entityId, double x, double y, double z, float bodyYaw, float headYaw, float pitch)
        implements CustomPacketPayload {
    public static final Type<AfterimagePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "afterimage"));
    public static final StreamCodec<FriendlyByteBuf, AfterimagePayload> STREAM_CODEC =
            StreamCodec.ofMember(AfterimagePayload::write, AfterimagePayload::read);

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(entityId);
        buf.writeDouble(x);
        buf.writeDouble(y);
        buf.writeDouble(z);
        buf.writeFloat(bodyYaw);
        buf.writeFloat(headYaw);
        buf.writeFloat(pitch);
    }

    private static AfterimagePayload read(FriendlyByteBuf buf) {
        return new AfterimagePayload(buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readFloat(), buf.readFloat(), buf.readFloat());
    }

    @Override
    public Type<AfterimagePayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (payload, context) -> Afterimages.add(payload));
    }
}
