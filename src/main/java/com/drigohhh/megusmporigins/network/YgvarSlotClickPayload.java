package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.ygvar.YgvarSlot;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Cliente → servidor: clique no espaço do Cristal de Ygvar na tela do inventário (ou Q com o mouse em cima): solta 1
// cristal no chão, ou todos (all). Só vale com o inventário do próprio jogador aberto.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record YgvarSlotClickPayload(boolean all) implements CustomPacketPayload {
    public static final Type<YgvarSlotClickPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "ygvar_slot_click"));
    public static final StreamCodec<ByteBuf, YgvarSlotClickPayload> STREAM_CODEC =
            ByteBufCodecs.BOOL.map(YgvarSlotClickPayload::new, YgvarSlotClickPayload::all);

    @Override
    public Type<YgvarSlotClickPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player && player.containerMenu == player.inventoryMenu
                    && !player.isSpectator()) {
                YgvarSlot.dropFromSlot(player, payload.all());
            }
        });
    }
}
