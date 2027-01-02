package com.drigohhh.megusmporigins.inkling.client;

import com.drigohhh.megusmporigins.entity.inkling.InkBeastEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;

import javax.annotation.Nullable;

// O dragão de tinta (InkBeastEntity): o próprio dragão do vanilla, pequeno e preto, só com os olhos acesos. Um EnderDragon
// só do cliente, nunca adicionado ao mundo, recebe a cada quadro a pose do bicho e é desenhado pelo renderizador dele.
public class InkDragonRenderer extends EntityRenderer<InkBeastEntity> {
    private static final ResourceLocation DRAGON = ResourceLocation.withDefaultNamespace("textures/entity/enderdragon/dragon.png");
    private static final RenderType EYES =
            RenderType.eyes(ResourceLocation.withDefaultNamespace("textures/entity/enderdragon/dragon_eyes.png"));
    private static final float SIZE = 0.3f;

    @Nullable
    private EnderDragon dummy;

    public InkDragonRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.9f;
    }

    @Override
    public void render(InkBeastEntity beast, float yaw, float partialTick, PoseStack poseStack, MultiBufferSource buffer, int light) {
        if (!(beast.level() instanceof ClientLevel level)) {
            return;
        }
        if (this.dummy == null || this.dummy.level() != level) {
            this.dummy = new EnderDragon(EntityType.ENDER_DRAGON, level);
            this.dummy.posPointer = 0;
        }
        EnderDragon dragon = this.dummy;
        dragon.setPos(beast.position());
        dragon.tickCount = beast.tickCount;
        dragon.oFlapTime = beast.flapTimeOld;
        dragon.flapTime = beast.flapTime;
        // O modelo do dragão olha para trás; o pescoço e a cauda leem para onde ele virava alguns ticks antes
        float facing = Mth.rotLerp(partialTick, beast.yBodyRotO, beast.yBodyRot) + 180.0f;
        float time = beast.tickCount + partialTick;
        for (int i = 0; i < dragon.positions.length; i++) {
            int ago = -i & 63;
            dragon.positions[i][0] = facing + 9.0f * Mth.sin(time * 0.12f - ago * 0.35f);
            dragon.positions[i][1] = 0.06f * Mth.sin(time * 0.1f - ago * 0.3f);
        }
        InkBuffers ink = new InkBuffers(buffer);
        poseStack.pushPose();
        poseStack.scale(SIZE, SIZE, SIZE);
        this.entityRenderDispatcher.getRenderer(dragon).render(dragon, facing, partialTick, poseStack,
                type -> type == EYES ? buffer.getBuffer(type) : ink.getBuffer(type), light);
        poseStack.popPose();
        super.render(beast, yaw, partialTick, poseStack, buffer, light);
    }

    @Override
    public ResourceLocation getTextureLocation(InkBeastEntity beast) {
        return DRAGON;
    }
}
