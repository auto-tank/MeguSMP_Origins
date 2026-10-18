package com.drigohhh.drismp.tecelao.client;

import com.drigohhh.drismp.entity.tecelao.IllusionCloneEntity;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

// Desenha a duplicata como o próprio dono: um CloneDummyPlayer com o perfil dele, desenhado pelo renderizador de
// jogador do vanilla (skin, camadas da skin, armadura, itens nas mãos, capa e nome acima da cabeça).
public class IllusionCloneRenderer extends EntityRenderer<IllusionCloneEntity> {
    private final Map<IllusionCloneEntity, CloneDummyPlayer> dummies = new WeakHashMap<>();

    public IllusionCloneRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.5f;
    }

    @Override
    public void render(IllusionCloneEntity clone, float entityYaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        CloneDummyPlayer dummy = dummyFor(clone);
        if (dummy == null) {
            return;
        }
        dummy.copyFrom(clone);
        Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(dummy)
                .render(dummy, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    private CloneDummyPlayer dummyFor(IllusionCloneEntity clone) {
        UUID owner = clone.getOwnerUUID();
        if (owner == null || !(clone.level() instanceof ClientLevel level)) {
            return null;
        }
        CloneDummyPlayer dummy = dummies.get(clone);
        if (dummy == null || dummy.level() != level) {
            dummy = new CloneDummyPlayer(level, profileOf(owner, clone));
            dummies.put(clone, dummy);
        }
        return dummy;
    }

    // O perfil completo (com a skin) vem da lista de jogadores; sem ele, fica a skin padrão daquele UUID
    private static GameProfile profileOf(UUID owner, IllusionCloneEntity clone) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        PlayerInfo info = connection == null ? null : connection.getPlayerInfo(owner);
        return info != null ? info.getProfile() : new GameProfile(owner, clone.getName().getString());
    }

    @Override
    public ResourceLocation getTextureLocation(IllusionCloneEntity clone) {
        CloneDummyPlayer dummy = dummies.get(clone);
        return dummy != null ? dummy.getSkin().texture() : DefaultPlayerSkin.getDefaultTexture();
    }
}
