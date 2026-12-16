package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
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

// Servidor → cliente: a fase de um relógio de skill (ver SkillClocks). phase = NONE desliga aquele relógio.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record SkillClockPayload(byte clock, byte phase, long endGameTime, int totalTicks) implements CustomPacketPayload {
    public static final Type<SkillClockPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "skill_clock"));
    public static final StreamCodec<ByteBuf, SkillClockPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BYTE, SkillClockPayload::clock,
            ByteBufCodecs.BYTE, SkillClockPayload::phase,
            ByteBufCodecs.VAR_LONG, SkillClockPayload::endGameTime,
            ByteBufCodecs.VAR_INT, SkillClockPayload::totalTicks,
            SkillClockPayload::new);

    public static void send(ServerPlayer player, SkillClock clock, byte phase, long endGameTime, int totalTicks) {
        if (!player.hasDisconnected()) {
            PacketDistributor.sendToPlayer(player, new SkillClockPayload((byte) clock.ordinal(), phase, endGameTime, totalTicks));
        }
    }

    @Override
    public Type<SkillClockPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, (payload, context) -> SkillClocks.set(
                SkillClock.byIndex(payload.clock()), payload.phase(), payload.endGameTime(), payload.totalTicks()));
    }
}
