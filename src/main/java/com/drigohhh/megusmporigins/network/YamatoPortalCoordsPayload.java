package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.darkslayer.YamatoPortal;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Cliente → servidor: a coordenada escolhida no menu do Portal da Yamato, na dimensão atual (o servidor confere tudo de
// novo)
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record YamatoPortalCoordsPayload(BlockPos pos) implements CustomPacketPayload {
    public static final Type<YamatoPortalCoordsPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "yamato_portal_coords"));
    public static final StreamCodec<ByteBuf, YamatoPortalCoordsPayload> STREAM_CODEC =
            BlockPos.STREAM_CODEC.map(YamatoPortalCoordsPayload::new, YamatoPortalCoordsPayload::pos);

    @Override
    public Type<YamatoPortalCoordsPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                YamatoPortal.chooseCoords(player, payload.pos());
            }
        });
    }
}
