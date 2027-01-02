package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.monarca.client.MimicryClient;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Servidor → cliente: a Mimicry do Monarca Evoluído como ela está (encantamentos e nome), para o espaço exclusivo dela ao
// lado da hotbar e no inventário (ver Mimicry.sync). Vazia = fora do Spectral Mist
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record MimicrySyncPayload(ItemStack blade) implements CustomPacketPayload {
    public static final Type<MimicrySyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "mimicry_sync"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MimicrySyncPayload> STREAM_CODEC =
            ItemStack.OPTIONAL_STREAM_CODEC.map(MimicrySyncPayload::new, MimicrySyncPayload::blade);

    public static void send(ServerPlayer player, ItemStack blade) {
        if (!player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, new MimicrySyncPayload(blade));
        }
    }

    @Override
    public Type<MimicrySyncPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (payload, context) -> MimicryClient.setBlade(payload.blade()));
    }
}
