package com.drigohhh.megusmporigins.entity;

import net.minecraft.world.entity.player.PlayerModelPart;

import javax.annotation.Nullable;
import java.util.UUID;

// Entidade desenhada como o próprio dono pelo IllusionCloneRenderer (skin, camadas, armadura e itens nas mãos):
// a duplicata do Tecelão, a estátua do Pinóquio e os Soldados de Tinta dos Inklings, entre outros.
public interface PlayerLookalike {
    @Nullable
    UUID getOwnerUUID();

    boolean isModelPartShown(PlayerModelPart part);

    // Desenhada com o UUID do dono, mods que aplicam um modelo por jogador (como o CustomPlayerModels) aplicam o modelo
    // atual dele também. A estátua do Pinóquio não quer isso: enquanto ela existe, o modelo dele é o do coração.
    default boolean wearsOwnerModel() {
        return true;
    }

    // Parada como estátua: sem o balanço de "respiração" dos braços
    default boolean isFrozen() {
        return false;
    }

    // Desenhada como um fantasma cinza e translúcido (o corpo da Repatriação da Partícula de Deus)
    default boolean isGhost() {
        return false;
    }

    // Desenhada em pedra: a skin do dono em tons de cinza de pedra, sem capa (a estátua do Construto dos Anjos)
    default boolean isStone() {
        return false;
    }

    // Todo de tinta preta, itens na mão inclusive, e sem o nome acima da cabeça (os Soldados de Tinta dos Inklings). Anda
    // e tem tamanho próprio
    default boolean isInk() {
        return false;
    }
}
