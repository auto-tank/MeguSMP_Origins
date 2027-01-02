package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.mercenario.client.LedgerScreen;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.List;

// Servidor → cliente: o Livro de Contas do Mercenário (ver Ledger). open = a tecla do Livro (abre a tela); sem ele, só
// atualiza a tela se ela estiver aberta (um abate, um pagamento, a cobrança abrindo). O cliente conta o tempo sozinho a
// partir daqui: o preço, o intervalo e as penalidades saem do modo e do cycle (Ledger.INTERVAL_TICKS...).
// - cycle: ticks jogados desde o último pagamento;
// - kills: abates desde que a cobrança abriu;
// - signer: quem pagou a última cobrança ("" = ele mesmo, ou ninguém);
// - lives: as vidas cobradas que ainda não valem de novo, com quantos ticks jogados faltam.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record LedgerMenuPayload(boolean open, byte mode, int cycle, int kills, String signer, List<Life> lives)
        implements CustomPacketPayload {
    public record Life(String name, int ticksLeft) {
        static final StreamCodec<ByteBuf, Life> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Life::name,
                ByteBufCodecs.VAR_INT, Life::ticksLeft,
                Life::new);
    }

    public static final Type<LedgerMenuPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "ledger_menu"));
    public static final StreamCodec<ByteBuf, LedgerMenuPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, LedgerMenuPayload::open,
            ByteBufCodecs.BYTE, LedgerMenuPayload::mode,
            ByteBufCodecs.VAR_INT, LedgerMenuPayload::cycle,
            ByteBufCodecs.VAR_INT, LedgerMenuPayload::kills,
            ByteBufCodecs.STRING_UTF8, LedgerMenuPayload::signer,
            Life.STREAM_CODEC.apply(ByteBufCodecs.list()), LedgerMenuPayload::lives,
            LedgerMenuPayload::new);

    @Override
    public Type<LedgerMenuPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (payload, context) -> LedgerScreen.receive(payload));
    }
}
