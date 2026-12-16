package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.phantomfantasia.SpiritDuel;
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

// Cliente → servidor: uma tecla (uma letra ou o espaço, no código do GLFW) apertada durante a disputa espiritual do
// Poltergeist. O cliente só manda enquanto o atributo megusmp_origins:spirit_duel diz que ele está numa disputa; quem decide se
// vale ponto é o servidor (SpiritDuel).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record SpiritDuelKeyPayload(int key) implements CustomPacketPayload {
    public static final Type<SpiritDuelKeyPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "spirit_duel_key"));
    public static final StreamCodec<ByteBuf, SpiritDuelKeyPayload> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(SpiritDuelKeyPayload::new, SpiritDuelKeyPayload::key);

    public static void send(int key) {
        PacketDistributor.sendToServer(new SpiritDuelKeyPayload(key));
    }

    @Override
    public Type<SpiritDuelKeyPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                SpiritDuel.onKey(player, payload.key());
            }
        });
    }
}
