package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.darkslayer.client.YamatoPortalScreen;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.List;

// Servidor → cliente: abre a escolha de dimensão do Portal da Yamato, com as dimensões para onde ele pode abrir
// (todas as do servidor menos a atual e as das skills; ver YamatoPortal.destinations)
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record YamatoPortalMenuPayload(List<ResourceLocation> dimensions) implements CustomPacketPayload {
    public static final Type<YamatoPortalMenuPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "yamato_portal_menu"));
    public static final StreamCodec<ByteBuf, YamatoPortalMenuPayload> STREAM_CODEC =
            ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list(64))
                    .map(YamatoPortalMenuPayload::new, YamatoPortalMenuPayload::dimensions);

    @Override
    public Type<YamatoPortalMenuPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC,
                (payload, context) -> YamatoPortalScreen.open(payload.dimensions()));
    }
}
