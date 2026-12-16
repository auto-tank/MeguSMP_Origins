package com.drigohhh.megusmporigins.skyborn.client;

import com.drigohhh.megusmporigins.darkslayer.client.DarkSlayerRender;
import com.drigohhh.megusmporigins.entity.skyborn.StormCloudEntity;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;

// A nuvem de tempestade do Lamento das Nuvens: uma nuvem de blocos, como as nuvens do Minecraft, só que cinza-chumbo e
// grossa, num disco do raio dela: caixas numa grade de CELL blocos, mais cheias e mais altas no miolo (que é mais escuro)
// e falhando na borda, com o topo mais claro e a base mais escura (como as nuvens vanilla). A forma sai da semente da
// entidade (a mesma para todos). Aparece crescendo do miolo, gira devagar, pisca branca por dentro a cada raio (mais no
// miolo) e no fim se desfaz.
public class StormCloudRenderer extends EntityRenderer<StormCloudEntity> {
    private static final RenderType CLOUD = RenderType.create("megusmp_origins_storm_cloud", DefaultVertexFormat.POSITION_COLOR,
            VertexFormat.Mode.QUADS, 262144, false, true,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setCullState(RenderStateShard.NO_CULL)
                    .createCompositeState(false));
    private static final float CELL = 7.0f;
    private static final int GROW_TICKS = 25;
    private static final int FLASH_TICKS = 6;
    private static final float SPIN = 0.0015f;
    private static final int ALPHA = 238;
    // As cores: o topo, os lados e a base, na borda e no miolo
    private static final int TOP_EDGE = 0x5B5E68;
    private static final int TOP_CORE = 0x353740;
    private static final int SIDE_EDGE = 0x464851;
    private static final int SIDE_CORE = 0x26272E;
    private static final int BOTTOM_EDGE = 0x33353C;
    private static final int BOTTOM_CORE = 0x17181C;

    private record Box(float x, float z, float w, float d, float y0, float y1, float core) {}

    private static final WeakHashMap<StormCloudEntity, List<Box>> SHAPES = new WeakHashMap<>();

    public StormCloudRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.0f;
    }

    @Override
    public void render(StormCloudEntity cloud, float entityYaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        float age = cloud.tickCount + partialTicks;
        float grow = DarkSlayerRender.easeOut(age / GROW_TICKS);
        float fade = cloud.fadeStart < 0.0f ? 1.0f
                : 1.0f - DarkSlayerRender.clamp01((age - cloud.fadeStart) / StormCloudEntity.FADE_TICKS);
        if (fade <= 0.0f || grow <= 0.0f) {
            return;
        }
        float flash = Math.max(0.0f, 1.0f - (age - cloud.flashTime) / FLASH_TICKS);
        List<Box> boxes = SHAPES.computeIfAbsent(cloud, StormCloudRenderer::shape);
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotation(age * SPIN));
        poseStack.scale(grow, Mth.lerp(grow, 0.3f, 1.0f), grow);
        Matrix4f pose = poseStack.last().pose();
        VertexConsumer consumer = buffer.getBuffer(CLOUD);
        int alpha = Math.round(ALPHA * fade);
        for (Box box : boxes) {
            float glow = flash * (0.35f + 0.65f * box.core);
            drawBox(consumer, pose, box, alpha, glow);
        }
        poseStack.popPose();
        super.render(cloud, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    // As caixas da nuvem, pela semente dela
    private static List<Box> shape(StormCloudEntity cloud) {
        float radius = cloud.radius();
        RandomSource random = RandomSource.create(cloud.getUUID().getLeastSignificantBits());
        List<Box> boxes = new ArrayList<>();
        int cells = Mth.ceil(radius / CELL);
        for (int gx = -cells; gx <= cells; gx++) {
            for (int gz = -cells; gz <= cells; gz++) {
                float cx = gx * CELL + (random.nextFloat() - 0.5f) * CELL * 0.4f;
                float cz = gz * CELL + (random.nextFloat() - 0.5f) * CELL * 0.4f;
                float distance = Mth.sqrt(cx * cx + cz * cz) / radius;
                if (distance > 1.0f || random.nextFloat() > 1.0f - distance * distance * 0.55f) {
                    continue;
                }
                float core = 1.0f - distance;
                float w = CELL * (0.9f + random.nextFloat() * 0.6f);
                float d = CELL * (0.9f + random.nextFloat() * 0.6f);
                float height = 3.0f + random.nextFloat() * 3.0f + core * 5.0f;
                float y0 = -height * 0.5f + (random.nextFloat() - 0.5f) * 1.5f;
                boxes.add(new Box(cx, cz, w, d, y0, y0 + height, core));
            }
        }
        return boxes;
    }

    private static void drawBox(VertexConsumer consumer, Matrix4f pose, Box box, int alpha, float glow) {
        float x0 = box.x - box.w / 2;
        float x1 = box.x + box.w / 2;
        float z0 = box.z - box.d / 2;
        float z1 = box.z + box.d / 2;
        float y0 = box.y0;
        float y1 = box.y1;
        int top = lit(mix(TOP_EDGE, TOP_CORE, box.core), glow);
        int side = lit(mix(SIDE_EDGE, SIDE_CORE, box.core), glow);
        int bottom = lit(mix(BOTTOM_EDGE, BOTTOM_CORE, box.core), glow);
        face(consumer, pose, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, top, alpha);
        face(consumer, pose, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, bottom, alpha);
        face(consumer, pose, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, side, alpha);
        face(consumer, pose, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, side, alpha);
        face(consumer, pose, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, side, alpha);
        face(consumer, pose, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, side, alpha);
    }

    private static void face(VertexConsumer consumer, Matrix4f pose, float ax, float ay, float az, float bx, float by,
                             float bz, float cx, float cy, float cz, float dx, float dy, float dz, int rgb, int alpha) {
        int r = rgb >> 16 & 255;
        int g = rgb >> 8 & 255;
        int b = rgb & 255;
        consumer.addVertex(pose, ax, ay, az).setColor(r, g, b, alpha);
        consumer.addVertex(pose, bx, by, bz).setColor(r, g, b, alpha);
        consumer.addVertex(pose, cx, cy, cz).setColor(r, g, b, alpha);
        consumer.addVertex(pose, dx, dy, dz).setColor(r, g, b, alpha);
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round(Mth.lerp(t, a >> 16 & 255, b >> 16 & 255));
        int g = Math.round(Mth.lerp(t, a >> 8 & 255, b >> 8 & 255));
        int bl = Math.round(Mth.lerp(t, a & 255, b & 255));
        return r << 16 | g << 8 | bl;
    }

    // O clarão do raio: puxa a cor para um branco frio
    private static int lit(int rgb, float glow) {
        return glow <= 0.0f ? rgb : mix(rgb, 0xE8EEFF, Math.min(1.0f, glow));
    }

    @Override
    public boolean shouldRender(StormCloudEntity cloud, Frustum frustum, double x, double y, double z) {
        return true;
    }

    @Override
    public ResourceLocation getTextureLocation(StormCloudEntity cloud) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
