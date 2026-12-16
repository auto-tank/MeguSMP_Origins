package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.skyborn.client.SkybornFx;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

// Servidor → quem está perto: um efeito da Skyborn que acontece num ponto e só existe no desenho (SkybornFx): a tremida
// de câmera, a onda de choque, o pilar de fogo branco, a explosão de luz, o brilho dos raios e os portais do Ultimato.
// size é o tamanho do efeito (a força, no caso da tremida).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record SkybornFxPayload(byte kind, double x, double y, double z, float size) implements CustomPacketPayload {
    public static final byte SHAKE = 0;
    public static final byte SHOCKWAVE = 1;
    public static final byte PILLAR = 2;
    public static final byte LIGHT_BURST = 3;
    // O brilho dourado em volta de um raio do Lamento: do ponto até size blocos acima (a nuvem)
    public static final byte BOLT_GLOW = 4;
    // Um portal de luz dourada do Ultimato, de size blocos de raio, virado para quem está preso na bolha mais perto
    public static final byte PORTAL = 5;

    public static final Type<SkybornFxPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "skyborn_fx"));
    public static final StreamCodec<ByteBuf, SkybornFxPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BYTE, SkybornFxPayload::kind,
            ByteBufCodecs.DOUBLE, SkybornFxPayload::x,
            ByteBufCodecs.DOUBLE, SkybornFxPayload::y,
            ByteBufCodecs.DOUBLE, SkybornFxPayload::z,
            ByteBufCodecs.FLOAT, SkybornFxPayload::size,
            SkybornFxPayload::new);

    // Para todos a até radius blocos do ponto
    public static void send(ServerLevel level, byte kind, Vec3 pos, float size, double radius) {
        PacketDistributor.sendToPlayersNear(level, null, pos.x, pos.y, pos.z, radius,
                new SkybornFxPayload(kind, pos.x, pos.y, pos.z, size));
    }

    @Override
    public Type<SkybornFxPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC,
                (payload, context) -> SkybornFx.spawn(payload.kind(), new Vec3(payload.x(), payload.y(), payload.z()),
                        payload.size()));
    }
}
