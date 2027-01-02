package com.drigohhh.megusmporigins.minhoca.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.minhoca.CosmicWorm;
import com.drigohhh.megusmporigins.minhoca.DesertForm;
import com.drigohhh.megusmporigins.minhoca.WormStage;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;

// A vista da Deserta dentro da terra. O jogo não desenha as faces entre dois blocos, então de dentro da pedra se vê tudo o
// que é oco (cavernas, salas, minas), a qualquer distância: um raio-x. Aqui ele vira um sentido de minhoca: só até 7 blocos
// (12 no nível 10), e dali para a frente é só terra escura.
// É uma bola escura em volta da câmera, em cascas cada vez mais fechadas, e não a névoa do jogo: os shaders trocam a
// névoa pela deles. Com a cabeça numa caverna (ou na superfície) a bola some e a vista volta ao normal.
// Dentro dela há grãos da terra em volta, na cor do bloco onde estão (a do mapa) e presos ao mundo: passam por quem cava,
// e sem eles a tela escura não mostraria se a minhoca anda nem para onde.
// O contorno do bloco mirado some enquanto isso: seria sempre o do bloco onde a câmera está, e furaria a bola.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class EarthVeil {
    private static final float NEAR = 7.0f;
    private static final float FAR = 12.0f;
    private static final int EARTH = 0x17100A;
    // Cada casca: a que parte do alcance ela fica e o quanto tampa o que está depois dela
    private static final float[][] SHELLS = {{1.0f, 1.0f}, {0.85f, 0.6f}, {0.7f, 0.45f}, {0.55f, 0.3f}, {0.4f, 0.2f}};
    private static final int RINGS = 12;
    private static final int SLICES = 20;
    private static final float FADE = 0.2f;
    // Os grãos: até 5 blocos da câmera (mais longe as cascas já os apagam), um em cada 3 blocos
    private static final int GRAIN_REACH = 5;
    private static final int GRAIN_CHANCE = 3;
    private static final float GRAIN_SHADE = 0.45f;

    private static float strength;
    private static float lastStrength;

    private EarthVeil() {}

    private static boolean isBuried(Minecraft minecraft) {
        LocalPlayer me = minecraft.player;
        Camera camera = minecraft.gameRenderer.getMainCamera();
        if (me == null || minecraft.level == null || !WormMotion.isInsideEarth() || !CosmicWorm.isBurrowed(me)) {
            return false;
        }
        BlockPos pos = camera.getBlockPosition();
        BlockState state = minecraft.level.getBlockState(pos);
        return DesertForm.isSolid(minecraft.level, pos, state);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        lastStrength = strength;
        strength = Mth.clamp(strength + (isBuried(Minecraft.getInstance()) ? FADE : -FADE), 0.0f, 1.0f);
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || me == null || strength <= 0 && lastStrength <= 0) {
            return;
        }
        float shown = Mth.lerp(event.getPartialTick().getGameTimeDeltaPartialTick(false), lastStrength, strength);
        // Ao entrar, a bola vem fechando de longe, em vez de clarear (os shaders cortam o que é quase transparente)
        float range = (WormStage.of(me) >= 2 ? FAR : NEAR) * (1.0f + 3.0f * (1.0f - shown));
        PoseStack poseStack = event.getPoseStack() != null ? event.getPoseStack() : new PoseStack();
        RenderType type = RenderType.debugQuads();
        // Os grãos antes das cascas: as que ficam na frente de um grão o escurecem, e o longe some sozinho
        if (strength > 0) {
            BufferBuilder grains = Tesselator.getInstance().begin(type.mode(), type.format());
            grains(grains, poseStack.last(), me.level(), event.getCamera());
            MeshData mesh = grains.build();
            if (mesh != null) {
                type.draw(mesh);
            }
        }
        // De fora para dentro: cada casca escurece as de trás
        for (float[] shell : SHELLS) {
            BufferBuilder buffer = Tesselator.getInstance().begin(type.mode(), type.format());
            sphere(buffer, poseStack.last(), range * shell[0], Math.round(shell[1] * 255.0f) << 24 | EARTH);
            type.draw(buffer.buildOrThrow());
        }
    }

    @SubscribeEvent
    public static void onHighlight(RenderHighlightEvent.Block event) {
        if (strength > 0) {
            event.setCanceled(true);
        }
    }

    private static void grains(BufferBuilder buffer, PoseStack.Pose pose, Level level, Camera camera) {
        Vec3 eye = camera.getPosition();
        Vector3f left = camera.getLeftVector();
        Vector3f up = camera.getUpVector();
        BlockPos center = camera.getBlockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-GRAIN_REACH, -GRAIN_REACH, -GRAIN_REACH),
                center.offset(GRAIN_REACH, GRAIN_REACH, GRAIN_REACH))) {
            // O sorteio sai da posição: o mesmo bloco tem sempre o mesmo grão
            long seed = Mth.getSeed(pos);
            if (Math.floorMod(seed, GRAIN_CHANCE) != 0) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (!DesertForm.isSolid(level, pos, state)) {
                continue;
            }
            float x = (float) (pos.getX() + bits(seed, 8) - eye.x);
            float y = (float) (pos.getY() + bits(seed, 16) - eye.y);
            float z = (float) (pos.getZ() + bits(seed, 24) - eye.z);
            if (x * x + y * y + z * z < 1.0f) {
                continue;
            }
            float size = 0.02f + 0.05f * bits(seed, 32);
            int color = state.getMapColor(level, pos).col;
            float shade = GRAIN_SHADE * (0.7f + 0.6f * bits(seed, 40));
            color = 0xFF000000 | shade(color >> 16, shade) << 16 | shade(color >> 8, shade) << 8 | shade(color, shade);
            for (int corner = 0; corner < 4; corner++) {
                float across = corner == 0 || corner == 3 ? size : -size;
                float above = corner < 2 ? size : -size;
                buffer.addVertex(pose, x + left.x() * across + up.x() * above, y + left.y() * across + up.y() * above,
                        z + left.z() * across + up.z() * above).setColor(color);
            }
        }
    }

    private static float bits(long seed, int shift) {
        return (seed >> shift & 0xFF) / 255.0f;
    }

    private static int shade(int channel, float shade) {
        return Math.min(255, Math.round((channel & 0xFF) * shade));
    }

    private static void sphere(BufferBuilder buffer, PoseStack.Pose pose, float radius, int color) {
        for (int ring = 0; ring < RINGS; ring++) {
            float top = Mth.PI * ring / RINGS;
            float bottom = Mth.PI * (ring + 1) / RINGS;
            for (int slice = 0; slice < SLICES; slice++) {
                float from = Mth.TWO_PI * slice / SLICES;
                float to = Mth.TWO_PI * (slice + 1) / SLICES;
                vertex(buffer, pose, radius, top, from, color);
                vertex(buffer, pose, radius, bottom, from, color);
                vertex(buffer, pose, radius, bottom, to, color);
                vertex(buffer, pose, radius, top, to, color);
            }
        }
    }

    private static void vertex(BufferBuilder buffer, PoseStack.Pose pose, float radius, float down, float around, int color) {
        float flat = Mth.sin(down) * radius;
        buffer.addVertex(pose, Mth.cos(around) * flat, Mth.cos(down) * radius, Mth.sin(around) * flat).setColor(color);
    }
}
