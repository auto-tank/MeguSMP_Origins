package com.drigohhh.megusmporigins.minhoca;

import net.minecraft.world.item.Item;

import static com.drigohhh.megusmporigins.registry.minhoca.MinhocaRegistry.CATALYST_ITEM;
import static com.drigohhh.megusmporigins.registry.minhoca.MinhocaRegistry.COMPLETE_CATALYST_ITEM;
import static com.drigohhh.megusmporigins.registry.minhoca.MinhocaRegistry.IMPROVED_CATALYST_ITEM;

// Os três catalisadores espaciais. O alcance é em chunks a partir do dele: 1 = ele e os 8 em volta (3x3), 2 = mais os 16 em
// volta desses (5x5).
public enum CatalystTier {
    NORMAL(0),
    IMPROVED(3),
    COMPLETE(7);

    // O estágio (WormStage) em que ele pode ser colocado
    public final int minStage;

    CatalystTier(int minStage) {
        this.minStage = minStage;
    }

    public int radius(int stage) {
        return switch (this) {
            case NORMAL -> 1;
            case IMPROVED -> stage >= 5 ? 3 : 2;
            case COMPLETE -> 4;
        };
    }

    public Item item() {
        return switch (this) {
            case NORMAL -> CATALYST_ITEM.get();
            case IMPROVED -> IMPROVED_CATALYST_ITEM.get();
            case COMPLETE -> COMPLETE_CATALYST_ITEM.get();
        };
    }

    public static CatalystTier byIndex(int index) {
        CatalystTier[] values = values();
        return index >= 0 && index < values.length ? values[index] : NORMAL;
    }
}
