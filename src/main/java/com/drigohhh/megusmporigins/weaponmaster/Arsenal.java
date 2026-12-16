package com.drigohhh.megusmporigins.weaponmaster;

import com.drigohhh.megusmporigins.registry.weaponmaster.WeaponMasterRegistry;
import net.minecraft.world.item.Item;

// As cinco armas do Non-ending Arsenal, na ordem do Blade Domain. Dano e golpes por segundo na base das armas de
// diamante, cada uma com o seu perfil (o arremesso dá o mesmo dano do golpe).
// Modelos: 3D, feitos no Blockbench (assets/megusmp_origins/models/item/<id>.json, convertidos dos .bbmodel, com a textura em
// textures/item/<id>.png). Ficam em pé, com a ponta para cima: a arma arremessada (ThrownWeaponRenderer) e as lâminas do
// Dull Edge (DullEdgeClient) contam com isso.
public enum Arsenal {
    VIPERIDAE("viperidae", 7.0, 1.6),
    OBSCURA("obscura", 9.0, 1.0),
    IGNA("igna", 10.0, 0.8),
    ARASHI("arashi", 7.0, 1.6),
    NEREID("nereid", 5.0, 2.0);

    public static final int ALL = (1 << values().length) - 1;

    public final String id;
    public final double damage;
    public final double attackSpeed;

    Arsenal(String id, double damage, double attackSpeed) {
        this.id = id;
        this.damage = damage;
        this.attackSpeed = attackSpeed;
    }

    public int bit() {
        return 1 << ordinal();
    }

    public Item item() {
        return WeaponMasterRegistry.weapon(this);
    }

    public static Arsenal byIndex(int index) {
        Arsenal[] values = values();
        return values[Math.floorMod(index, values.length)];
    }
}
