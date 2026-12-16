package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.tecelao.TricksterShadowState;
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

import java.util.UUID;

// Servidor → cliente: um jogador ficou invisível pela Sombra do Trapaceiro por "ticks" (0 = voltou a aparecer).
// Vai para todos os jogadores: cada cliente deixa de desenhar quem está invisível, e o próprio invisível vê a borda na tela.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record TricksterShadowPayload(UUID player, int ticks) implements CustomPacketPayload {
    public static final Type<TricksterShadowPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "trickster_shadow"));
    public static final StreamCodec<ByteBuf, TricksterShadowPayload> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, TricksterShadowPayload::player,
            ByteBufCodecs.VAR_INT, TricksterShadowPayload::ticks,
            TricksterShadowPayload::new);

    public static void sendToAll(UUID player, int ticks) {
        PacketDistributor.sendToAllPlayers(new TricksterShadowPayload(player, ticks));
    }

    public static void sendTo(ServerPlayer receiver, UUID player, int ticks) {
        PacketDistributor.sendToPlayer(receiver, new TricksterShadowPayload(player, ticks));
    }

    @Override
    public Type<TricksterShadowPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC,
                (payload, context) -> TricksterShadowState.set(payload.player(), payload.ticks()));
    }
}
