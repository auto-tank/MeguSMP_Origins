package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.darkslayer.YamatoPortal;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Cliente → servidor: a dimensão escolhida no menu do Portal da Yamato (o servidor confere tudo de novo antes de
// começar a canalizar)
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record YamatoPortalChoicePayload(ResourceLocation dimension) implements CustomPacketPayload {
    public static final Type<YamatoPortalChoicePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "yamato_portal_choice"));
    public static final StreamCodec<ByteBuf, YamatoPortalChoicePayload> STREAM_CODEC =
            ResourceLocation.STREAM_CODEC.map(YamatoPortalChoicePayload::new, YamatoPortalChoicePayload::dimension);

    @Override
    public Type<YamatoPortalChoicePayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                YamatoPortal.choose(player, payload.dimension());
            }
        });
    }
}
