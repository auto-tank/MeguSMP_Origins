package com.drigohhh.megusmporigins.elderdragon.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.elderdragon.Ignidraco;
import com.drigohhh.megusmporigins.elderdragon.IgnidracoView;
import com.drigohhh.megusmporigins.entity.elderdragon.ThrownIgnidracoEntity;
import com.drigohhh.megusmporigins.item.elderdragon.IgnidracoItem;
import com.drigohhh.megusmporigins.network.IgnidracoSyncPayload;
import com.drigohhh.megusmporigins.registry.elderdragon.ElderDragonRegistry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

// A Ignidraco nas costas do Chooser of the Elder Dragon enquanto ela está no espaço exclusivo (como a Yamato, a Espada
// da Inveja e a Arayashiki na cintura), para todo mundo ver: na diagonal, com a ponta acima do ombro direito e o cabo
// para baixo à esquerda. Some quando ela está na mão, arremessada ou cravada. O modelo é vertical (o cabo embaixo),
// então aqui ele só é virado de ponta para cima (o corpo tem y para baixo), inclinado e encostado nas costas, com a
// lâmina de chapa nas costas.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public class IgnidracoBackLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    // O meio das costas, no espaço do corpo (y para baixo, z para trás), por fora da armadura
    private static final float BACK_Y = 0.38f;
    private static final float BACK_Z = 0.22f;
    // A inclinação (graus a partir da vertical) e o tamanho: o mesmo da mão (a escala 2,4 do modelo em terceira pessoa)
    private static final float TILT = 38.0f;
    private static final float SCALE = 2.4f;

    // As lanças arremessadas que existem agora no mundo do cliente, pelo dono (conferido uma vez por tick)
    private static final Set<UUID> THROWN_BY = new HashSet<>();

    private final ItemRenderer itemRenderer;
    @Nullable
    private ItemStack spear;

    public IgnidracoBackLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent,
                              ItemRenderer itemRenderer) {
        super(parent);
        this.itemRenderer = itemRenderer;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        THROWN_BY.clear();
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof ThrownIgnidracoEntity thrown && thrown.getOwner() != null) {
                THROWN_BY.add(thrown.getOwner().getUUID());
            }
        }
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, AbstractClientPlayer player,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw,
                       float headPitch) {
        if (player.isInvisible() || player.isSpectator() || !Ignidraco.isChooser(player) || !isHome(player)) {
            return;
        }
        poseStack.pushPose();
        getParentModel().body.translateAndRotate(poseStack);
        poseStack.translate(0.0f, BACK_Y, BACK_Z);
        // De ponta para cima (o corpo tem y para baixo) e inclinada: a ponta vai para o ombro direito
        poseStack.mulPose(Axis.ZP.rotationDegrees(180.0f - TILT));
        poseStack.scale(SCALE, SCALE, SCALE);
        itemRenderer.renderStatic(stack(player), ItemDisplayContext.NONE, packedLight, OverlayTexture.NO_OVERLAY, poseStack,
                buffer, player.level(), player.getId());
        poseStack.popPose();
    }

    // No espaço exclusivo: nem na mão, nem arremessada. Para o próprio jogador, o estado vem do servidor (IgnidracoView)
    private static boolean isHome(AbstractClientPlayer player) {
        if (player.getMainHandItem().getItem() instanceof IgnidracoItem
                || player.getOffhandItem().getItem() instanceof IgnidracoItem) {
            return false;
        }
        if (player == Minecraft.getInstance().player) {
            return IgnidracoView.state() == IgnidracoSyncPayload.HOME;
        }
        return !THROWN_BY.contains(player.getUUID());
    }

    // A do próprio jogador vem do servidor (encantamentos); a dos outros é a padrão
    private ItemStack stack(AbstractClientPlayer player) {
        if (player == Minecraft.getInstance().player && !IgnidracoView.spear().isEmpty()) {
            return IgnidracoView.spear();
        }
        if (spear == null) {
            spear = new ItemStack(ElderDragonRegistry.IGNIDRACO.get());
        }
        return spear;
    }
}
