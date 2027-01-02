package com.drigohhh.megusmporigins.tecelao.client;

import com.drigohhh.megusmporigins.anjo.client.StoneSkins;
import com.drigohhh.megusmporigins.entity.PlayerLookalike;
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
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.UUID;
import java.util.function.Predicate;

// Jogador "de mentira", só do cliente e nunca adicionado ao mundo, com o perfil (UUID e skin) do dono da entidade.
// IllusionCloneRenderer copia o estado dela para ele a cada quadro e o desenha com o renderizador de jogador do
// vanilla. Como é um jogador com o perfil do dono, mods de aparência que desenham o modelo pelo perfil (como o
// CustomPlayerModels) podem aplicar o modelo dele também. Quando a entidade não quer isso (a estátua do Pinóquio), o
// perfil é outro e só a skin vem do dono (skinOwner); na duplicata do Tecelão skinOwner é null e nada muda.
// O Poltergeist do Phantom Fantasia também usa um, com o perfil da vítima, para desenhar quem tomou o corpo dela.
public final class CloneDummyPlayer extends RemotePlayer {
    @Nullable
    private final UUID skinOwner;
    private boolean ghost;
    // De pedra (a estátua do Construto): a skin vira a versão de pedra dela (StoneSkins), sem capa
    private boolean stone;
    // De tinta (os Soldados de Tinta): sem nome, com o passo e o tamanho do soldado
    private boolean ink;
    private int walkedTick = -1;

    public CloneDummyPlayer(ClientLevel level, GameProfile profile, @Nullable UUID skinOwner) {
        super(level, profile);
        this.skinOwner = skinOwner;
        setSilent(true);
    }

    @Override
    public PlayerSkin getSkin() {
        PlayerSkin skin = ownerSkin();
        return stone ? StoneSkins.of(skin) : skin;
    }

    private PlayerSkin ownerSkin() {
        if (skinOwner == null) {
            return super.getSkin();
        }
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        PlayerInfo info = connection == null ? null : connection.getPlayerInfo(skinOwner);
        return info != null ? info.getSkin() : DefaultPlayerSkin.get(skinOwner);
    }

    <T extends LivingEntity & PlayerLookalike> void copyFrom(T clone) {
        copyState(clone, clone.isFrozen(), clone::isModelPartShown);
        // Fantasma: o renderizador de jogador do vanilla desenha o "invisível que eu enxergo" translúcido
        ghost = clone.isGhost();
        setInvisible(ghost);
        stone = clone.isStone();
        ink = clone.isInk();
        if (ink) {
            getAttribute(Attributes.SCALE).setBaseValue(clone.getScale());
            // O passo anda uma vez por tick: a mesma conta do soldado
            if (walkedTick != clone.tickCount) {
                walkedTick = clone.tickCount;
                walkAnimation.update(clone.walkAnimation.speed(), 1.0f);
            }
        }
    }

    public boolean isInk() {
        return ink;
    }

    // O fantasma é invisível só para ser desenhado translúcido: todo mundo o enxerga
    @Override
    public boolean isInvisibleTo(Player player) {
        return !ghost && super.isInvisibleTo(player);
    }

    // Um jogador de verdade (o Poltergeist no corpo da vítima)
    public void copyFromPlayer(Player player) {
        copyState(player, false, player::isModelPartShown);
    }

    private void copyState(LivingEntity clone, boolean frozen, Predicate<PlayerModelPart> partShown) {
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
        tickCount = frozen ? 0 : clone.tickCount;
        setOnGround(clone.onGround());

        setMainArm(clone.getMainArm());
        byte parts = 0;
        for (PlayerModelPart part : PlayerModelPart.values()) {
            if (partShown.test(part)) {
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
