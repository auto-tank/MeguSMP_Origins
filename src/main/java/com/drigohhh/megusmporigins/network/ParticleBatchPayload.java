package com.drigohhh.megusmporigins.network;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

// Servidor → quem está perto: muitos pontos de partícula de uma vez (ver util/ParticleBatch, que o monta e manda). Cada
// grupo são os pontos da mesma partícula, com os mesmos números do sendParticles; os pontos vão como distâncias até a
// origem, em 12 bytes cada (o pacote do vanilla leva uns 60 por ponto).
// O cliente passa cada ponto pelo mesmo caminho do pacote do vanilla, então o desenho, o limite de distância e a opção de
// partículas do jogo valem igual.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public record ParticleBatchPayload(boolean far, Vec3 origin, List<Group> groups) implements CustomPacketPayload {
    public record Group(ParticleOptions particle, int count, float dx, float dy, float dz, float speed, float[] points) {}

    public static final Type<ParticleBatchPayload> TYPE = new Type<>(MeguSMPOrigins.id("particle_batch"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ParticleBatchPayload> STREAM_CODEC =
            StreamCodec.of(ParticleBatchPayload::write, ParticleBatchPayload::read);

    private static void write(RegistryFriendlyByteBuf buffer, ParticleBatchPayload payload) {
        buffer.writeBoolean(payload.far);
        buffer.writeVec3(payload.origin);
        buffer.writeVarInt(payload.groups.size());
        for (Group group : payload.groups) {
            ParticleTypes.STREAM_CODEC.encode(buffer, group.particle);
            buffer.writeVarInt(group.count);
            buffer.writeFloat(group.dx);
            buffer.writeFloat(group.dy);
            buffer.writeFloat(group.dz);
            buffer.writeFloat(group.speed);
            buffer.writeVarInt(group.points.length / 3);
            for (float coordinate : group.points) {
                buffer.writeFloat(coordinate);
            }
        }
    }

    private static ParticleBatchPayload read(RegistryFriendlyByteBuf buffer) {
        boolean far = buffer.readBoolean();
        Vec3 origin = buffer.readVec3();
        int size = buffer.readVarInt();
        List<Group> groups = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            ParticleOptions particle = ParticleTypes.STREAM_CODEC.decode(buffer);
            int count = buffer.readVarInt();
            float dx = buffer.readFloat();
            float dy = buffer.readFloat();
            float dz = buffer.readFloat();
            float speed = buffer.readFloat();
            float[] points = new float[buffer.readVarInt() * 3];
            for (int j = 0; j < points.length; j++) {
                points[j] = buffer.readFloat();
            }
            groups.add(new Group(particle, count, dx, dy, dz, speed, points));
        }
        return new ParticleBatchPayload(far, origin, groups);
    }

    @Override
    public Type<ParticleBatchPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, STREAM_CODEC, ParticleBatchPayload::handle);
    }

    private static void handle(ParticleBatchPayload payload, IPayloadContext context) {
        if (!(context.listener() instanceof ClientGamePacketListener listener)) {
            return;
        }
        for (Group group : payload.groups) {
            for (int i = 0; i < group.points.length; i += 3) {
                new ClientboundLevelParticlesPacket(group.particle, payload.far, payload.origin.x + group.points[i],
                        payload.origin.y + group.points[i + 1], payload.origin.z + group.points[i + 2],
                        group.dx, group.dy, group.dz, group.speed, group.count).handle(listener);
            }
        }
    }
}
