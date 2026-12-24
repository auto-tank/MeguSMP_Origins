package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.ygvar.YgvarSlotView;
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

// Servidor → cliente: quantos cristais estão no espaço do Cristal de Ygvar do próprio jogador (ver YgvarSlot)
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record YgvarSlotSyncPayload(int count) implements CustomPacketPayload {
    public static final Type<YgvarSlotSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "ygvar_slot_sync"));
    public static final StreamCodec<ByteBuf, YgvarSlotSyncPayload> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(YgvarSlotSyncPayload::new, YgvarSlotSyncPayload::count);

    public static void send(ServerPlayer player, int count) {
        if (!player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, new YgvarSlotSyncPayload(count));
        }
    }

    @Override
    public Type<YgvarSlotSyncPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (payload, context) -> YgvarSlotView.set(payload.count()));
    }
}
