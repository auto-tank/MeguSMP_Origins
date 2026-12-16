package com.drigohhh.megusmporigins.bruxa.client;

import com.drigohhh.megusmporigins.entity.bruxa.BroomEntity;
import com.drigohhh.megusmporigins.registry.bruxa.BruxaRegistry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

// Desenha a vassoura da Locomotiva Espectral com o modelo do item megusmp_origins:witch_broom (cabo apontando para +Z, a frente
// do modelo), na altura do quadril da bruxa. O cabo inclina um pouco para cima ao subir e para baixo ao descer, e a
// vassoura balança devagar quando está parada no ar.
public class BroomRenderer extends EntityRenderer<BroomEntity> {
    private static final float MAX_TILT = 20.0f;
    private static final float TILT_PER_BLOCK = 40.0f;
    private static final float HOVER_AMPLITUDE = 0.04f;

    private final ItemRenderer itemRenderer;
    private ItemStack stack;

    public BroomRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.itemRenderer = context.getItemRenderer();
        this.shadowRadius = 0.3f;
    }

    @Override
    public void render(BroomEntity broom, float entityYaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        if (stack == null) {
            stack = new ItemStack(BruxaRegistry.WITCH_BROOM.get());
        }
        float yaw = Mth.rotLerp(partialTicks, broom.yRotO, broom.getYRot());
        float climb = (float) (broom.getY() - broom.yo);
        float tilt = Mth.clamp(climb * TILT_PER_BLOCK, -MAX_TILT, MAX_TILT);
        float hover = Mth.sin((broom.tickCount + partialTicks) * 0.1f) * HOVER_AMPLITUDE;

        poseStack.pushPose();
        poseStack.translate(0.0, BroomEntity.STICK_HEIGHT + hover, 0.0);
        poseStack.mulPose(Axis.YP.rotationDegrees(-yaw));
        // Rotação positiva em X abaixa o +Z: subindo, o cabo aponta para cima
        poseStack.mulPose(Axis.XP.rotationDegrees(-tilt));
        itemRenderer.renderStatic(stack, ItemDisplayContext.NONE, packedLight, OverlayTexture.NO_OVERLAY,
                poseStack, buffer, broom.level(), broom.getId());
        poseStack.popPose();
        super.render(broom, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    @Override
    public ResourceLocation getTextureLocation(BroomEntity broom) {
        return TextureAtlas.LOCATION_BLOCKS;
    }
}
