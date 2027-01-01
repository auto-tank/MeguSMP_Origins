package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.fragmentado.Arayashiki;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Cliente → servidor: clique no espaço exclusivo da Arayashiki na tela do inventário (saca ou guarda, como a tecla 2).
// Só vale com o inventário do próprio jogador aberto.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record ArayashikiSlotPayload() implements CustomPacketPayload {
    public static final ArayashikiSlotPayload INSTANCE = new ArayashikiSlotPayload();
    public static final Type<ArayashikiSlotPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "arayashiki_slot"));
    public static final StreamCodec<ByteBuf, ArayashikiSlotPayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<ArayashikiSlotPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player && player.containerMenu == player.inventoryMenu) {
                Arayashiki.toggle(player);
            }
        });
    }
}
