package com.drigohhh.megusmporigins.bruxa;

import com.drigohhh.megusmporigins.registry.bruxa.BruxaRegistry;
import net.minecraft.world.entity.player.Player;

// Bruxa Coração: quem tem a origem (marca dada pelo power escondido megusmp_origins:bruxa_coracao/marca)
public final class BruxaCoracao {
    private BruxaCoracao() {}

    public static boolean isWitch(Player player) {
        return player.getAttributes().hasAttribute(BruxaRegistry.BRUXA_CORACAO)
                && player.getAttributeValue(BruxaRegistry.BRUXA_CORACAO) > 0;
    }
}
