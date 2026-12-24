package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.darkslayer.YamatoPortal;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.UUID;

// Cliente → servidor: o jogador escolhido no menu do Portal da Yamato (o servidor confere tudo de novo)
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record YamatoPortalPlayerPayload(UUID target) implements CustomPacketPayload {
    public static final Type<YamatoPortalPlayerPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "yamato_portal_player"));
    public static final StreamCodec<ByteBuf, YamatoPortalPlayerPayload> STREAM_CODEC =
            UUIDUtil.STREAM_CODEC.map(YamatoPortalPlayerPayload::new, YamatoPortalPlayerPayload::target);

    @Override
    public Type<YamatoPortalPlayerPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                YamatoPortal.choosePlayer(player, payload.target());
            }
        });
    }
}
