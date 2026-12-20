package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.monarca.client.BeastOrdersScreen;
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

// Servidor → cliente: abre o menu do Comando das Bestas (skill 3 do Monarca Espectral, ver BeastOrders).
// - beasts: quantas bestas dele estão em campo;
// - flags: FLAG_PASSIVE, FLAG_STAYING (paradas), FLAG_TARGET (tinha alguém na mira ao apertar), FLAG_ALLY (esse alguém
//   é aliado) e FLAG_GUARDING (estão protegendo alguém);
// - target / guarded: os nomes de quem estava na mira e de quem estão protegendo.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record BeastMenuPayload(int beasts, byte flags, Component target, Component guarded) implements CustomPacketPayload {
    public static final byte FLAG_PASSIVE = 1;
    public static final byte FLAG_STAYING = 2;
    public static final byte FLAG_TARGET = 4;
    public static final byte FLAG_ALLY = 8;
    public static final byte FLAG_GUARDING = 16;

    public static final Type<BeastMenuPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "beast_menu"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BeastMenuPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, BeastMenuPayload::beasts,
            ByteBufCodecs.BYTE, BeastMenuPayload::flags,
            ComponentSerialization.STREAM_CODEC, BeastMenuPayload::target,
            ComponentSerialization.STREAM_CODEC, BeastMenuPayload::guarded,
            BeastMenuPayload::new);

    public boolean has(byte flag) {
        return (flags & flag) != 0;
    }

    @Override
    public Type<BeastMenuPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (payload, context) -> BeastOrdersScreen.open(payload));
    }
}
