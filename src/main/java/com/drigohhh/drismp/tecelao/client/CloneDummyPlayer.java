package com.drigohhh.drismp.tecelao.client;

import com.drigohhh.drismp.entity.tecelao.IllusionCloneEntity;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;

// Jogador "de mentira", só do cliente e nunca adicionado ao mundo, com o perfil (UUID e skin) do dono da duplicata.
// IllusionCloneRenderer copia o estado da duplicata para ele a cada quadro e o desenha com o renderizador de jogador
// do vanilla. Como é um jogador com o perfil do dono, mods de aparência que desenham o modelo pelo perfil
// (como o CustomPlayerModels) podem aplicar o modelo dele também.
final class CloneDummyPlayer extends RemotePlayer {
    CloneDummyPlayer(ClientLevel level, GameProfile profile) {
        super(level, profile);
        setSilent(true);
    }

    void copyFrom(IllusionCloneEntity clone) {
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

        swinging = clone.swinging;
        swingTime = clone.swingTime;
        swingingArm = clone.swingingArm;
        attackAnim = clone.attackAnim;
        oAttackAnim = clone.oAttackAnim;
        hurtTime = clone.hurtTime;
        hurtDuration = clone.hurtDuration;
        tickCount = clone.tickCount;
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
