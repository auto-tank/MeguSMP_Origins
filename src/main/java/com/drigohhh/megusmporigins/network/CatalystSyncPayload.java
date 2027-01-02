package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.minhoca.client.CatalystRange;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.List;

// Servidor → cliente: os catalisadores desta Minhoca Cósmica (minhoca/Catalysts), só para ela, que é quem vê o alcance.
// radius em chunks; readyAt = gameTime em que estabiliza; active = está valendo (estável e dentro do limite).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record CatalystSyncPayload(List<Shown> catalysts) implements CustomPacketPayload {
    public record Shown(ResourceLocation dimension, BlockPos pos, int radius, long readyAt, boolean active) {
        static final StreamCodec<ByteBuf, Shown> STREAM_CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, Shown::dimension,
                BlockPos.STREAM_CODEC, Shown::pos,
                ByteBufCodecs.VAR_INT, Shown::radius,
                ByteBufCodecs.VAR_LONG, Shown::readyAt,
                ByteBufCodecs.BOOL, Shown::active,
                Shown::new);
    }

    public static final Type<CatalystSyncPayload> TYPE = new Type<>(MeguSMPOrigins.id("catalyst_sync"));
    public static final StreamCodec<ByteBuf, CatalystSyncPayload> STREAM_CODEC =
            Shown.STREAM_CODEC.apply(ByteBufCodecs.list(64)).map(CatalystSyncPayload::new, CatalystSyncPayload::catalysts);

    @Override
    public Type<CatalystSyncPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (payload, context) -> CatalystRange.set(payload.catalysts()));
    }
}
