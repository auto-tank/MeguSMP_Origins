package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.abysswalker.RiftwalkHud;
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

// Servidor → cliente: a canalização do Riftwalk começou (true) ou acabou (false: fenda aberta, interrompida ou solta cedo)
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record RiftwalkHudPayload(boolean channeling) implements CustomPacketPayload {
    public static final Type<RiftwalkHudPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "riftwalk_hud"));
    public static final StreamCodec<ByteBuf, RiftwalkHudPayload> STREAM_CODEC =
            ByteBufCodecs.BOOL.map(RiftwalkHudPayload::new, RiftwalkHudPayload::channeling);

    public static void send(ServerPlayer player, boolean channeling) {
        if (!player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, new RiftwalkHudPayload(channeling));
        }
    }

    @Override
    public Type<RiftwalkHudPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC,
                (payload, context) -> RiftwalkHud.set(payload.channeling()));
    }
}
