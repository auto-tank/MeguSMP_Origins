package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.tecelao.DuplicateProjection;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Cliente → servidor: o jogador apertou o M1 (a tecla de atacar), no ar, num bloco ou numa criatura.
// O servidor não fica sabendo de golpes no ar, então o cliente avisa; só serve para a duplicata da
// Projeção de Duplicatas golpear junto, e é ignorado se o jogador não tem uma.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record CloneStrikePayload() implements CustomPacketPayload {
    public static final CloneStrikePayload INSTANCE = new CloneStrikePayload();
    public static final Type<CloneStrikePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "clone_strike"));
    public static final StreamCodec<ByteBuf, CloneStrikePayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<CloneStrikePayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                DuplicateProjection.onOwnerAttackPressed(player);
            }
        });
    }
}
