package com.drigohhh.drismp.voidwalker.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

// Céu do The Hollow, desenhado no lugar do céu do vanilla (hook renderSky do NeoForge): uma esfera em volta da câmera
// com roxo escuro no alto, um brilho roxo em faixas logo abaixo do horizonte (em volta das bordas do chão, como uma
// aurora subindo do vazio) e preto embaixo, com estrelas espalhadas. Sem sol, lua nem nuvens.
// A malha é montada uma vez e fica guardada na placa de vídeo, como as estrelas do vanilla.
public class HollowEffects extends DimensionSpecialEffects {
    // Precisa caber dentro do alcance de desenho mesmo com a menor distância de renderização (2 chunks = 128 blocos)
    private static final float RADIUS = 60;
    private static final float STAR_RADIUS = 58;
    private static final int SEGMENTS = 180;
    // Anéis da esfera, em graus de elevação; mais apertados perto do horizonte, onde fica o brilho
    private static final float[] RINGS = {-90, -60, -40, -30, -25, -20, -15, -10, -5, 0, 4, 8, 12, 16, 20, 25, 30, 40, 55, 70, 90};
    private static final int STARS = 900;

    private static final Vector3f ZENITH = new Vector3f(0.07f, 0.02f, 0.12f);
    private static final Vector3f HORIZON = new Vector3f(0.13f, 0.04f, 0.21f);
    private static final Vector3f NADIR = new Vector3f(0, 0, 0);
    private static final Vector3f GLOW = new Vector3f(0.62f, 0.16f, 0.95f);

    private VertexBuffer skyBuffer;

    public HollowEffects() {
        super(Float.NaN, false, SkyType.NONE, false, false);
    }

    @Override
    public boolean renderSky(ClientLevel level, int ticks, float partialTick, Matrix4f modelViewMatrix, Camera camera,
                             Matrix4f projectionMatrix, boolean isFoggy, Runnable setupFog) {
        FogType fog = camera.getFluidInCamera();
        if (fog == FogType.LAVA || fog == FogType.POWDER_SNOW) {
            return true;
        }
        if (this.skyBuffer == null) {
            this.skyBuffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
            this.skyBuffer.bind();
            this.skyBuffer.upload(buildSky());
            VertexBuffer.unbind();
        }

        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        this.skyBuffer.bind();
        this.skyBuffer.drawWithShader(modelViewMatrix, projectionMatrix, GameRenderer.getPositionColorShader());
        VertexBuffer.unbind();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        return true;
    }

    @Override
    public Vec3 getBrightnessDependentFogColor(Vec3 fogColor, float brightness) {
        return fogColor;
    }

    @Override
    public boolean isFoggyAt(int x, int y) {
        return false;
    }

    private static MeshData buildSky() {
        BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (int ring = 0; ring < RINGS.length - 1; ring++) {
            for (int segment = 0; segment < SEGMENTS; segment++) {
                double from = 2 * Math.PI * segment / SEGMENTS;
                double to = 2 * Math.PI * (segment + 1) / SEGMENTS;
                skyVertex(builder, from, RINGS[ring]);
                skyVertex(builder, to, RINGS[ring]);
                skyVertex(builder, to, RINGS[ring + 1]);
                skyVertex(builder, from, RINGS[ring + 1]);
            }
        }
        addStars(builder);
        return builder.buildOrThrow();
    }

    private static void skyVertex(BufferBuilder builder, double azimuth, float elevation) {
        double radians = Math.toRadians(elevation);
        Vector3f color = skyColor(azimuth, elevation);
        builder.addVertex((float) (RADIUS * Math.cos(radians) * Math.cos(azimuth)), (float) (RADIUS * Math.sin(radians)),
                        (float) (RADIUS * Math.cos(radians) * Math.sin(azimuth)))
                .setColor(color.x, color.y, color.z, 1);
    }

    // Degradê de fundo (roxo escuro em cima, preto embaixo) mais o brilho em faixas em volta do horizonte
    private static Vector3f skyColor(double azimuth, float elevation) {
        Vector3f color = elevation >= 0
                ? new Vector3f(HORIZON).lerp(ZENITH, (float) Math.sqrt(elevation / 90f))
                : new Vector3f(HORIZON).lerp(NADIR, Math.min(1, -elevation / 30f));

        // Força de cada faixa e até onde ela sobe variam ao redor do horizonte, como cortinas de aurora
        double strength = 0.5 + 0.22 * Math.sin(3 * azimuth + 1.3) + 0.18 * Math.sin(7 * azimuth + 0.4)
                + 0.12 * Math.sin(17 * azimuth + 2.1) + 0.08 * Math.sin(31 * azimuth + 0.9);
        strength = Mth.clamp(strength, 0, 1);
        strength *= strength;
        double top = 6 + 22 * (0.5 + 0.5 * Math.sin(5 * azimuth + 2.0)) * (0.6 + 0.4 * strength);

        double profile;
        if (elevation < -28 || elevation > top) {
            profile = 0;
        } else if (elevation < -6) {
            double t = (elevation + 28) / 22;
            profile = t * t * (3 - 2 * t);
        } else {
            profile = Math.pow(1 - (elevation + 6) / (top + 6), 1.6);
        }

        color.add(new Vector3f(GLOW).mul((float) (strength * profile * 0.85)));
        return color.set(Math.min(1, color.x), Math.min(1, color.y), Math.min(1, color.z));
    }

    // Mesmo jeito das estrelas do vanilla: quadradinhos virados para a câmera em pontos aleatórios da esfera
    private static void addStars(BufferBuilder builder) {
        RandomSource random = RandomSource.create(20251016L);
        for (int i = 0; i < STARS; i++) {
            Vector3f direction = new Vector3f(random.nextFloat() * 2 - 1, random.nextFloat() * 2 - 1, random.nextFloat() * 2 - 1);
            float lengthSquared = direction.lengthSquared();
            if (lengthSquared <= 0.01f || lengthSquared >= 1) {
                continue;
            }
            Vector3f center = direction.normalize(STAR_RADIUS);
            float size = 0.08f + random.nextFloat() * 0.08f;
            float brightness = 0.45f + random.nextFloat() * 0.55f;
            float lilac = random.nextFloat() * 0.25f;
            float red = brightness * (1 - lilac * 0.4f);
            float green = brightness * (1 - lilac);
            Quaternionf rotation = new Quaternionf().rotateTo(new Vector3f(0, 0, -1), center)
                    .rotateZ(random.nextFloat() * (float) Math.PI * 2);
            builder.addVertex(new Vector3f(center).add(new Vector3f(size, -size, 0).rotate(rotation))).setColor(red, green, brightness, 1);
            builder.addVertex(new Vector3f(center).add(new Vector3f(size, size, 0).rotate(rotation))).setColor(red, green, brightness, 1);
            builder.addVertex(new Vector3f(center).add(new Vector3f(-size, size, 0).rotate(rotation))).setColor(red, green, brightness, 1);
            builder.addVertex(new Vector3f(center).add(new Vector3f(-size, -size, 0).rotate(rotation))).setColor(red, green, brightness, 1);
        }
    }
}
