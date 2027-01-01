package com.drigohhh.megusmporigins.abysswalker;

import com.drigohhh.megusmporigins.util.ParticleBatch;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

// Desenho de uma fenda: elipse em pé feita só de partículas, enviadas pelo servidor.
// Usado pela fenda do Riftwalk (RiftPortalEntity) e pelo portal fixo do Ponto Zero do The Hollow.
public final class RiftParticles {
    // Meia largura e meia altura da elipse: 2 blocos de largura por 3 de altura
    public static final double RADIUS_X = 1.0;
    public static final double RADIUS_Y = 1.5;
    private static final int RIM_POINTS = 24;
    private static final int VOID_POINTS = 4;

    private static final ParticleOptions RIM_DUST = new DustParticleOptions(new Vector3f(0.55f, 0.2f, 0.95f), 1.3f);
    private static final ParticleOptions VOID_DUST = new DustParticleOptions(new Vector3f(0.06f, 0.0f, 0.12f), 2.0f);

    private RiftParticles() {}

    // Ponto no plano da fenda: "side" ao longo da largura (perpendicular a quem olha pela yaw), "up" na altura
    public static Vec3 pointOnPlane(Vec3 center, float yaw, double side, double up) {
        double radians = Math.toRadians(yaw);
        return new Vec3(center.x + side * Math.cos(radians), center.y + up, center.z + side * Math.sin(radians));
    }

    // Um tick da fenda aberta. "scale" de 0 a 1 é o tamanho (para abrir e fechar), "tick" faz a borda girar.
    public static void draw(ServerLevel level, Vec3 center, float yaw, double scale, long tick, RandomSource random) {
        double spin = tick * 0.06;

        ParticleBatch batch = new ParticleBatch(level);
        // Borda girando
        for (int i = 0; i < RIM_POINTS; i++) {
            double angle = spin + 2 * Math.PI * i / RIM_POINTS;
            Vec3 point = pointOnPlane(center, yaw, RADIUS_X * scale * Math.cos(angle), RADIUS_Y * scale * Math.sin(angle));
            batch.add(RIM_DUST, point.x, point.y, point.z, 1, 0, 0, 0, 0);
        }

        // Miolo escuro: o vazio do outro lado
        for (int i = 0; i < VOID_POINTS; i++) {
            double angle = random.nextDouble() * 2 * Math.PI;
            double radius = Math.sqrt(random.nextDouble()) * 0.85 * scale;
            Vec3 point = pointOnPlane(center, yaw, RADIUS_X * radius * Math.cos(angle), RADIUS_Y * radius * Math.sin(angle));
            batch.add(VOID_DUST, point.x, point.y, point.z, 1, 0, 0, 0, 0);
        }

        // Partículas de portal sendo puxadas da borda para o centro. Com contagem 0, o "deslocamento" vira o vetor
        // de onde a partícula de portal do vanilla nasce até o ponto para onde ela converge.
        for (int i = 0; i < 2; i++) {
            double angle = random.nextDouble() * 2 * Math.PI;
            Vec3 rim = pointOnPlane(center, yaw, RADIUS_X * scale * Math.cos(angle), RADIUS_Y * scale * Math.sin(angle));
            batch.add(ParticleTypes.PORTAL, center.x, center.y, center.z, 0,
                    rim.x - center.x, rim.y - center.y, rim.z - center.z, 1.0);
        }

        if (tick % 3 == 0) {
            double angle = random.nextDouble() * 2 * Math.PI;
            Vec3 rim = pointOnPlane(center, yaw, RADIUS_X * scale * Math.cos(angle), RADIUS_Y * scale * Math.sin(angle));
            batch.add(ParticleTypes.REVERSE_PORTAL, rim.x, rim.y, rim.z, 1, 0.05, 0.05, 0.05, 0.02);
        }
        batch.send();
    }

    // A fenda se fecha puxando tudo para o centro
    public static void collapse(ServerLevel level, Vec3 center, float yaw) {
        ParticleBatch batch = new ParticleBatch(level);
        for (int i = 0; i < 20; i++) {
            double angle = 2 * Math.PI * i / 20;
            Vec3 rim = pointOnPlane(center, yaw, RADIUS_X * Math.cos(angle), RADIUS_Y * Math.sin(angle));
            batch.add(ParticleTypes.PORTAL, center.x, center.y, center.z, 0,
                    rim.x - center.x, rim.y - center.y, rim.z - center.z, 1.0);
        }
        batch.add(ParticleTypes.SMOKE, center.x, center.y, center.z, 10, 0.2, 0.4, 0.2, 0.01);
        batch.send();
    }
}
