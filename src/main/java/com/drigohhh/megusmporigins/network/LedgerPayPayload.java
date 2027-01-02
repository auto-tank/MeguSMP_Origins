package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.mercenario.Ledger;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Cliente → servidor: o botão de pagar do Livro de Contas do Mercenário. O servidor confere tudo de novo (origem,
// cobrança aberta, esmeraldas) antes de cobrar (Ledger.payWithEmeralds).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record LedgerPayPayload() implements CustomPacketPayload {
    public static final LedgerPayPayload INSTANCE = new LedgerPayPayload();
    public static final Type<LedgerPayPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "ledger_pay"));
    public static final StreamCodec<ByteBuf, LedgerPayPayload> STREAM_CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<LedgerPayPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                Ledger.payWithEmeralds(player);
            }
        });
    }
}
