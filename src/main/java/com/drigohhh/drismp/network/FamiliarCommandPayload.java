package com.drigohhh.drismp.network;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.bruxa.Familiar;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Cliente → servidor: o botão apertado no menu do Pacto com Familiar (um dos Familiar.ORDER_*). O servidor confere
// tudo de novo (origem, gato perto, alvo) antes de obedecer.
@EventBusSubscriber(modid = DriSMP.MODID)
public record FamiliarCommandPayload(byte order) implements CustomPacketPayload {
    public static final Type<FamiliarCommandPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "familiar_command"));
    public static final StreamCodec<ByteBuf, FamiliarCommandPayload> STREAM_CODEC =
            ByteBufCodecs.BYTE.map(FamiliarCommandPayload::new, FamiliarCommandPayload::order);

    @Override
    public Type<FamiliarCommandPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                Familiar.order(player, payload.order());
            }
        });
    }
}
