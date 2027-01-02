package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.monarca.Mimicry;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Cliente → servidor: clique no espaço exclusivo da Mimicry na tela do inventário (saca ou guarda). Só vale com o
// inventário do próprio jogador aberto.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record MimicrySlotPayload() implements CustomPacketPayload {
    public static final MimicrySlotPayload INSTANCE = new MimicrySlotPayload();
    public static final Type<MimicrySlotPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "mimicry_slot"));
    public static final StreamCodec<ByteBuf, MimicrySlotPayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<MimicrySlotPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player && player.containerMenu == player.inventoryMenu) {
                Mimicry.toggle(player);
            }
        });
    }
}
