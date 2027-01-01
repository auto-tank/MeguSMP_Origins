package com.drigohhh.megusmporigins.abysswalker.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.abysswalker.HollowArena;
import com.drigohhh.megusmporigins.abysswalker.TheHollow;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;

import java.util.Random;

// O céu das arenas do Hollow Break (HollowArena): um buraco negro parado bem em cima do centro da arena, com o anel de luz
// e os braços girando devagar, estrelas, e véus de luz roxa caindo até o horizonte. É só desenho, no cliente de quem está
// lá dentro: não há bloco nem entidade, e o cubo do Ponto Zero continua com o céu do End puro.
// - O buraco fica num ponto fixo do mundo e sempre de frente para a câmera; as estrelas e os véus acompanham a câmera,
//   como um céu de verdade.
// - Com shaders (Iris), o que é desenhado na etapa do céu é repintado depois pelo shader, e shaders próprios de mods são
//   bloqueados. Por isso tudo aqui é desenhado depois das partículas, com shaders vanilla, que o Iris conhece. Nada grava
//   profundidade: a arena e quem está nela ficam na frente.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class HollowSky {
    // O disco preto: altura do centro em relação ao chão da arena e raio
    private static final double HOLE_HEIGHT = 48.0;
    private static final float HOLE_RADIUS = 11.0f;
    private static final int DISC_COLOR = 0x05020A;
    private static final int DISC_SEGMENTS = 64;
    // Nas texturas do buraco, do centro até a borda cabem tantos raios do disco
    private static final float TEXTURE_RADII = 2.4f;
    private static final float HALO_RADII = 6.0f;
    // Ticks por volta do anel e de cada camada de braços (em ritmos diferentes, eles se arrastam uns pelos outros)
    private static final int RING_PERIOD = 4800;
    private static final int SWIRL_PERIOD = 1500;
    private static final int OUTER_SWIRL_PERIOD = 2600;
    private static final float OUTER_SWIRL_SCALE = 1.14f;
    private static final int PULSE_PERIOD = 160;

    // Distância das estrelas e dos véus até a câmera: atrás de tudo o que existe na arena
    private static final float SKY_DISTANCE = 100.0f;
    private static final int STARS = 420;
    private static final int VEIL_SEGMENTS = 48;
    // Na textura dos véus, o horizonte fica a 30% da altura
    private static final float VEIL_BOTTOM = -27.0f;
    private static final float VEIL_TOP = 63.0f;
    private static final int VEIL_PERIOD = 9600;

    // O céu aparece aos poucos para quem chega
    private static final int FADE_TICKS = 40;

    private static final RenderType HALO = glow("sky_halo");
    private static final RenderType VEIL = glow("sky_veil");
    private static final RenderType STAR = glow("sky_star");
    private static final RenderType RING = glow("black_hole_ring");
    private static final RenderType SWIRL = glow("black_hole_swirl");
    // O disco é só cor, sem textura: ele precisa cobrir o que está atrás, e com o Iris os shaders de brilho só somam luz
    private static final RenderType DISC = RenderType.create("megusmp_origins_hollow_disc", DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS, 1536, false, true, RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false));

    // direção (x, y, z), tamanho, brilho, fase do piscar
    private static final float[][] STAR_FIELD = stars();

    private static int ticksInside;

    private HollowSky() {}

    // Brilho somado ao que está atrás: o preto da textura some
    private static RenderType glow(String texture) {
        ResourceLocation location = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID,
                "textures/environment/hollow/" + texture + ".png");
        return RenderType.create("megusmp_origins_hollow_" + texture, DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
                1536, false, true, RenderType.CompositeState.builder()
                        .setShaderState(RenderStateShard.RENDERTYPE_EYES_SHADER)
                        // Suavizada: as texturas são ampliadas na tela
                        .setTextureState(new RenderStateShard.TextureStateShard(location, true, false))
                        .setTransparencyState(RenderStateShard.ADDITIVE_TRANSPARENCY)
                        .setCullState(RenderStateShard.NO_CULL)
                        .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                        .createCompositeState(false));
    }

    // Sempre as mesmas estrelas, espalhadas por igual da linha do horizonte para cima
    private static float[][] stars() {
        Random random = new Random(40404L);
        float[][] field = new float[STARS][];
        for (int i = 0; i < STARS; i++) {
            float y = -0.05f + random.nextFloat() * 1.05f;
            float angle = random.nextFloat() * Mth.TWO_PI;
            float flat = Mth.sqrt(Math.max(0.0f, 1.0f - y * y));
            float rare = random.nextFloat();
            rare *= rare * rare;
            field[i] = new float[] {flat * Mth.cos(angle), y, flat * Mth.sin(angle), 0.35f + 0.75f * rare,
                    0.35f + 0.65f * random.nextFloat(), random.nextFloat() * Mth.TWO_PI};
        }
        return field;
    }

    private static boolean inArena(Minecraft minecraft, double cameraX) {
        return minecraft.level != null && TheHollow.isHollow(minecraft.level) && HollowArena.isArenaRegion(cameraX);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !inArena(minecraft, minecraft.player.getX())) {
            ticksInside = 0;
        } else if (ticksInside < FADE_TICKS && !minecraft.isPaused()) {
            ticksInside++;
        }
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ticksInside == 0) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        Vec3 camera = event.getCamera().getPosition();
        ClientLevel level = minecraft.level;
        if (level == null || !inArena(minecraft, camera.x)) {
            return;
        }
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float light = ticksInside >= FADE_TICKS ? 1.0f : Mth.clamp((ticksInside - 1 + partialTick) / FADE_TICKS, 0.0f, 1.0f);
        long time = level.getGameTime();
        PoseStack poseStack = event.getPoseStack() != null ? event.getPoseStack() : new PoseStack();
        PoseStack.Pose pose = poseStack.last();
        // Sem névoa: com a distância de renderização baixa, ela apagaria o céu
        float fogStart = RenderSystem.getShaderFogStart();
        float fogEnd = RenderSystem.getShaderFogEnd();
        RenderSystem.setShaderFogStart(Float.MAX_VALUE / 2);
        RenderSystem.setShaderFogEnd(Float.MAX_VALUE);
        try {
            veils(pose, time, partialTick, light);
            starField(pose, time, partialTick, light);
            Vec3 hole = HollowArena.center(HollowArena.slotAt(camera.x)).add(0.0, HOLE_HEIGHT, 0.0).subtract(camera);
            blackHole(pose, hole.toVector3f(), time, partialTick, light);
        } finally {
            RenderSystem.setShaderFogStart(fogStart);
            RenderSystem.setShaderFogEnd(fogEnd);
        }
    }

    // Uma volta inteira (0 a 2 pi) a cada period ticks, sem perder precisão em mundos antigos
    private static float turn(long time, float partialTick, int period) {
        return (Math.floorMod(time, period) + partialTick) / period * Mth.TWO_PI;
    }

    // ===== O buraco negro =====

    private static void blackHole(PoseStack.Pose pose, Vector3f center, long time,
                                  float partialTick, float light) {
        // De frente para a câmera. O eixo Z serve de referência porque, de dentro da arena, o buraco está sempre no alto
        Vector3f view = new Vector3f(center).normalize();
        Vector3f right = new Vector3f(view).cross(0.0f, 0.0f, 1.0f).normalize();
        Vector3f up = new Vector3f(right).cross(view).normalize();
        float pulse = 0.94f + 0.06f * Mth.sin(turn(time, partialTick, PULSE_PERIOD));
        float radius = HOLE_RADIUS * TEXTURE_RADII;
        face(pose, HALO, center, right, up, HOLE_RADIUS * HALO_RADII, 0.0f, light * pulse);
        disc(pose, center, right, up, light);
        face(pose, SWIRL, center, right, up, radius * OUTER_SWIRL_SCALE,
                turn(time, partialTick, OUTER_SWIRL_PERIOD) + 2.0f, light * 0.6f);
        face(pose, SWIRL, center, right, up, radius, turn(time, partialTick, SWIRL_PERIOD), light * 0.9f);
        face(pose, RING, center, right, up, radius, turn(time, partialTick, RING_PERIOD), light * pulse);
        // De novo por cima, mais fraco: com shaders, uma passada só fica acinzentada
        face(pose, RING, center, right, up, radius, turn(time, partialTick, RING_PERIOD), light * 0.55f);
    }

    // O miolo cheio e uma beirada fina que some, escondida debaixo do anel
    private static void disc(PoseStack.Pose pose, Vector3f center, Vector3f right, Vector3f up, float light) {
        BufferBuilder buffer = begin(DISC);
        int solid = FastColor.ARGB32.color(Math.round(light * 255), DISC_COLOR);
        int clear = FastColor.ARGB32.color(0, DISC_COLOR);
        float inner = HOLE_RADIUS * 0.985f;
        float outer = HOLE_RADIUS * 1.03f;
        for (int i = 0; i < DISC_SEGMENTS; i++) {
            float from = Mth.TWO_PI * i / DISC_SEGMENTS;
            float to = Mth.TWO_PI * (i + 1) / DISC_SEGMENTS;
            Vector3f a = around(right, up, from);
            Vector3f b = around(right, up, to);
            point(pose, buffer, center, a, 0.0f, solid);
            point(pose, buffer, center, a, inner, solid);
            point(pose, buffer, center, b, inner, solid);
            point(pose, buffer, center, b, 0.0f, solid);
            point(pose, buffer, center, a, inner, solid);
            point(pose, buffer, center, a, outer, clear);
            point(pose, buffer, center, b, outer, clear);
            point(pose, buffer, center, b, inner, solid);
        }
        DISC.draw(buffer.buildOrThrow());
    }

    private static Vector3f around(Vector3f right, Vector3f up, float angle) {
        return new Vector3f(right).mul(Mth.cos(angle)).add(new Vector3f(up).mul(Mth.sin(angle)));
    }

    private static void point(PoseStack.Pose pose, VertexConsumer buffer, Vector3f center, Vector3f dir, float distance,
                              int color) {
        buffer.addVertex(pose, center.x + dir.x * distance, center.y + dir.y * distance, center.z + dir.z * distance)
                .setColor(color);
    }

    // Um quadrado com a textura inteira, girado em volta do próprio centro
    private static void face(PoseStack.Pose pose, RenderType type, Vector3f center,
                             Vector3f right, Vector3f up, float half, float angle, float light) {
        BufferBuilder buffer = begin(type);
        float cos = Mth.cos(angle) * half;
        float sin = Mth.sin(angle) * half;
        Vector3f a = new Vector3f(right).mul(cos).add(new Vector3f(up).mul(sin));
        Vector3f b = new Vector3f(up).mul(cos).sub(new Vector3f(right).mul(sin));
        vertex(pose, buffer, center.x - a.x - b.x, center.y - a.y - b.y, center.z - a.z - b.z, 0.0f, 1.0f, light);
        vertex(pose, buffer, center.x + a.x - b.x, center.y + a.y - b.y, center.z + a.z - b.z, 1.0f, 1.0f, light);
        vertex(pose, buffer, center.x + a.x + b.x, center.y + a.y + b.y, center.z + a.z + b.z, 1.0f, 0.0f, light);
        vertex(pose, buffer, center.x - a.x + b.x, center.y - a.y + b.y, center.z - a.z + b.z, 0.0f, 0.0f, light);
        type.draw(buffer.buildOrThrow());
    }

    // ===== O resto do céu =====

    private static void starField(PoseStack.Pose pose, long time, float partialTick,
                                  float light) {
        BufferBuilder buffer = begin(STAR);
        float twinkle = turn(time, partialTick, 120);
        for (float[] star : STAR_FIELD) {
            Vector3f view = new Vector3f(star[0], star[1], star[2]);
            Vector3f right = new Vector3f(-star[2], 0.0f, star[0]);
            if (right.lengthSquared() < 1.0E-4f) {
                continue;
            }
            right.normalize(star[3]);
            Vector3f up = new Vector3f(right).cross(view);
            view.mul(SKY_DISTANCE);
            float shine = light * star[4] * (0.8f + 0.2f * Mth.sin(twinkle + star[5]));
            vertex(pose, buffer, view.x - right.x - up.x, view.y - right.y - up.y, view.z - right.z - up.z, 0.0f, 1.0f, shine);
            vertex(pose, buffer, view.x + right.x - up.x, view.y + right.y - up.y, view.z + right.z - up.z, 1.0f, 1.0f, shine);
            vertex(pose, buffer, view.x + right.x + up.x, view.y + right.y + up.y, view.z + right.z + up.z, 1.0f, 0.0f, shine);
            vertex(pose, buffer, view.x - right.x + up.x, view.y - right.y + up.y, view.z - right.z + up.z, 0.0f, 0.0f, shine);
        }
        STAR.draw(buffer.buildOrThrow());
    }

    // Duas camadas de véus correndo em sentidos contrários: onde se cruzam, a luz parece ondular
    private static void veils(PoseStack.Pose pose, long time, float partialTick,
                              float light) {
        BufferBuilder buffer = begin(VEIL);
        float drift = turn(time, partialTick, VEIL_PERIOD) / Mth.TWO_PI;
        veil(pose, buffer, 2, drift, light * 0.75f);
        veil(pose, buffer, 3, 0.4f - drift, light * 0.45f);
        VEIL.draw(buffer.buildOrThrow());
    }

    // repeats: quantas vezes a textura dá a volta no horizonte
    private static void veil(PoseStack.Pose pose, VertexConsumer buffer, int repeats, float shift, float light) {
        for (int i = 0; i < VEIL_SEGMENTS; i++) {
            float from = (float) i / VEIL_SEGMENTS;
            float to = (float) (i + 1) / VEIL_SEGMENTS;
            float x0 = Mth.cos(from * Mth.TWO_PI) * SKY_DISTANCE;
            float z0 = Mth.sin(from * Mth.TWO_PI) * SKY_DISTANCE;
            float x1 = Mth.cos(to * Mth.TWO_PI) * SKY_DISTANCE;
            float z1 = Mth.sin(to * Mth.TWO_PI) * SKY_DISTANCE;
            float u0 = from * repeats + shift;
            float u1 = to * repeats + shift;
            vertex(pose, buffer, x0, VEIL_BOTTOM, z0, u0, 1.0f, light);
            vertex(pose, buffer, x1, VEIL_BOTTOM, z1, u1, 1.0f, light);
            vertex(pose, buffer, x1, VEIL_TOP, z1, u1, 0.0f, light);
            vertex(pose, buffer, x0, VEIL_TOP, z0, u0, 0.0f, light);
        }
    }

    // Direto para a tela, sem o bufferSource do jogo: com shaders, o Iris troca ele por um em que endBatch(tipo) não faz nada,
    // e o que é desenhado depois das partículas nunca aparece
    private static BufferBuilder begin(RenderType type) {
        return Tesselator.getInstance().begin(type.mode(), type.format());
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer buffer, float x, float y, float z, float u, float v,
                               float light) {
        buffer.addVertex(pose, x, y, z)
                .setColor(light, light, light, 1.0f)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose, 0.0f, 1.0f, 0.0f);
    }
}
