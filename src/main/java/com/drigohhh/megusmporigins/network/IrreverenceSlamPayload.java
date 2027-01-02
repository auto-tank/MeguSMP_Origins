package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.weaponmaster.client.RendezvousClient;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Servidor → cliente: o ponto do chão onde o Irreverence and Opposition vai cair, escolhido pela mira dele na hora em que
// ele usou de novo (Irreverence.aim). O próprio cliente o leva até lá (RendezvousClient).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record IrreverenceSlamPayload(double x, double y, double z) implements CustomPacketPayload {
    public static final Type<IrreverenceSlamPayload> TYPE = new Type<>(MeguSMPOrigins.id("irreverence_slam"));
    public static final StreamCodec<ByteBuf, IrreverenceSlamPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, IrreverenceSlamPayload::x,
            ByteBufCodecs.DOUBLE, IrreverenceSlamPayload::y,
            ByteBufCodecs.DOUBLE, IrreverenceSlamPayload::z,
            IrreverenceSlamPayload::new);

    public static void send(ServerPlayer player, Vec3 target) {
        if (!player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, new IrreverenceSlamPayload(target.x, target.y, target.z));
        }
    }

    @Override
    public Type<IrreverenceSlamPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (payload, context) ->
                RendezvousClient.slamTo(new Vec3(payload.x(), payload.y(), payload.z())));
    }
}
