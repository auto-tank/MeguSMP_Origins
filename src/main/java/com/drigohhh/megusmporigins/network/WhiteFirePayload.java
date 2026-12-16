package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.skyborn.WhiteFire;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Servidor → clientes: alguém começou (ou parou) de queimar com fogo branco (WhiteFire). Vai para ele e para quem o
// enxerga, e de novo para cada um que passa a enxergá-lo; o cliente desenha a chama branca no lugar da vanilla.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record WhiteFirePayload(int entityId, boolean burning) implements CustomPacketPayload {
    public static final Type<WhiteFirePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "white_fire"));
    public static final StreamCodec<ByteBuf, WhiteFirePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, WhiteFirePayload::entityId,
            ByteBufCodecs.BOOL, WhiteFirePayload::burning,
            WhiteFirePayload::new);

    public static void broadcast(Entity entity, boolean burning) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(entity, new WhiteFirePayload(entity.getId(), burning));
    }

    public static void send(ServerPlayer to, Entity entity, boolean burning) {
        PacketDistributor.sendToPlayer(to, new WhiteFirePayload(entity.getId(), burning));
    }

    @Override
    public Type<WhiteFirePayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC,
                (payload, context) -> WhiteFire.setClient(payload.entityId(), payload.burning()));
    }
}
