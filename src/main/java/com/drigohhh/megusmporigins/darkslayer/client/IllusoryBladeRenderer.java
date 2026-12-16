package com.drigohhh.megusmporigins.darkslayer.client;

import com.drigohhh.megusmporigins.entity.darkslayer.IllusoryBladeEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

// A Lâmina Ilusória arremessada (IllusoryBladeEntity): a adaga azul se materializando no ombro, voando com um rastro de
// brilho, cravada (presa ao corpo do alvo, pulsando enquanto ele está marcado) e se desfazendo
public class IllusoryBladeRenderer extends EntityRenderer<IllusoryBladeEntity> {
    public IllusoryBladeRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(IllusoryBladeEntity blade, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffers, int packedLight) {
        byte state = blade.state();
        float stateAge = blade.clientStateAge() + partialTick;
        Vec3 bladePos = blade.getPosition(partialTick);
        Vec3 dir = blade.dir();
        Vec3 center = Vec3.ZERO;
        float scale = 1.0f;
        float brightness = 1.0f;
        float roll = blade.getId() * 0.7f;

        switch (state) {
            case IllusoryBladeEntity.HOVER -> {
                // Surge do nada: cresce, acende e treme um pouco, apontando para o alvo
                float grow = DarkSlayerRender.easeOut((blade.tickCount + partialTick) / IllusoryBladeEntity.HOVER_TICKS);
                scale = 0.3f + 0.7f * grow;
                brightness = grow;
                float shake = 0.015f * (1.0f - grow);
                center = new Vec3(Mth.sin((blade.tickCount + partialTick) * 7.0f) * shake, 0.0, 0.0);
                roll += (1.0f - grow) * 3.0f;
            }
            case IllusoryBladeEntity.STUCK_ENTITY -> {
                Entity target = blade.level().getEntity(blade.stuckTargetId());
                if (target instanceof LivingEntity living) {
                    double yaw = Math.toRadians(Mth.rotLerp(partialTick, living.yBodyRotO, living.yBodyRot));
                    Vec3 offset = blade.stuckOffset().yRot((float) -yaw);
                    dir = dir.yRot((float) -yaw);
                    center = living.getPosition(partialTick).add(offset).subtract(bladePos);
                }
                // Cravada, pulsando como uma marca
                brightness = 0.7f + 0.3f * Mth.sin(stateAge * 0.3f);
            }
            case IllusoryBladeEntity.STUCK_BLOCK -> brightness = 0.75f + 0.25f * Mth.sin(stateAge * 0.4f);
            case IllusoryBladeEntity.FADING -> {
                float left = 1.0f - DarkSlayerRender.clamp01(stateAge / IllusoryBladeEntity.FADE_TICKS);
                brightness = left;
                scale = 1.0f + (1.0f - left) * 0.25f;
            }
            default -> {
            }
        }
        if (brightness <= 0.01f) {
            return;
        }

        poseStack.pushPose();
        Vector3f c = center.toVector3f();
        Vector3f d = dir.toVector3f();
        // A ponta fica no ponto cravado; o desenho é pelo centro da lâmina
        VertexConsumer bladeBuffer = buffers.getBuffer(DarkSlayerRender.bladeType());
        DarkSlayerRender.blade(poseStack.last(), bladeBuffer, c, d, DarkSlayerRender.BLADE_LENGTH * scale,
                DarkSlayerRender.BLADE_WIDTH * scale * 1.6f, brightness, roll);

        Matrix4f matrix = poseStack.last().pose();
        Vector3f camera = this.entityRenderDispatcher.camera.getPosition().subtract(bladePos).toVector3f();
        VertexConsumer glow = buffers.getBuffer(DarkSlayerRender.glowType());
        if (state == IllusoryBladeEntity.FLYING) {
            // O rastro: uma fita que afina para trás
            Vector3f back = new Vector3f(d).mul(-DarkSlayerRender.BLADE_LENGTH / 2).add(c);
            Vector3f tail = new Vector3f(d).mul(-(DarkSlayerRender.BLADE_LENGTH / 2 + (float) IllusoryBladeEntity.SPEED * 0.9f)).add(c);
            DarkSlayerRender.ribbon(matrix, glow, back, tail, camera, 0.16f, 0.0f,
                    DarkSlayerRender.CYAN, 0.55f, DarkSlayerRender.BLUE, 0.0f);
            DarkSlayerRender.ribbon(matrix, glow, back, tail, camera, 0.05f, 0.0f,
                    DarkSlayerRender.CORE, 0.8f, DarkSlayerRender.CYAN, 0.0f);
        } else {
            // Um halo fraco em volta da lâmina parada
            Vector3f tip = new Vector3f(d).mul(DarkSlayerRender.BLADE_LENGTH * scale / 2).add(c);
            Vector3f end = new Vector3f(d).mul(-DarkSlayerRender.BLADE_LENGTH * scale / 2).add(c);
            DarkSlayerRender.slash(matrix, glow, end, tip, camera, 0.3f * scale, DarkSlayerRender.BLUE, 0.35f * brightness);
        }
        poseStack.popPose();
        super.render(blade, entityYaw, partialTick, poseStack, buffers, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(IllusoryBladeEntity blade) {
        return DarkSlayerRender.BLADE_TEXTURE;
    }
}
