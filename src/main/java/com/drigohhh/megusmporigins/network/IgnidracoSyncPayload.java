package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.elderdragon.IgnidracoView;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Servidor → cliente: o espaço exclusivo da Ignidraco (ver Ignidraco). Vai a lança como ela está (encantamentos, nome e
// o dano do nível; vazia = não é Chooser), onde ela está e, cravada, o gameTime em que ela volta sozinha (a janela do
// puxão).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record IgnidracoSyncPayload(ItemStack spear, byte state, long stuckUntil) implements CustomPacketPayload {
    public static final byte HOME = 0;
    public static final byte IN_HAND = 1;
    public static final byte THROWN = 2;
    public static final byte STUCK = 3;

    public static final Type<IgnidracoSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "ignidraco_sync"));
    public static final StreamCodec<RegistryFriendlyByteBuf, IgnidracoSyncPayload> STREAM_CODEC = StreamCodec.composite(
            ItemStack.OPTIONAL_STREAM_CODEC, IgnidracoSyncPayload::spear,
            ByteBufCodecs.BYTE, IgnidracoSyncPayload::state,
            ByteBufCodecs.VAR_LONG, IgnidracoSyncPayload::stuckUntil,
            IgnidracoSyncPayload::new);

    public static void send(ServerPlayer player, ItemStack spear, byte state, long stuckUntil) {
        if (!player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, new IgnidracoSyncPayload(spear, state, stuckUntil));
        }
    }

    @Override
    public Type<IgnidracoSyncPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC,
                (payload, context) -> IgnidracoView.set(payload.spear(), payload.state(), payload.stuckUntil()));
    }
}
