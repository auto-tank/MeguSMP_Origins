package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.abysswalker.client.AbyssalInvitationScreen;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Servidor → cliente: abre o menu do Abyssal Invitation (a lista de jogadores é a do Tab, que o cliente já tem)
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record AbyssalInvitationMenuPayload() implements CustomPacketPayload {
    public static final Type<AbyssalInvitationMenuPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "abyssal_invitation_menu"));
    public static final StreamCodec<ByteBuf, AbyssalInvitationMenuPayload> STREAM_CODEC =
            StreamCodec.unit(new AbyssalInvitationMenuPayload());

    @Override
    public Type<AbyssalInvitationMenuPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (payload, context) -> AbyssalInvitationScreen.open());
    }
}
