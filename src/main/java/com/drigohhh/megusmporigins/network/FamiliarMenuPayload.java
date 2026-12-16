package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.bruxa.client.FamiliarScreen;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Servidor → cliente: abre o menu do Pacto com Familiar (skill 2 da Bruxa Coração) com o estado do gato.
// - status: um dos STATUS_* abaixo;
// - flags: FLAG_PASSIVE (modo passivo), FLAG_SITTING (sentado), FLAG_TARGET (tinha alguém na mira ao apertar) e
//   FLAG_ALLY (esse alguém é aliado);
// - catName / target: nomes como Component, para o cliente traduzir ("Gato", "Zumbi"...);
// - respawnSeconds: quanto falta para ele voltar, se está morto.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record FamiliarMenuPayload(byte status, byte flags, Component catName, Component target, int respawnSeconds)
        implements CustomPacketPayload {
    public static final byte STATUS_NONE = 0;
    public static final byte STATUS_NEARBY = 1;
    public static final byte STATUS_DEAD = 2;
    public static final byte STATUS_FAR = 3;

    public static final byte FLAG_PASSIVE = 1;
    public static final byte FLAG_SITTING = 2;
    public static final byte FLAG_TARGET = 4;
    // Quem estava na mira é um aliado: o primeiro botão vira "Proteger" em vez de "Atacar"
    public static final byte FLAG_ALLY = 8;

    public static final Type<FamiliarMenuPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "familiar_menu"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FamiliarMenuPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BYTE, FamiliarMenuPayload::status,
            ByteBufCodecs.BYTE, FamiliarMenuPayload::flags,
            ComponentSerialization.STREAM_CODEC, FamiliarMenuPayload::catName,
            ComponentSerialization.STREAM_CODEC, FamiliarMenuPayload::target,
            ByteBufCodecs.VAR_INT, FamiliarMenuPayload::respawnSeconds,
            FamiliarMenuPayload::new);

    public boolean has(byte flag) {
        return (flags & flag) != 0;
    }

    @Override
    public Type<FamiliarMenuPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (payload, context) -> FamiliarScreen.open(payload));
    }
}
