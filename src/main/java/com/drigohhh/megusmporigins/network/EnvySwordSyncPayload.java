package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.superiorum.client.EnvySwordClient;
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

// Servidor → cliente: a Espada da Inveja do Superior Um como ela está (encantamentos e nome da bigorna), para o espaço
// exclusivo dela ao lado da hotbar e no inventário mostrar a katana certa (ver EnvySword.sync)
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record EnvySwordSyncPayload(ItemStack sword) implements CustomPacketPayload {
    public static final Type<EnvySwordSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "envy_sword_sync"));
    public static final StreamCodec<RegistryFriendlyByteBuf, EnvySwordSyncPayload> STREAM_CODEC =
            ItemStack.OPTIONAL_STREAM_CODEC.map(EnvySwordSyncPayload::new, EnvySwordSyncPayload::sword);

    public static void send(ServerPlayer player, ItemStack sword) {
        if (!player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, new EnvySwordSyncPayload(sword));
        }
    }

    @Override
    public Type<EnvySwordSyncPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (payload, context) -> EnvySwordClient.setSheathed(payload.sword()));
    }
}
