package com.drigohhh.megusmporigins.minhoca.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.item.minhoca.CatalystItem;
import com.drigohhh.megusmporigins.minhoca.CosmicWorm;
import com.drigohhh.megusmporigins.minhoca.WormForm;
import com.drigohhh.megusmporigins.network.CatalystSyncPayload;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.List;

// O alcance dos catalisadores, que só a dona vê (o servidor só manda a lista para ela): uma parede fraca com uma grade na
// borda dos chunks, perto de quem olha. Aparece na forma Espacial ou com um catalisador na mão, para saber onde ele vai
// cobrir. Azul = valendo; amarelo = ainda estabilizando; vermelho = dormindo (passou do limite).
// Desenhado direto na tela, como o SlamMarker, para aparecer com shaders.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class CatalystRange {
    private static final int ACTIVE = 0x8C8CFF;
    private static final int WAITING = 0xE8C34A;
    private static final int SLEEPING = 0xD05050;
    // Até onde, a partir da câmera, a parede é desenhada (e o quanto ela sobe e desce)
    private static final float VIEW = 56.0f;
    private static final int HEIGHT = 16;
    private static final int CELL = 4;
    private static final float LINE = 0.05f;
    // Menos que isso os shaders cortam o fundo em riscos
    private static final float FILL_ALPHA = 0.2f;
    private static final float LINE_ALPHA = 0.75f;

    private static List<CatalystSyncPayload.Shown> catalysts = List.of();

    private CatalystRange() {}

    public static void set(List<CatalystSyncPayload.Shown> list) {
        catalysts = list;
    }

    static void forget() {
        catalysts = List.of();
    }

    private static boolean wantsToSee(LocalPlayer me) {
        return CosmicWorm.isForm(me, WormForm.SPATIAL) || CosmicWorm.isWorm(me)
                && (me.getMainHandItem().getItem() instanceof CatalystItem || me.getOffhandItem().getItem() instanceof CatalystItem);
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer me = minecraft.player;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || catalysts.isEmpty() || me == null
                || minecraft.options.hideGui || !wantsToSee(me)) {
            return;
        }
        Vec3 camera = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack() != null ? event.getPoseStack() : new PoseStack();
        RenderType type = RenderType.debugQuads();
        BufferBuilder buffer = Tesselator.getInstance().begin(type.mode(), type.format());
        for (CatalystSyncPayload.Shown catalyst : catalysts) {
            if (catalyst.dimension().equals(me.level().dimension().location())) {
                border(buffer, poseStack.last(), catalyst, camera, me.level().getGameTime());
            }
        }
        // null = nenhuma parede perto
        MeshData mesh = buffer.build();
        if (mesh != null) {
            type.draw(mesh);
        }
    }

    private static void border(BufferBuilder buffer, PoseStack.Pose pose, CatalystSyncPayload.Shown catalyst, Vec3 camera,
                               long now) {
        int color = now < catalyst.readyAt() ? WAITING : catalyst.active() ? ACTIVE : SLEEPING;
        ChunkPos center = new ChunkPos(catalyst.pos());
        int minX = new ChunkPos(center.x - catalyst.radius(), center.z).getMinBlockX();
        int maxX = new ChunkPos(center.x + catalyst.radius(), center.z).getMaxBlockX() + 1;
        int minZ = new ChunkPos(center.x, center.z - catalyst.radius()).getMinBlockZ();
        int maxZ = new ChunkPos(center.x, center.z + catalyst.radius()).getMaxBlockZ() + 1;
        // A altura acompanha quem olha, de 4 em 4 blocos, para a grade não escorregar
        int bottom = Mth.floor(camera.y / CELL) * CELL - HEIGHT;
        wall(buffer, pose, camera, true, minX, minZ, maxZ, bottom, color);
        wall(buffer, pose, camera, true, maxX, minZ, maxZ, bottom, color);
        wall(buffer, pose, camera, false, minZ, minX, maxX, bottom, color);
        wall(buffer, pose, camera, false, maxZ, minX, maxX, bottom, color);
    }

    // Uma parede num x (fixedX = false: num z), do from ao to no outro eixo, só a parte perto da câmera
    private static void wall(BufferBuilder buffer, PoseStack.Pose pose, Vec3 camera, boolean fixedX, int at, int from, int to,
                             int bottom, int color) {
        double side = fixedX ? camera.x : camera.z;
        double along = fixedX ? camera.z : camera.x;
        float away = (float) (at - side);
        if (Math.abs(away) > VIEW) {
            return;
        }
        int start = Math.max(from, Mth.floor((along - VIEW) / CELL) * CELL);
        int end = Math.min(to, Mth.ceil((along + VIEW) / CELL) * CELL);
        if (start >= end) {
            return;
        }
        float a = (float) (start - along);
        float b = (float) (end - along);
        float low = (float) (bottom - camera.y);
        float high = low + HEIGHT * 2 + CELL;
        quad(buffer, pose, fixedX, away, a, b, low, high, color, FILL_ALPHA);
        for (int i = start; i <= end; i += CELL) {
            float line = (float) (i - along);
            quad(buffer, pose, fixedX, away, line - LINE, line + LINE, low, high, color, LINE_ALPHA);
        }
        for (float y = low; y <= high + 0.01f; y += CELL) {
            quad(buffer, pose, fixedX, away, a, b, y - LINE, y + LINE, color, LINE_ALPHA);
        }
    }

    private static void quad(BufferBuilder buffer, PoseStack.Pose pose, boolean fixedX, float at, float from, float to,
                             float low, float high, int rgb, float alpha) {
        int color = Math.round(alpha * 255.0f) << 24 | rgb;
        vertex(buffer, pose, fixedX, at, from, low, color);
        vertex(buffer, pose, fixedX, at, to, low, color);
        vertex(buffer, pose, fixedX, at, to, high, color);
        vertex(buffer, pose, fixedX, at, from, high, color);
    }

    private static void vertex(BufferBuilder buffer, PoseStack.Pose pose, boolean fixedX, float at, float along, float y, int color) {
        buffer.addVertex(pose, fixedX ? at : along, y, fixedX ? along : at).setColor(color);
    }
}
