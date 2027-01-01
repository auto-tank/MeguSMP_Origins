package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.aversaozelo.client.ParasitismClient;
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

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Servidor → cliente: os infectados diretos do Parasitismo (Aversão e Zelo Evoluído) para a lista no canto da tela do
// hospedeiro (ver Parasitism.track): nome, fase (0 incubando, 1 a 3), distância (-1 = em outra dimensão) e para onde ele
// está (o giro do mundo, em graus), e quantas variantes estão por aí. Só é mandado quando muda.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record ParasiteTrackerPayload(List<Entry> entries, int variants) implements CustomPacketPayload {
    public record Entry(String name, byte phase, int distance, float yaw) {
        public static final StreamCodec<ByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Entry::name,
                ByteBufCodecs.BYTE, Entry::phase,
                ByteBufCodecs.VAR_INT, Entry::distance,
                ByteBufCodecs.FLOAT, Entry::yaw,
                Entry::new);
    }

    public static final Type<ParasiteTrackerPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "parasite_tracker"));
    public static final StreamCodec<ByteBuf, ParasiteTrackerPayload> STREAM_CODEC = StreamCodec.composite(
            Entry.STREAM_CODEC.apply(ByteBufCodecs.list()), ParasiteTrackerPayload::entries,
            ByteBufCodecs.VAR_INT, ParasiteTrackerPayload::variants,
            ParasiteTrackerPayload::new);

    // O último mandado a cada hospedeiro (só no servidor)
    private static final Map<UUID, ParasiteTrackerPayload> SENT = new HashMap<>();

    public static void send(ServerPlayer player, List<Entry> entries, int variants) {
        ParasiteTrackerPayload payload = new ParasiteTrackerPayload(List.copyOf(entries), variants);
        if (payload.equals(SENT.get(player.getUUID())) || player.hasDisconnected()) {
            return;
        }
        SENT.put(player.getUUID(), payload);
        PacketDistributor.sendToPlayer(player, payload);
    }

    public static void forget(UUID player) {
        SENT.remove(player);
    }

    @Override
    public Type<ParasiteTrackerPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC,
                (payload, context) -> ParasitismClient.setTracked(payload.entries(), payload.variants()));
    }
}
