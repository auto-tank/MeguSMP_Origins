package com.drigohhh.megusmporigins.darkslayer.client;

import com.drigohhh.megusmporigins.entity.darkslayer.YamatoPortalEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

// O Portal da Yamato (YamatoPortalEntity): um risco branco cortando o ar de cima a baixo, que se abre numa fenda em
// forma de olho com o céu do End dentro (RenderType.endPortal) e a borda brilhando em azul; no fim ela se fecha de volta
// num risco e some num clarão
public class YamatoPortalRenderer extends EntityRenderer<YamatoPortalEntity> {
    private static final int SEGMENTS = 18;

    public YamatoPortalRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(YamatoPortalEntity portal, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffers, int packedLight) {
        float age = portal.level().getGameTime() - portal.startTime() + partialTick;
        int lifetime = portal.lifetime();
        if (age < 0.0f || age > lifetime) {
            return;
        }
        float open = portal.openness(age);
        double yaw = Math.toRadians(portal.getYRot());
        Vector3f side = new Vector3f((float) Math.cos(yaw), 0.0f, (float) Math.sin(yaw));
        float bottom = YamatoPortalEntity.BASE;
        float height = YamatoPortalEntity.HEIGHT;
        Vec3 position = portal.getPosition(partialTick);
        Vector3f camera = this.entityRenderDispatcher.camera.getPosition().subtract(position).toVector3f();

        // As bordas da fenda, de baixo para cima (a largura respira de leve enquanto está aberta)
        float breathe = 1.0f + 0.04f * Mth.sin(age * 0.5f);
        Vector3f[] left = new Vector3f[SEGMENTS + 1];
        Vector3f[] right = new Vector3f[SEGMENTS + 1];
        for (int k = 0; k <= SEGMENTS; k++) {
            float s = (float) k / SEGMENTS;
            float width = YamatoPortalEntity.HALF_WIDTH * open * breathe * (float) Math.pow(Math.sin(Math.PI * s), 0.8);
            Vector3f middle = new Vector3f(0.0f, bottom + height * s, 0.0f);
            left[k] = new Vector3f(side).mul(-width).add(middle);
            right[k] = new Vector3f(side).mul(width).add(middle);
        }

        poseStack.pushPose();
        Matrix4f matrix = poseStack.last().pose();

        // O céu do End dentro da fenda (as duas faces)
        if (open > 0.02f) {
            VertexConsumer portalBuffer = buffers.getBuffer(RenderType.endPortal());
            for (int k = 0; k < SEGMENTS; k++) {
                portalVertex(matrix, portalBuffer, left[k]);
                portalVertex(matrix, portalBuffer, right[k]);
                portalVertex(matrix, portalBuffer, right[k + 1]);
                portalVertex(matrix, portalBuffer, left[k + 1]);
                portalVertex(matrix, portalBuffer, left[k + 1]);
                portalVertex(matrix, portalBuffer, right[k + 1]);
                portalVertex(matrix, portalBuffer, right[k]);
                portalVertex(matrix, portalBuffer, left[k]);
            }
        }

        VertexConsumer glow = buffers.getBuffer(DarkSlayerRender.glowType());
        float slashAge = age / YamatoPortalEntity.SLASH_TICKS;
        if (slashAge < 1.6f) {
            // O corte: um risco que desce de cima a baixo e depois se apaga dentro da fenda
            float drawn = DarkSlayerRender.easeOut(slashAge);
            float fade = slashAge < 1.0f ? 1.0f : 1.0f - (slashAge - 1.0f) / 0.6f;
            Vector3f top = new Vector3f(side).mul(0.12f).add(0.0f, bottom + height + 0.25f, 0.0f);
            Vector3f end = new Vector3f(side).mul(-0.12f).add(0.0f, bottom - 0.2f, 0.0f);
            Vector3f tip = new Vector3f(end).sub(top).mul(drawn).add(top);
            DarkSlayerRender.slash(matrix, glow, top, tip, camera, 0.5f, DarkSlayerRender.BLUE, 0.5f * fade);
            DarkSlayerRender.slash(matrix, glow, top, tip, camera, 0.12f, DarkSlayerRender.CORE, 1.0f * fade);
        }

        if (open > 0.02f) {
            // A borda: um fio branco por dentro de um brilho azul largo, mais forte nas pontas da fenda
            float pulse = 0.85f + 0.15f * Mth.sin(age * 0.8f);
            for (int k = 0; k < SEGMENTS; k++) {
                for (Vector3f[] edge : new Vector3f[][]{left, right}) {
                    DarkSlayerRender.ribbon(matrix, glow, edge[k], edge[k + 1], camera, 0.32f, 0.32f,
                            DarkSlayerRender.BLUE, 0.4f * open * pulse, DarkSlayerRender.BLUE, 0.4f * open * pulse);
                    DarkSlayerRender.ribbon(matrix, glow, edge[k], edge[k + 1], camera, 0.12f, 0.12f,
                            DarkSlayerRender.CYAN, 0.75f * pulse, DarkSlayerRender.CYAN, 0.75f * pulse);
                    DarkSlayerRender.ribbon(matrix, glow, edge[k], edge[k + 1], camera, 0.04f, 0.04f,
                            DarkSlayerRender.CORE, 1.0f, DarkSlayerRender.CORE, 1.0f);
                }
                // Um véu azul fraco por cima do céu, mais forte perto das bordas
                Vector3f l0 = left[k];
                Vector3f l1 = left[k + 1];
                Vector3f r0 = right[k];
                Vector3f r1 = right[k + 1];
                Vector3f m0 = new Vector3f(l0).add(r0).mul(0.5f);
                Vector3f m1 = new Vector3f(l1).add(r1).mul(0.5f);
                DarkSlayerRender.quad(matrix, glow, l0, m0, m1, l1, DarkSlayerRender.CYAN, 0.35f * open,
                        DarkSlayerRender.BLUE, 0.0f, DarkSlayerRender.BLUE, 0.0f, DarkSlayerRender.CYAN, 0.35f * open);
                DarkSlayerRender.quad(matrix, glow, m0, r0, r1, m1, DarkSlayerRender.BLUE, 0.0f,
                        DarkSlayerRender.CYAN, 0.35f * open, DarkSlayerRender.CYAN, 0.35f * open, DarkSlayerRender.BLUE, 0.0f);
            }
        }

        // O clarão do fim, quando a fenda acaba de se fechar
        float closeAge = age - (lifetime - YamatoPortalEntity.CLOSE_TICKS);
        if (closeAge > YamatoPortalEntity.CLOSE_TICKS * 0.6f) {
            float t = DarkSlayerRender.clamp01((closeAge - YamatoPortalEntity.CLOSE_TICKS * 0.6f)
                    / (YamatoPortalEntity.CLOSE_TICKS * 0.4f));
            Vector3f top = new Vector3f(0.0f, bottom + height, 0.0f);
            Vector3f base = new Vector3f(0.0f, bottom, 0.0f);
            DarkSlayerRender.slash(matrix, glow, base, top, camera, 0.4f * (1.0f - t), DarkSlayerRender.CORE, 1.0f - t);
        }
        poseStack.popPose();
    }

    private static void portalVertex(Matrix4f matrix, VertexConsumer buffer, Vector3f p) {
        buffer.addVertex(matrix, p.x, p.y, p.z);
    }

    @Override
    public ResourceLocation getTextureLocation(YamatoPortalEntity portal) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
