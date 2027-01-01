package com.drigohhh.megusmporigins.util;

import com.drigohhh.megusmporigins.network.ParticleBatchPayload;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Os desenhos feitos de muitas partículas (anéis, rastros, fendas, esferas) num pacote só. O ServerLevel.sendParticles
// manda um pacote por ponto para cada jogador perto, e um desenho a cada tick virava centenas de pacotes por segundo.
// Uso: new ParticleBatch(level), um add por ponto (os mesmos números, na mesma ordem, do sendParticles) e um send no fim.
// Para um ponto só, o sendParticles continua bom.
public final class ParticleBatch {
    // O alcance do sendParticles comum do vanilla
    private static final double NORMAL_RANGE = 32.0;

    private record Look(ParticleOptions particle, int count, float dx, float dy, float dz, float speed) {}

    private final ServerLevel level;
    private final double range;
    private final boolean far;
    private final Map<Look, FloatArrayList> points = new LinkedHashMap<>();
    private Vec3 origin;
    private AABB bounds;

    public ParticleBatch(ServerLevel level) {
        this(level, NORMAL_RANGE, false);
    }

    private ParticleBatch(ServerLevel level, double range, boolean far) {
        this.level = level;
        this.range = range;
        this.far = far;
    }

    // Visto até range blocos, mesmo passando dos 32 do vanilla e com as partículas do jogo no mínimo
    public static ParticleBatch far(ServerLevel level, double range) {
        return new ParticleBatch(level, range, true);
    }

    public void add(ParticleOptions particle, double x, double y, double z, int count, double dx, double dy, double dz,
                    double speed) {
        if (this.origin == null) {
            this.origin = new Vec3(x, y, z);
            this.bounds = new AABB(x, y, z, x, y, z);
        } else {
            this.bounds = this.bounds.minmax(new AABB(x, y, z, x, y, z));
        }
        FloatArrayList list = this.points.computeIfAbsent(
                new Look(particle, count, (float) dx, (float) dy, (float) dz, (float) speed), look -> new FloatArrayList());
        list.add((float) (x - this.origin.x));
        list.add((float) (y - this.origin.y));
        list.add((float) (z - this.origin.z));
    }

    // Para quem está a até range blocos de alguma parte do desenho
    public void send() {
        if (this.origin == null) {
            return;
        }
        ParticleBatchPayload payload = null;
        for (ServerPlayer player : this.level.players()) {
            if (this.bounds.distanceToSqr(player.position()) > this.range * this.range) {
                continue;
            }
            if (payload == null) {
                payload = payload();
            }
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    private ParticleBatchPayload payload() {
        List<ParticleBatchPayload.Group> groups = new ArrayList<>(this.points.size());
        this.points.forEach((look, list) -> groups.add(new ParticleBatchPayload.Group(look.particle, look.count,
                look.dx, look.dy, look.dz, look.speed, list.toFloatArray())));
        return new ParticleBatchPayload(this.far, this.origin, groups);
    }
}
