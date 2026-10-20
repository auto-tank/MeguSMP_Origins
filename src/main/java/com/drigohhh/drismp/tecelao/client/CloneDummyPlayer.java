package com.drigohhh.drismp.tecelao.client;

import com.drigohhh.drismp.entity.PlayerLookalike;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.UUID;

// Jogador "de mentira", só do cliente e nunca adicionado ao mundo, com o perfil (UUID e skin) do dono da entidade.
// IllusionCloneRenderer copia o estado dela para ele a cada quadro e o desenha com o renderizador de jogador do
// vanilla. Como é um jogador com o perfil do dono, mods de aparência que desenham o modelo pelo perfil (como o
// CustomPlayerModels) podem aplicar o modelo dele também. Quando a entidade não quer isso (a estátua do Pinóquio), o
// perfil é outro e só a skin vem do dono (skinOwner); na duplicata do Tecelão skinOwner é null e nada muda.
final class CloneDummyPlayer extends RemotePlayer {
    @Nullable
    private final UUID skinOwner;

    CloneDummyPlayer(ClientLevel level, GameProfile profile, @Nullable UUID skinOwner) {
        super(level, profile);
        this.skinOwner = skinOwner;
        setSilent(true);
    }

    @Override
    public PlayerSkin getSkin() {
        if (skinOwner == null) {
            return super.getSkin();
        }
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        PlayerInfo info = connection == null ? null : connection.getPlayerInfo(skinOwner);
        return info != null ? info.getSkin() : DefaultPlayerSkin.get(skinOwner);
    }

    <T extends LivingEntity & PlayerLookalike> void copyFrom(T clone) {
        setPos(clone.getX(), clone.getY(), clone.getZ());
        xo = xOld = clone.xo;
        yo = yOld = clone.yo;
        zo = zOld = clone.zo;
        // A capa balança com a diferença entre a posição dela e a do corpo: parada, ela fica parada
        xCloak = xCloakO = clone.getX();
        yCloak = yCloakO = clone.getY();
        zCloak = zCloakO = clone.getZ();

        setYRot(clone.getYRot());
        yRotO = clone.yRotO;
        setXRot(clone.getXRot());
        xRotO = clone.xRotO;
        yHeadRot = clone.yHeadRot;
        yHeadRotO = clone.yHeadRotO;
        yBodyRot = clone.yBodyRot;
        yBodyRotO = clone.yBodyRotO;
        // A estátua do Pinóquio guarda a pose em que ele parou (agachado, nadando); a duplicata está sempre de pé
        setPose(clone.getPose());

        swinging = clone.swinging;
        swingTime = clone.swingTime;
        swingingArm = clone.swingingArm;
        attackAnim = clone.attackAnim;
        oAttackAnim = clone.oAttackAnim;
        hurtTime = clone.hurtTime;
        hurtDuration = clone.hurtDuration;
        // Estátua: a idade não anda, e com ela o balanço de "respiração" dos braços
        tickCount = clone.isFrozen() ? 0 : clone.tickCount;
        setOnGround(clone.onGround());

        setMainArm(clone.getMainArm());
        byte parts = 0;
        for (PlayerModelPart part : PlayerModelPart.values()) {
            if (clone.isModelPartShown(part)) {
                parts |= (byte) part.getMask();
            }
        }
        entityData.set(DATA_PLAYER_MODE_CUSTOMISATION, parts);

        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = clone.getItemBySlot(slot);
            if (!ItemStack.matches(getItemBySlot(slot), stack)) {
                setItemSlot(slot, stack.copy());
            }
        }
    }
}
