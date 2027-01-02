package com.drigohhh.megusmporigins.tecelao.client;

import com.drigohhh.megusmporigins.client.TintedBuffers;
import com.drigohhh.megusmporigins.entity.PlayerLookalike;
import com.drigohhh.megusmporigins.inkling.client.InkBuffers;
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
import net.minecraft.world.entity.LivingEntity;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

// Desenha a entidade como o próprio dono: um CloneDummyPlayer com o perfil dele, desenhado pelo renderizador de
// jogador do vanilla (skin, camadas da skin, armadura, itens nas mãos, capa e nome acima da cabeça).
// Serve para a duplicata do Tecelão e para a estátua do Pinóquio (ver PlayerLookalike), entre outros; o corpo da
// Repatriação da Partícula de Deus sai como um fantasma cinza translúcido, e os Soldados de Tinta dos Inklings, pretos.
public class IllusionCloneRenderer<T extends LivingEntity & PlayerLookalike> extends EntityRenderer<T> {
    // O fantasma (PlayerLookalike.isGhost): as cores escurecidas, puxando para o cinza, e a pele meio transparente
    private static final float GHOST_BRIGHTNESS = 0.6f;
    private static final int GHOST_ALPHA = 140;

    private final Map<T, CloneDummyPlayer> dummies = new WeakHashMap<>();

    public IllusionCloneRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0.5f;
    }

    @Override
    public void render(T clone, float entityYaw, float partialTicks, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        CloneDummyPlayer dummy = dummyFor(clone);
        if (dummy == null) {
            return;
        }
        dummy.copyFrom(clone);
        MultiBufferSource buffers = clone.isGhost() ? new TintedBuffers(buffer, GHOST_BRIGHTNESS, GHOST_ALPHA)
                : clone.isInk() ? new InkBuffers(buffer) : buffer;
        Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(dummy)
                .render(dummy, entityYaw, partialTicks, poseStack, buffers, packedLight);
    }

    private CloneDummyPlayer dummyFor(T clone) {
        UUID owner = clone.getOwnerUUID();
        if (owner == null || !(clone.level() instanceof ClientLevel level)) {
            return null;
        }
        CloneDummyPlayer dummy = dummies.get(clone);
        if (dummy == null || dummy.level() != level) {
            dummy = clone.wearsOwnerModel()
                    ? new CloneDummyPlayer(level, profileOf(owner, clone), null)
                    // Outro UUID (sempre o mesmo para o mesmo dono) com a skin dele: o modelo atual dele não vai junto
                    : new CloneDummyPlayer(level, new GameProfile(lookalikeId(owner), clone.getName().getString()), owner);
            dummies.put(clone, dummy);
        }
        return dummy;
    }

    // O perfil completo (com a skin) vem da lista de jogadores; sem ele, fica a skin padrão daquele UUID
    private static GameProfile profileOf(UUID owner, LivingEntity clone) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        PlayerInfo info = connection == null ? null : connection.getPlayerInfo(owner);
        return info != null ? info.getProfile() : new GameProfile(owner, clone.getName().getString());
    }

    private static UUID lookalikeId(UUID owner) {
        return UUID.nameUUIDFromBytes(("megusmp_origins_lookalike:" + owner).getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public ResourceLocation getTextureLocation(T clone) {
        CloneDummyPlayer dummy = dummies.get(clone);
        return dummy != null ? dummy.getSkin().texture() : DefaultPlayerSkin.getDefaultTexture();
    }
}
