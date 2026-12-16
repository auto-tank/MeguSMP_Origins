package com.drigohhh.megusmporigins.monarca;

import com.drigohhh.megusmporigins.registry.monarca.MonarcaRegistry;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.util.INBTSerializable;

// Utopia Assombrada: os orbes que o jogador guardou, presos a ele como attachment do NeoForge
public class UtopiaStorage extends SimpleContainer implements INBTSerializable<CompoundTag> {
    public static final int ROWS = 3;
    public static final int SIZE = ROWS * 9;

    public UtopiaStorage() {
        super(SIZE);
    }

    public static UtopiaStorage of(Player player) {
        return player.getData(MonarcaRegistry.UTOPIA);
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        return ContainerHelper.saveAllItems(new CompoundTag(), getItems(), provider);
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        getItems().clear();
        ContainerHelper.loadAllItems(tag, getItems(), provider);
    }
}
