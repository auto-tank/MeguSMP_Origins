package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.icarus.client.IcarusFlapClient;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Servidor → cliente: o bater de asas da Réplica de Ícarus (ver IcarusFlap).
// - boostTicks > 0: ela bateu as asas agora. Vai para ela (que aplica o impulso) e para quem a vê (que anima as asas);
// - boostTicks = 0: só as cargas, para ela.
// fullAt é o gameTime em que as três cargas estarão cheias (só importa para a dona).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record IcarusFlapPayload(int entityId, int boostTicks, long fullAt) implements CustomPacketPayload {
    public static final Type<IcarusFlapPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "icarus_flap"));
    public static final StreamCodec<ByteBuf, IcarusFlapPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, IcarusFlapPayload::entityId,
            ByteBufCodecs.VAR_INT, IcarusFlapPayload::boostTicks,
            ByteBufCodecs.VAR_LONG, IcarusFlapPayload::fullAt,
            IcarusFlapPayload::new);

    public static void sendFlap(ServerPlayer player, int boostTicks, long fullAt) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new IcarusFlapPayload(player.getId(), boostTicks, fullAt));
    }

    public static void sendCharges(ServerPlayer player, long fullAt) {
        if (!player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, new IcarusFlapPayload(player.getId(), 0, fullAt));
        }
    }

    @Override
    public Type<IcarusFlapPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (payload, context) ->
                IcarusFlapClient.receive(payload.entityId(), payload.boostTicks(), payload.fullAt()));
    }
}
