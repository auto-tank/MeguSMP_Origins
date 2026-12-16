package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.fragmentodragao.DragonClaws;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Cliente → servidor: com as garras do Fragmento de Dragão para fora, o clique de usar mirando alguém a até 4 blocos
// (ACTION_GRAB, com o id de rede do alvo que o cliente achou na mira), o clique de usar com alguém seguro (ACTION_DROP)
// ou o de ataque com alguém seguro (ACTION_THROW). O servidor confere tudo de novo (alcance, linha de visão, alvo) e
// ignora o que não valer mais.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record DragonClawPayload(byte action, int target) implements CustomPacketPayload {
    public static final Type<DragonClawPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "dragon_claw"));
    public static final StreamCodec<ByteBuf, DragonClawPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BYTE, DragonClawPayload::action,
            ByteBufCodecs.VAR_INT, DragonClawPayload::target,
            DragonClawPayload::new);

    @Override
    public Type<DragonClawPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                DragonClaws.handleAction(player, payload.action(), payload.target());
            }
        });
    }
}
