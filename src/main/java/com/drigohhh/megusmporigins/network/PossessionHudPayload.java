package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.monarca.PossessionHud;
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

// Servidor → cliente: a Posse do Absurdo começou a canalizar (duração máxima) ou entrou em recarga (duração da recarga).
// Vai junto o gameTime do mundo em que isso termina, para o HUD seguir o relógio do servidor (que para no pause).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record PossessionHudPayload(byte mode, long endTime, int duration) implements CustomPacketPayload {
    public static final Type<PossessionHudPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "possession_hud"));
    public static final StreamCodec<ByteBuf, PossessionHudPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BYTE, PossessionHudPayload::mode,
            ByteBufCodecs.VAR_LONG, PossessionHudPayload::endTime,
            ByteBufCodecs.VAR_INT, PossessionHudPayload::duration,
            PossessionHudPayload::new);

    public static void send(ServerPlayer player, byte mode, int duration) {
        if (!player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, new PossessionHudPayload(mode, player.level().getGameTime() + duration, duration));
        }
    }

    @Override
    public Type<PossessionHudPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("2").playToClient(TYPE, STREAM_CODEC,
                (payload, context) -> PossessionHud.set(payload.mode(), payload.endTime(), payload.duration()));
    }
}
