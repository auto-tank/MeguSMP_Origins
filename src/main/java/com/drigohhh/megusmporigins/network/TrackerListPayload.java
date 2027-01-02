package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.client.TrackerListHud;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Servidor → cliente: uma lista de jogadores no canto de cima da tela (TrackerListHud), montada pronta no servidor. Cada
// linha: o nome, o texto do estado e a cor dele, a distância (-1 = em outra dimensão) e para onde ele está (o giro do
// mundo, em graus); embaixo, um rodapé opcional. Cada skill tem a sua lista (list), e as listas ficam uma embaixo da
// outra. Só é mandada quando muda; uma lista vazia some da tela.
// - PARASITISM: os infectados diretos do Parasitismo (Aversão e Zelo Evoluído) e quantas variantes há (Parasitism.track);
// - DARK_TORCH: quem está sob o teste e quem está marcado pela Tocha Escura (DarkTorch.track).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record TrackerListPayload(byte list, List<Entry> entries, String footer) implements CustomPacketPayload {
    public static final byte PARASITISM = 0;
    public static final byte DARK_TORCH = 1;

    public record Entry(String name, String label, int color, int distance, float yaw) {
        public static final StreamCodec<ByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Entry::name,
                ByteBufCodecs.STRING_UTF8, Entry::label,
                ByteBufCodecs.INT, Entry::color,
                ByteBufCodecs.VAR_INT, Entry::distance,
                ByteBufCodecs.FLOAT, Entry::yaw,
                Entry::new);
    }

    public static final Type<TrackerListPayload> TYPE = new Type<>(MeguSMPOrigins.id("tracker_list"));
    public static final StreamCodec<ByteBuf, TrackerListPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BYTE, TrackerListPayload::list,
            Entry.STREAM_CODEC.apply(ByteBufCodecs.list()), TrackerListPayload::entries,
            ByteBufCodecs.STRING_UTF8, TrackerListPayload::footer,
            TrackerListPayload::new);

    // A última lista mandada a cada jogador, por lista (só no servidor)
    private static final Map<UUID, Map<Byte, TrackerListPayload>> SENT = PlayerMemory.untilLogout();

    // A linha de um jogador visto por viewer: a distância e a direção saem daqui
    public static Entry entry(ServerPlayer viewer, ServerPlayer target, String label, int color) {
        boolean sameLevel = target.level() == viewer.level();
        int distance = sameLevel ? (int) Math.sqrt(target.distanceToSqr(viewer)) : -1;
        float yaw = (float) (Mth.atan2(target.getZ() - viewer.getZ(), target.getX() - viewer.getX()) * Mth.RAD_TO_DEG) - 90.0f;
        return new Entry(target.getGameProfile().getName(), label, color, distance, yaw);
    }

    public static void send(ServerPlayer player, byte list, List<Entry> entries, String footer) {
        TrackerListPayload payload = new TrackerListPayload(list, List.copyOf(entries), footer);
        Map<Byte, TrackerListPayload> sent = SENT.computeIfAbsent(player.getUUID(), id -> new HashMap<>());
        TrackerListPayload last = sent.get(list);
        // O cliente começa sem lista nenhuma: uma vazia só precisa ir se algo já foi mandado
        if (player.hasDisconnected() || payload.equals(last) || (last == null && payload.isEmpty())) {
            return;
        }
        sent.put(list, payload);
        PacketDistributor.sendToPlayer(player, payload);
    }

    public boolean isEmpty() {
        return this.entries.isEmpty() && this.footer.isEmpty();
    }

    @Override
    public Type<TrackerListPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (payload, context) -> TrackerListHud.set(payload));
    }
}
