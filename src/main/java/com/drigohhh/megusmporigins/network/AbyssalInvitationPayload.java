package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.abysswalker.AbyssalInvitation;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.UUID;

// Cliente → servidor: o convite escolhido no menu do Abyssal Invitation, com o jogador e se é para chamá-lo (true) ou ir
// até ele (false). O servidor confere tudo de novo
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record AbyssalInvitationPayload(UUID target, boolean call) implements CustomPacketPayload {
    public static final Type<AbyssalInvitationPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "abyssal_invitation"));
    public static final StreamCodec<ByteBuf, AbyssalInvitationPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, AbyssalInvitationPayload::target,
            ByteBufCodecs.BOOL, AbyssalInvitationPayload::call,
            AbyssalInvitationPayload::new);

    @Override
    public Type<AbyssalInvitationPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                AbyssalInvitation.send(player, payload.target(), payload.call());
            }
        });
    }
}
