package com.drigohhh.megusmporigins.skyborn.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.darkslayer.client.DarkSlayerRender;
import com.drigohhh.megusmporigins.entity.skyborn.StormCloudEntity;
import com.drigohhh.megusmporigins.entity.skyborn.UltimatumBubbleEntity;
import com.drigohhh.megusmporigins.network.SkybornFxPayload;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

// Os efeitos da Skyborn que só existem no desenho, mandados pelo servidor (SkybornFxPayload), em brilhos somados (os
// mesmos do Dark Slayer, DarkSlayerRender):
// - SHOCKWAVE: um anel de luz branca e dourada que se abre pelo chão até size blocos e some;
// - PILLAR: uma coluna de fogo branco que sobe até size blocos e se desfaz;
// - LIGHT_BURST: a explosão de luz: uma esfera branca que se abre e some, com raios dourados para fora;
// - BOLT_GLOW: o brilho dourado em volta de um raio do Lamento (do chão até a nuvem) e o clarão no chão;
// - PORTAL: um portal de luz dourada do Ultimato, abrindo e fechando, virado para quem está preso na bolha mais perto;
// - SHAKE: a tremida de câmera, bem leve (no máximo MAX_SHAKE graus), mais fraca quanto mais longe, e curta.
// E o céu escurecendo debaixo da nuvem do Lamento (StormCloudEntity): a cor da névoa e do horizonte vai escurecendo aos
// poucos e clareia num instante a cada raio.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class SkybornFx {
    public static final int WHITE = 0xFFFFFF;
    public static final int GOLD = 0xFFD36B;
    public static final int WARM = 0xFFF1C9;

    private static final int SHOCKWAVE_TICKS = 18;
    private static final int PILLAR_TICKS = 30;
    private static final int BURST_TICKS = 16;
    private static final int BOLT_TICKS = 8;
    private static final int PORTAL_TICKS = 12;
    private static final float STORM_DARKNESS = 0.6f;
    private static final float STORM_EASE = 0.04f;
    private static final int SHAKE_TICKS = 12;
    private static final float MAX_SHAKE = 1.2f;
    private static final double SHAKE_RANGE = 40.0;
    private static final int RING_SEGMENTS = 48;
    private static final int BURST_RAYS = 14;

    private static final class Effect {
        final byte kind;
        final Vec3 pos;
        final float size;
        final int duration;
        final long seed;
        int age;

        Effect(byte kind, Vec3 pos, float size, int duration, long seed) {
            this.kind = kind;
            this.pos = pos;
            this.size = size;
            this.duration = duration;
            this.seed = seed;
        }
    }

    private static final List<Effect> EFFECTS = new ArrayList<>();
    // As tremidas em andamento: a força de cada uma (já com a distância) e quantos ticks já passaram
    private static final List<float[]> SHAKES = new ArrayList<>();
    // O quanto o céu está escurecido agora (vai até STORM_DARKNESS debaixo da nuvem) e o clarão do último raio
    private static float stormDarkness;
    private static float stormFlash;

    private SkybornFx() {}

    public static void spawn(byte kind, Vec3 pos, float size) {
        Minecraft minecraft = Minecraft.getInstance();
        long seed = minecraft.level != null ? minecraft.level.random.nextLong() : 0L;
        switch (kind) {
            case SkybornFxPayload.SHAKE -> shake(pos, size);
            case SkybornFxPayload.SHOCKWAVE -> EFFECTS.add(new Effect(kind, pos, size, SHOCKWAVE_TICKS, seed));
            case SkybornFxPayload.PILLAR -> EFFECTS.add(new Effect(kind, pos, size, PILLAR_TICKS, seed));
            case SkybornFxPayload.LIGHT_BURST -> EFFECTS.add(new Effect(kind, pos, size, BURST_TICKS, seed));
            case SkybornFxPayload.BOLT_GLOW -> EFFECTS.add(new Effect(kind, pos, size, BOLT_TICKS, seed));
            case SkybornFxPayload.PORTAL -> EFFECTS.add(new Effect(kind, pos, size, PORTAL_TICKS, seed));
            default -> {
            }
        }
    }

    // A tremida de câmera, mais fraca quanto mais longe (size é a força perto do ponto, até 1)
    public static void shake(Vec3 pos, float strength) {
        Player me = Minecraft.getInstance().player;
        if (me == null) {
            return;
        }
        double falloff = 1.0 - me.position().distanceTo(pos) / SHAKE_RANGE;
        if (falloff > 0.0) {
            SHAKES.add(new float[]{(float) (Math.min(1.0f, strength) * falloff), 0.0f});
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (Minecraft.getInstance().isPaused()) {
            return;
        }
        for (Iterator<Effect> it = EFFECTS.iterator(); it.hasNext(); ) {
            Effect effect = it.next();
            if (++effect.age >= effect.duration) {
                it.remove();
            }
        }
        SHAKES.removeIf(shake -> ++shake[1] >= SHAKE_TICKS);
        tickStorm();
    }

    // ===== O céu escurecendo =====

    // Debaixo de uma nuvem do Lamento (dentro do raio dela e abaixo dela), o céu vai escurecendo; fora, clareia
    private static void tickStorm() {
        Minecraft minecraft = Minecraft.getInstance();
        float target = 0.0f;
        float flash = 0.0f;
        if (minecraft.level != null && minecraft.player != null) {
            Vec3 eye = minecraft.gameRenderer.getMainCamera().getPosition();
            for (Entity entity : minecraft.level.entitiesForRendering()) {
                if (!(entity instanceof StormCloudEntity cloud) || eye.y > cloud.getY()) {
                    continue;
                }
                double dx = eye.x - cloud.getX();
                double dz = eye.z - cloud.getZ();
                if (dx * dx + dz * dz > cloud.radius() * cloud.radius()) {
                    continue;
                }
                target = Math.max(target, cloud.isFading() ? 0.0f : STORM_DARKNESS);
                flash = Math.max(flash, 1.0f - (cloud.tickCount - cloud.flashTime) / 6.0f);
            }
        }
        stormDarkness += (target - stormDarkness) * STORM_EASE;
        stormFlash = Math.max(0.0f, flash);
    }

    @SubscribeEvent
    public static void onFogColor(ViewportEvent.ComputeFogColor event) {
        if (stormDarkness < 0.005f) {
            return;
        }
        float keep = 1.0f - stormDarkness * (1.0f - stormFlash);
        event.setRed(event.getRed() * keep);
        event.setGreen(event.getGreen() * keep);
        event.setBlue(event.getBlue() * keep);
    }

    // ===== A tremida =====

    @SubscribeEvent
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (SHAKES.isEmpty()) {
            return;
        }
        float partial = (float) event.getPartialTick();
        float amount = 0.0f;
        for (float[] shake : SHAKES) {
            float t = (shake[1] + partial) / SHAKE_TICKS;
            amount += shake[0] * (1.0f - t) * (1.0f - t);
        }
        amount = Math.min(1.0f, amount) * MAX_SHAKE;
        Player me = Minecraft.getInstance().player;
        float time = (me != null ? me.tickCount : 0) + partial;
        event.setPitch(event.getPitch() + Mth.sin(time * 2.9f) * amount);
        event.setYaw(event.getYaw() + Mth.cos(time * 2.3f) * amount * 0.7f);
        event.setRoll(event.getRoll() + Mth.sin(time * 3.7f) * amount * 0.5f);
    }

    // ===== O desenho =====

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || EFFECTS.isEmpty()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack() != null ? event.getPoseStack() : new PoseStack();
        Matrix4f matrix = poseStack.last().pose();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        RenderType type = DarkSlayerRender.glowType();
        VertexConsumer buffer = buffers.getBuffer(type);
        Vector3f eye = new Vector3f();
        for (Effect effect : EFFECTS) {
            float t = (effect.age + partial) / effect.duration;
            Vector3f center = relative(effect.pos, camera);
            switch (effect.kind) {
                case SkybornFxPayload.SHOCKWAVE -> shockwave(matrix, buffer, center, effect.size, t);
                case SkybornFxPayload.PILLAR -> pillar(matrix, buffer, center, eye, effect.size, t);
                case SkybornFxPayload.BOLT_GLOW -> boltGlow(matrix, buffer, center, eye, effect.size, t);
                case SkybornFxPayload.PORTAL -> portal(matrix, buffer, center, effect.pos, camera, effect.size, t);
                default -> burst(matrix, buffer, center, eye, effect.size, t, effect.seed);
            }
        }
        buffers.endBatch(type);
    }

    public static Vector3f relative(Vec3 pos, Vec3 camera) {
        return new Vector3f((float) (pos.x - camera.x), (float) (pos.y - camera.y), (float) (pos.z - camera.z));
    }

    // O anel abrindo pelo chão: a borda branca por fora, o dourado se apagando por dentro
    public static void shockwave(Matrix4f matrix, VertexConsumer buffer, Vector3f center, float size, float t) {
        float radius = size * DarkSlayerRender.easeOut(t);
        float inner = radius * 0.78f;
        float alpha = (1.0f - t) * 0.9f;
        Vector3f ground = new Vector3f(center).add(0.0f, 0.12f, 0.0f);
        for (int i = 0; i < RING_SEGMENTS; i++) {
            float a0 = Mth.TWO_PI * i / RING_SEGMENTS;
            float a1 = Mth.TWO_PI * (i + 1) / RING_SEGMENTS;
            Vector3f o0 = ringPoint(ground, radius, a0);
            Vector3f o1 = ringPoint(ground, radius, a1);
            Vector3f i0 = ringPoint(ground, inner, a0);
            Vector3f i1 = ringPoint(ground, inner, a1);
            DarkSlayerRender.quad(matrix, buffer, i0, o0, o1, i1, GOLD, 0.0f, WHITE, alpha, WHITE, alpha, GOLD, 0.0f);
        }
    }

    private static Vector3f ringPoint(Vector3f center, float radius, float angle) {
        return new Vector3f(center).add(Mth.cos(angle) * radius, 0.0f, Mth.sin(angle) * radius);
    }

    // A coluna: sobe depressa, fica e afina até sumir; o miolo branco e o brilho dourado em volta
    public static void pillar(Matrix4f matrix, VertexConsumer buffer, Vector3f base, Vector3f eye, float height, float t) {
        float grow = DarkSlayerRender.easeOut(Math.min(1.0f, t * 3.0f));
        float fade = t < 0.5f ? 1.0f : 1.0f - (t - 0.5f) * 2.0f;
        Vector3f top = new Vector3f(base).add(0.0f, height * grow, 0.0f);
        float width = 2.6f * fade + 0.2f;
        DarkSlayerRender.ribbon(matrix, buffer, base, top, eye, width * 1.8f, width * 0.6f, GOLD, 0.35f * fade, GOLD, 0.0f);
        DarkSlayerRender.ribbon(matrix, buffer, base, top, eye, width, width * 0.3f, WHITE, 0.9f * fade, WARM, 0.0f);
    }

    // A explosão de luz: a esfera branca abrindo e se apagando, com raios dourados para fora
    public static void burst(Matrix4f matrix, VertexConsumer buffer, Vector3f center, Vector3f eye, float size, float t,
                             long seed) {
        float radius = size * DarkSlayerRender.easeOut(t);
        float alpha = (1.0f - t);
        DarkSlayerRender.sphere(matrix, buffer, center, radius * 0.6f, 10, 16, WHITE, alpha * 0.8f);
        DarkSlayerRender.sphere(matrix, buffer, center, radius, 10, 16, GOLD, alpha * 0.3f);
        RandomSource random = RandomSource.create(seed);
        for (int i = 0; i < BURST_RAYS; i++) {
            Vector3f dir = new Vector3f((float) random.nextGaussian(), (float) random.nextGaussian(),
                    (float) random.nextGaussian()).normalize();
            Vector3f tip = new Vector3f(dir).mul(radius * 1.8f).add(center);
            DarkSlayerRender.ribbon(matrix, buffer, center, tip, eye, 0.9f * alpha, 0.0f, WHITE, alpha, GOLD, 0.0f);
        }
    }

    // O brilho dourado em volta do raio, do chão até a nuvem, e o clarão branco no chão
    public static void boltGlow(Matrix4f matrix, VertexConsumer buffer, Vector3f ground, Vector3f eye, float height,
                                float t) {
        float alpha = 1.0f - t;
        Vector3f top = new Vector3f(ground).add(0.0f, height, 0.0f);
        DarkSlayerRender.ribbon(matrix, buffer, ground, top, eye, 3.2f * alpha, 1.5f * alpha, GOLD, 0.45f * alpha, GOLD,
                0.1f * alpha);
        DarkSlayerRender.ribbon(matrix, buffer, ground, top, eye, 0.8f, 0.5f, WARM, 0.6f * alpha, WHITE, 0.2f * alpha);
        DarkSlayerRender.sphere(matrix, buffer, ground, 2.2f * (0.6f + 0.4f * t), 8, 12, WHITE, 0.7f * alpha);
    }

    // O portal de luz: um anel dourado que abre depressa, fica e fecha se apagando, com o miolo claro, virado para o
    // preso na bolha mais perto (ou para a câmera, sem bolha)
    public static void portal(Matrix4f matrix, VertexConsumer buffer, Vector3f center, Vec3 world, Vec3 camera, float size,
                              float t) {
        Vec3 facing = camera.subtract(world);
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null) {
            double best = Double.MAX_VALUE;
            for (UltimatumBubbleEntity bubble : minecraft.level.getEntitiesOfClass(UltimatumBubbleEntity.class,
                    new AABB(world, world).inflate(8.0))) {
                Entity trapped = bubble.trapped();
                if (trapped != null) {
                    Vec3 to = trapped.position().add(0.0, trapped.getBbHeight() * 0.5, 0.0).subtract(world);
                    if (to.lengthSqr() < best) {
                        best = to.lengthSqr();
                        facing = to;
                    }
                }
            }
        }
        Vector3f normal = new Vector3f((float) facing.x, (float) facing.y, (float) facing.z);
        if (normal.lengthSquared() < 1.0E-6f) {
            return;
        }
        normal.normalize();
        Vector3f reference = Math.abs(normal.y) > 0.95f ? new Vector3f(1.0f, 0.0f, 0.0f) : new Vector3f(0.0f, 1.0f, 0.0f);
        Vector3f u = new Vector3f(normal).cross(reference).normalize();
        Vector3f v = new Vector3f(u).cross(normal).normalize();
        float open = t < 0.25f ? DarkSlayerRender.easeOut(t / 0.25f) : 1.0f - (t - 0.25f) / 0.75f * 0.35f;
        float alpha = t < 0.6f ? 1.0f : 1.0f - (t - 0.6f) / 0.4f;
        float outer = size * open;
        float inner = outer * 0.72f;
        for (int i = 0; i < RING_SEGMENTS; i++) {
            float a0 = Mth.TWO_PI * i / RING_SEGMENTS;
            float a1 = Mth.TWO_PI * (i + 1) / RING_SEGMENTS;
            Vector3f o0 = discPoint(center, u, v, outer, a0);
            Vector3f o1 = discPoint(center, u, v, outer, a1);
            Vector3f i0 = discPoint(center, u, v, inner, a0);
            Vector3f i1 = discPoint(center, u, v, inner, a1);
            DarkSlayerRender.quad(matrix, buffer, i0, o0, o1, i1, WARM, 0.9f * alpha, GOLD, 0.25f * alpha,
                    GOLD, 0.25f * alpha, WARM, 0.9f * alpha);
            DarkSlayerRender.quad(matrix, buffer, center, i0, i1, center, WHITE, 0.35f * alpha, WARM, 0.15f * alpha,
                    WARM, 0.15f * alpha, WHITE, 0.35f * alpha);
        }
    }

    private static Vector3f discPoint(Vector3f center, Vector3f u, Vector3f v, float radius, float angle) {
        return new Vector3f(u).mul(Mth.cos(angle) * radius).add(new Vector3f(v).mul(Mth.sin(angle) * radius)).add(center);
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        EFFECTS.clear();
        SHAKES.clear();
        stormDarkness = 0.0f;
        stormFlash = 0.0f;
    }
}
