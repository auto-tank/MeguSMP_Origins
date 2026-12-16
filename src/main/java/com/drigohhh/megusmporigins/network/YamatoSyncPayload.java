package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.darkslayer.client.YamatoClient;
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

// Servidor → cliente: a Yamato do Dark Slayer como ela está (encantamentos e nome da bigorna), para o espaço exclusivo
// dela ao lado da hotbar e no inventário mostrar a katana certa (ver Yamato.sync)
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record YamatoSyncPayload(ItemStack yamato) implements CustomPacketPayload {
    public static final Type<YamatoSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "yamato_sync"));
    public static final StreamCodec<RegistryFriendlyByteBuf, YamatoSyncPayload> STREAM_CODEC =
            ItemStack.OPTIONAL_STREAM_CODEC.map(YamatoSyncPayload::new, YamatoSyncPayload::yamato);

    public static void send(ServerPlayer player, ItemStack yamato) {
        if (!player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, new YamatoSyncPayload(yamato));
        }
    }

    @Override
    public Type<YamatoSyncPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (payload, context) -> YamatoClient.setSheathed(payload.yamato()));
    }
}
