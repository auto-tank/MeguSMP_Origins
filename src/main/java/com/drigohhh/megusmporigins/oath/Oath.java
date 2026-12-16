package com.drigohhh.megusmporigins.oath;

import com.drigohhh.megusmporigins.registry.oath.OathRegistry;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;

// Os juramentos (Oath): a quem o jogador é devoto. Cada um é uma "origem" da camada megusmp_origins:oath do NeoOrigins (escondida
// da tela de escolha: vem da Maçã Divina ou da staff, por /neoorigins set), e o power dela marca o atributo megusmp_origins:oath
// com o número do Deus. Os 3 do Overworld não aceitam a fruta um do outro (ver Oaths).
public enum Oath {
    CAELUM(1, "caelum", "Caelum, o Deus Celeste", 0xFFF2B3, true, "Devoção ao Deus Celeste Caelum.",
            "Fruta do Deus Celeste Caelum."),
    GAIA(2, "gaia", "Gaia, a Mãe Natureza", 0xAEDB3B, true, "Devoção à Mãe Natureza Gaia.", "Fruta da Mãe Natureza Gaia."),
    EBALON(3, "ebalon", "Ebalon, o Soberano das Águas", 0x3179AD, true, "Devoção ao Soberano das Águas Ebalon.",
            "Fruta do Soberano das Águas Ebalon."),
    MEPHISTOPHELES(4, "mephistopheles", "Mephistopheles, o Guardião dos Infernos", 0x9C3E3E, false,
            "Devoção ao Guardião dos Infernos Mephistopheles.", "Fruta do Guardião dos Infernos Mephistopheles."),
    ENDER_GODDESS(5, "ender_goddess", "Ender Goddess, a Presságio da Extinção", 0xE3A1D2, false,
            "Devoção à Presságio da Extinção...", "Fruta da Presságio da Extinção...");

    public final int id;
    public final String key;
    // O nome com o título, como aparece no anúncio do juramento
    public final String title;
    public final int color;
    public final boolean overworld;
    public final String devotion;
    public final String fruit;

    Oath(int id, String key, String title, int color, boolean overworld, String devotion, String fruit) {
        this.id = id;
        this.key = key;
        this.title = title;
        this.color = color;
        this.overworld = overworld;
        this.devotion = devotion;
        this.fruit = fruit;
    }

    // A origem dele na camada megusmp_origins:oath
    public String origin() {
        return "megusmp_origins:oath_" + key;
    }

    // Vale nos dois lados: o atributo é sincronizado
    @Nullable
    public static Oath of(Player player) {
        return byId((int) player.getAttributeValue(OathRegistry.OATH));
    }

    @Nullable
    public static Oath byId(int id) {
        for (Oath oath : values()) {
            if (oath.id == id) {
                return oath;
            }
        }
        return null;
    }
}
