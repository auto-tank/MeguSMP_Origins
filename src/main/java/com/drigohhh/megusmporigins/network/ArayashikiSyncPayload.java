package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.fragmentado.client.ArayashikiClient;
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

// Servidor → cliente: a Arayashiki do Fragmentado Evoluído como ela está (encantamentos, nome e se está desembainhada),
// para o espaço exclusivo dela ao lado da hotbar e no inventário (ver Arayashiki.sync). Vazia = não é Evoluído
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record ArayashikiSyncPayload(ItemStack blade) implements CustomPacketPayload {
    public static final Type<ArayashikiSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "arayashiki_sync"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ArayashikiSyncPayload> STREAM_CODEC =
            ItemStack.OPTIONAL_STREAM_CODEC.map(ArayashikiSyncPayload::new, ArayashikiSyncPayload::blade);

    public static void send(ServerPlayer player, ItemStack blade) {
        if (!player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, new ArayashikiSyncPayload(blade));
        }
    }

    @Override
    public Type<ArayashikiSyncPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (payload, context) -> ArayashikiClient.setBlade(payload.blade()));
    }
}
