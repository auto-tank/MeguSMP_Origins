package com.drigohhh.megusmporigins.minhoca.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.minhoca.InfernalWormEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

// As duas minhocas da forma Infernal. No calor têm brasas acesas; fora dele ficam azuis, apagadas e tremendo (o tremor é o
// do próprio jogo, o de quem está congelando).
public class InfernalWormRenderer extends MobRenderer<InfernalWormEntity, InfernalWormModel> {
    private static final float MEDIUM_SCALE = 1.7f;

    public InfernalWormRenderer(EntityRendererProvider.Context context) {
        super(context, new InfernalWormModel(), 0.25f);
        addLayer(new RenderLayer<>(this) {
            @Override
            public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, InfernalWormEntity worm,
                               float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw,
                               float headPitch) {
                if (!worm.isCold() && !worm.isInvisible()) {
                    getParentModel().renderToBuffer(poseStack, buffer.getBuffer(RenderType.eyes(texture(name(worm) + "_glow"))),
                            LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
                }
            }
        });
    }

    private static String name(InfernalWormEntity worm) {
        return worm.isSmall() ? "pequena" : "media";
    }

    private static ResourceLocation texture(String name) {
        return MeguSMPOrigins.id("textures/entity/minhoca_cosmica/" + name + ".png");
    }

    @Override
    public ResourceLocation getTextureLocation(InfernalWormEntity worm) {
        return texture(name(worm) + (worm.isCold() ? "_fria" : ""));
    }

    @Override
    protected void scale(InfernalWormEntity worm, PoseStack poseStack, float partialTick) {
        if (!worm.isSmall()) {
            poseStack.scale(MEDIUM_SCALE, MEDIUM_SCALE, MEDIUM_SCALE);
        }
    }

    @Override
    protected boolean isShaking(InfernalWormEntity worm) {
        return super.isShaking(worm) || worm.isCold();
    }
}
