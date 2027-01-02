package com.drigohhh.megusmporigins.weaponmaster.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.weaponmaster.Irreverence;
import com.drigohhh.megusmporigins.weaponmaster.Rendezvous;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

// A mira do Irreverence and Opposition: parado no ar, ele (e só ele) vê no chão o círculo do impacto, no lugar e do
// tamanho certos (Irreverence.landing), branco com contorno preto. Some quando ele começa a cair.
// Desenhado direto na tela, sem o bufferSource do jogo: com shaders, o Iris não desenharia nada depois das partículas.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class SlamMarker {
    // Não é o branco máximo: com shaders, o brilho dele vaza para o contorno, que fica marrom em vez de preto
    private static final int WHITE = 0xD4D4D4;
    private static final int BLACK = 0x000000;
    private static final int SEGMENTS = 64;
    // Acima do chão, para não se misturar com ele
    private static final float LIFT = 0.06f;
    // A borda branca e o contorno preto dela, dos dois lados
    private static final float EDGE = 0.12f;
    private static final float OUTLINE = 0.09f;
    private static final float DOT = 0.3f;

    private SlamMarker() {}

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || me == null || minecraft.options.hideGui
                || !Rendezvous.isLeaping(me)) {
            return;
        }
        Vec3 center = Irreverence.landing(me, Irreverence.aim(me)).subtract(event.getCamera().getPosition());
        PoseStack poseStack = event.getPoseStack() != null ? event.getPoseStack() : new PoseStack();
        poseStack.pushPose();
        poseStack.translate(center.x, center.y + LIFT, center.z);
        RenderType type = RenderType.debugQuads();
        BufferBuilder buffer = Tesselator.getInstance().begin(type.mode(), type.format());
        // De fora para dentro: a borda com o contorno, o fundo fraco (menos que isso, os shaders o cortam em riscos) e o
        // ponto onde ele cai
        PoseStack.Pose pose = poseStack.last();
        float radius = (float) Irreverence.RADIUS;
        float edge = radius - OUTLINE;
        float inside = edge - EDGE - OUTLINE;
        ring(buffer, pose, edge, radius, BLACK, 1.0f);
        ring(buffer, pose, edge - EDGE, edge, WHITE, 1.0f);
        ring(buffer, pose, inside, edge - EDGE, BLACK, 1.0f);
        ring(buffer, pose, DOT, inside, WHITE, 0.2f);
        ring(buffer, pose, DOT - OUTLINE, DOT, BLACK, 1.0f);
        ring(buffer, pose, 0.0f, DOT - OUTLINE, WHITE, 1.0f);
        type.draw(buffer.buildOrThrow());
        poseStack.popPose();
    }

    // Um anel deitado
    private static void ring(BufferBuilder buffer, PoseStack.Pose pose, float inner, float outer, int rgb, float alpha) {
        for (int i = 0; i < SEGMENTS; i++) {
            float from = Mth.TWO_PI * i / SEGMENTS;
            float to = Mth.TWO_PI * (i + 1) / SEGMENTS;
            vertex(buffer, pose, inner, from, rgb, alpha);
            vertex(buffer, pose, outer, from, rgb, alpha);
            vertex(buffer, pose, outer, to, rgb, alpha);
            vertex(buffer, pose, inner, to, rgb, alpha);
        }
    }

    private static void vertex(BufferBuilder buffer, PoseStack.Pose pose, float radius, float angle, int rgb, float alpha) {
        buffer.addVertex(pose, Mth.cos(angle) * radius, 0.0f, Mth.sin(angle) * radius)
                .setColor(Math.round(alpha * 255.0f) << 24 | rgb);
    }
}
