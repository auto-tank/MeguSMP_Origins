package com.drigohhh.megusmporigins.darkslayer.client;

import com.drigohhh.megusmporigins.darkslayer.IllusoryBlades;
import com.drigohhh.megusmporigins.entity.darkslayer.BladeRingEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

// O anel de Lâminas Ilusórias (BladeRingEntity): 9 adagas girando em volta do peito do dono, com a ponta para onde
// giram e um rastro curto atrás de cada uma. Abre crescendo a partir do corpo e, no fim, se desfaz. O desenho segue a
// posição do dono a cada quadro (a entidade em si só acompanha de tick em tick).
public class BladeRingRenderer extends EntityRenderer<BladeRingEntity> {
    // Quantos radianos o anel gira por tick (uma volta a cada ~1,4s)
    private static final float SPIN = 0.22f;

    public BladeRingRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public boolean shouldRender(BladeRingEntity ring, Frustum frustum, double camX, double camY, double camZ) {
        return true;
    }

    @Override
    public void render(BladeRingEntity ring, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffers, int packedLight) {
        float age = ring.level().getGameTime() - ring.startTime() + partialTick;
        float total = IllusoryBlades.RING_TICKS;
        if (age < 0 || age > total + 1) {
            return;
        }
        float opening = DarkSlayerRender.easeOut(age / BladeRingEntity.OPEN_TICKS);
        float closing = DarkSlayerRender.clamp01((total - age) / BladeRingEntity.CLOSE_TICKS);
        float visible = Math.min(opening, closing);
        if (visible <= 0.01f) {
            return;
        }

        Vec3 ringPos = ring.getPosition(partialTick);
        Entity owner = ring.level().getEntity(ring.ownerId());
        Vec3 base = owner != null ? owner.getPosition(partialTick) : ringPos;
        float height = owner != null ? owner.getBbHeight() : 1.8f;
        Vector3f center = base.subtract(ringPos).add(0.0, height * 0.55, 0.0).toVector3f();
        float radius = (float) BladeRingEntity.RADIUS * (0.35f + 0.65f * opening) * (1.0f + (1.0f - closing) * 0.35f);
        float spin = age * SPIN;

        poseStack.pushPose();
        PoseStack.Pose pose = poseStack.last();
        Matrix4f matrix = pose.pose();
        Vector3f camera = this.entityRenderDispatcher.camera.getPosition().subtract(ringPos).toVector3f();
        VertexConsumer bladeBuffer = buffers.getBuffer(DarkSlayerRender.bladeType());
        Vector3f[] positions = new Vector3f[BladeRingEntity.BLADES];
        Vector3f[] tangents = new Vector3f[BladeRingEntity.BLADES];
        for (int i = 0; i < BladeRingEntity.BLADES; i++) {
            float angle = spin + i * Mth.TWO_PI / BladeRingEntity.BLADES;
            float bob = Mth.sin(age * 0.15f + i * 1.3f) * 0.08f;
            Vector3f outward = new Vector3f(Mth.cos(angle), 0.0f, Mth.sin(angle));
            Vector3f position = new Vector3f(outward).mul(radius).add(center).add(0.0f, bob, 0.0f);
            // A ponta vai para onde ela gira, um pouco aberta para fora
            Vector3f tangent = new Vector3f(-Mth.sin(angle), 0.0f, Mth.cos(angle));
            Vector3f dir = new Vector3f(tangent).add(new Vector3f(outward).mul(0.2f)).normalize();
            positions[i] = position;
            tangents[i] = tangent;
            float size = 0.4f + 0.6f * visible;
            DarkSlayerRender.blade(pose, bladeBuffer, position, dir, DarkSlayerRender.BLADE_LENGTH * size,
                    DarkSlayerRender.BLADE_WIDTH * size * 1.6f, visible, angle * 2.0f);
        }

        VertexConsumer glow = buffers.getBuffer(DarkSlayerRender.glowType());
        for (int i = 0; i < BladeRingEntity.BLADES; i++) {
            // O rastro atrás de cada lâmina, seguindo a curva do anel
            Vector3f back = new Vector3f(tangents[i]).mul(-DarkSlayerRender.BLADE_LENGTH / 2).add(positions[i]);
            float tailAngle = spin + i * Mth.TWO_PI / BladeRingEntity.BLADES - 0.45f;
            Vector3f tail = new Vector3f(Mth.cos(tailAngle), 0.0f, Mth.sin(tailAngle)).mul(radius).add(center)
                    .add(0.0f, positions[i].y - center.y, 0.0f);
            DarkSlayerRender.ribbon(matrix, glow, back, tail, camera, 0.14f, 0.0f,
                    DarkSlayerRender.CYAN, 0.45f * visible, DarkSlayerRender.BLUE, 0.0f);
        }
        poseStack.popPose();
    }

    @Override
    public ResourceLocation getTextureLocation(BladeRingEntity ring) {
        return DarkSlayerRender.BLADE_TEXTURE;
    }
}
