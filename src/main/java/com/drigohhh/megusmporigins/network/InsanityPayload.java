package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.phantomfantasia.InsanityView;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import javax.annotation.Nullable;
import java.util.UUID;

// Servidor → cliente: a Insanidade do Third Eye Tango do jogador local (ver Insanity) e o Phantom que a causou (a
// aparência dele nas alucinações). value = 0 desliga tudo; sem Phantom, o UUID vem zerado.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record InsanityPayload(float value, UUID starer) implements CustomPacketPayload {
    private static final UUID NONE = new UUID(0, 0);

    public static final Type<InsanityPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "insanity"));
    public static final StreamCodec<ByteBuf, InsanityPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.FLOAT, InsanityPayload::value,
            UUIDUtil.STREAM_CODEC, InsanityPayload::starer,
            InsanityPayload::new);

    public static void send(ServerPlayer player, float value, @Nullable UUID starer) {
        if (!player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, new InsanityPayload(value, starer == null ? NONE : starer));
        }
    }

    @Override
    public Type<InsanityPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC,
                (payload, context) -> InsanityView.set(payload.value(), NONE.equals(payload.starer()) ? null : payload.starer()));
    }
}
