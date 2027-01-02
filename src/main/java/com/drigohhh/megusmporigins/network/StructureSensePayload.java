package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.minhoca.client.StructureMarkers;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.List;

// Servidor → cliente: as estruturas que a Minhoca Cósmica sentiu (minhoca/StructureSense), para as marcas na tela dela:
// a cor da forma, e o nome e o lugar de cada uma.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record StructureSensePayload(int color, List<Component> names, List<BlockPos> positions) implements CustomPacketPayload {
    public static final Type<StructureSensePayload> TYPE = new Type<>(MeguSMPOrigins.id("structure_sense"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StructureSensePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.INT, StructureSensePayload::color,
            ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list(16)), StructureSensePayload::names,
            BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(16)), StructureSensePayload::positions,
            StructureSensePayload::new);

    @Override
    public Type<StructureSensePayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (payload, context) -> StructureMarkers.show(payload));
    }
}
