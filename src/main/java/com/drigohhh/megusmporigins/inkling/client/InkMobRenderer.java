package com.drigohhh.megusmporigins.inkling.client;

import com.drigohhh.megusmporigins.entity.inkling.InkBeastEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.GhastModel;
import net.minecraft.client.model.SnowGolemModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;

// O boneco de neve e o ghast de tinta (InkBeastEntity): os modelos e as texturas do vanilla, pretos (InkBuffers)
public class InkMobRenderer<M extends EntityModel<InkBeastEntity>> extends MobRenderer<InkBeastEntity, M> {
    private final ResourceLocation texture;
    private final float size;

    private InkMobRenderer(EntityRendererProvider.Context context, M model, float shadow, String texture, float size) {
        super(context, model, shadow);
        this.texture = ResourceLocation.withDefaultNamespace(texture);
        this.size = size;
    }

    public static InkMobRenderer<SnowGolemModel<InkBeastEntity>> snowman(EntityRendererProvider.Context context) {
        return new InkMobRenderer<>(context, new SnowGolemModel<>(context.bakeLayer(ModelLayers.SNOW_GOLEM)), 0.5f,
                "textures/entity/snow_golem.png", 1.0f);
    }

    // O corpo do modelo tem 1 bloco: size é o lado do ghast
    public static InkMobRenderer<GhastModel<InkBeastEntity>> ghast(EntityRendererProvider.Context context) {
        return new InkMobRenderer<>(context, new GhastModel<>(context.bakeLayer(ModelLayers.GHAST)), 0.8f,
                "textures/entity/ghast/ghast.png", 1.8f);
    }

    @Override
    protected void scale(InkBeastEntity beast, PoseStack poseStack, float partialTick) {
        poseStack.scale(this.size, this.size, this.size);
    }

    @Override
    public void render(InkBeastEntity beast, float yaw, float partialTick, PoseStack poseStack, MultiBufferSource buffer, int light) {
        super.render(beast, yaw, partialTick, poseStack, new InkBuffers(buffer), light);
    }

    @Override
    public ResourceLocation getTextureLocation(InkBeastEntity beast) {
        return this.texture;
    }
}
