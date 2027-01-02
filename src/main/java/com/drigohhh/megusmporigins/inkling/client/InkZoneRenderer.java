package com.drigohhh.megusmporigins.inkling.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.inkling.client.InkZoneView.Cell;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

// Desenha as áreas de tinta (InkZoneView) por cima do chão, depois das entidades: a malha pronta de cada uma e, por cima,
// os pingos que estão crescendo ou sumindo. Usa o desenho de entidade (RenderType.entityCutoutNoCull): com sombreadores
// (Iris), a tinta recebe a luz e a sombra como qualquer bicho.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class InkZoneRenderer {
    public static final ResourceLocation INK = MeguSMPOrigins.id("textures/entity/inkling/ink.png");
    private static final int DROP_POINTS = 12;
    private static final float DROP_RADIUS = 0.74f;
    private static final float FLOW = 0.0011f;

    private InkZoneRenderer() {}

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || InkZoneView.all().isEmpty()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) {
            return;
        }
        float time = InkZoneView.ticks() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        RenderType type = RenderType.entityCutoutNoCull(INK);
        VertexConsumer ink = buffers.getBuffer(type);
        for (InkZoneView zone : InkZoneView.all()) {
            if (!event.getFrustum().isVisible(new AABB(zone.center).inflate(26.0, 40.0, 26.0))) {
                continue;
            }
            poseStack.pushPose();
            poseStack.translate(zone.center.getX() - camera.x, zone.center.getY() - camera.y, zone.center.getZ() - camera.z);
            zone.mesh.draw(poseStack.last(), ink, (time * FLOW) % 1.0f);
            for (Long2ObjectMap.Entry<Cell> entry : zone.loose.long2ObjectEntrySet()) {
                drawDrop(poseStack.last(), ink, level, zone.center, entry.getLongKey(), entry.getValue(), time);
            }
            poseStack.popPose();
        }
        buffers.endBatch(type);
    }

    // Um pingo: uma gota redonda e irregular, no meio da coluna
    private static void drawDrop(PoseStack.Pose pose, VertexConsumer ink, ClientLevel level, BlockPos center, long column,
                                 Cell cell, float time) {
        float size = Mth.clamp(cell.size(time), 0.0f, 1.0f);
        if (size <= 0.02f) {
            return;
        }
        size = Mth.sqrt(size) * DROP_RADIUS;
        BlockPos pos = new BlockPos(ChunkPos.getX(column), cell.y, ChunkPos.getZ(column));
        float x = pos.getX() - center.getX() + 0.5f;
        float z = pos.getZ() - center.getZ() + 0.5f;
        float y = cell.y - center.getY() + InkZoneMesh.top(level, pos) + InkZoneMesh.LIFT * 1.2f;
        int light = LevelRenderer.getLightColor(level, pos.above());
        for (int i = 0; i < DROP_POINTS; i += 2) {
            vertex(pose, ink, x, y, z, light);
            for (int j = i + 2; j >= i; j--) {
                float angle = (j % DROP_POINTS) * Mth.TWO_PI / DROP_POINTS;
                float dx = Mth.cos(angle);
                float dz = Mth.sin(angle);
                float radius = size * (0.78f + 0.3f * InkZoneMesh.noise(x + dx * 2.0f, z + dz * 2.0f));
                vertex(pose, ink, x + dx * radius, y, z + dz * radius, light);
            }
        }
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer ink, float x, float y, float z, int light) {
        ink.addVertex(pose, x, y, z).setColor(255, 255, 255, 255).setUv(x / InkZoneMesh.TILE, z / InkZoneMesh.TILE)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0.0f, 1.0f, 0.0f);
    }
}
