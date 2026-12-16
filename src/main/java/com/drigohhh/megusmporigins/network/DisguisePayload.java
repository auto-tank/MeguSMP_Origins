package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.phantomfantasia.PoltergeistDisguise;
import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import javax.annotation.Nullable;

// Servidor → clientes: o disfarce do Poltergeist de um jogador (PoltergeistDisguise), ou nenhum (etiqueta vazia).
// Vai para ele e para quem o enxerga, e de novo para cada um que passa a enxergá-lo.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record DisguisePayload(int entityId, CompoundTag disguise) implements CustomPacketPayload {
    public static final Type<DisguisePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "poltergeist_disguise"));
    public static final StreamCodec<ByteBuf, DisguisePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, DisguisePayload::entityId,
            ByteBufCodecs.COMPOUND_TAG, DisguisePayload::disguise,
            DisguisePayload::new);

    public static DisguisePayload of(ServerPlayer player, @Nullable PoltergeistDisguise.Disguise disguise) {
        return new DisguisePayload(player.getId(), disguise == null ? new CompoundTag() : disguise.toTag());
    }

    public static void broadcast(ServerPlayer player, @Nullable PoltergeistDisguise.Disguise disguise) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, of(player, disguise));
    }

    public static void send(ServerPlayer to, ServerPlayer player, @Nullable PoltergeistDisguise.Disguise disguise) {
        PacketDistributor.sendToPlayer(to, of(player, disguise));
    }

    @Override
    public Type<DisguisePayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (payload, context) -> {
            PoltergeistDisguise.setClient(payload.entityId(), PoltergeistDisguise.Disguise.fromTag(payload.disguise()));
            // A hitbox e os olhos mudam junto
            Entity entity = context.player().level().getEntity(payload.entityId());
            if (entity != null) {
                entity.refreshDimensions();
            }
        });
    }
}
