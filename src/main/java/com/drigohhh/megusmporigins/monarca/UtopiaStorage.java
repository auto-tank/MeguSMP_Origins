package com.drigohhh.megusmporigins.monarca;

import com.drigohhh.megusmporigins.registry.monarca.MonarcaRegistry;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.util.INBTSerializable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// Utopia Assombrada: os orbes que o jogador guardou, presos a ele como attachment do NeoForge. Guarda também a última
// convocação (as bestas convocadas na última vez que o baú foi aberto, ver UtopiaMenu), que um toque na skill 2
// convoca de novo de uma vez.
// Guarda sempre o dobro dos orbes, mas só o Evoluído usa a segunda metade (capacity): quem perde a evolução não vê nem
// convoca os orbes de lá, e eles voltam com ela.
public class UtopiaStorage extends SimpleContainer implements INBTSerializable<CompoundTag> {
    private static final int ROWS = 3;
    private static final int EVOLVED_ROWS = 6;
    private static final int SIZE = EVOLVED_ROWS * 9;
    private static final String LAST_SUMMON_KEY = "LastSummon";

    // Os beastIds (SpectralOrbItem.beastId) da última convocação, na ordem em que foram convocados
    private final List<UUID> lastSummon = new ArrayList<>();

    public UtopiaStorage() {
        super(SIZE);
    }

    public static UtopiaStorage of(Player player) {
        return player.getData(MonarcaRegistry.UTOPIA);
    }

    // Quantos espaços o jogador pode usar (os primeiros): 27, e 54 no Evoluído
    public static int capacity(Player player) {
        return (MistBar.isEvolved(player) ? EVOLVED_ROWS : ROWS) * 9;
    }

    public List<UUID> lastSummon() {
        return List.copyOf(lastSummon);
    }

    public void setLastSummon(List<UUID> beasts) {
        lastSummon.clear();
        lastSummon.addAll(beasts);
    }

    @Override
    public CompoundTag serializeNBT(HolderLookup.Provider provider) {
        CompoundTag tag = ContainerHelper.saveAllItems(new CompoundTag(), getItems(), provider);
        ListTag last = new ListTag();
        for (UUID beast : lastSummon) {
            last.add(NbtUtils.createUUID(beast));
        }
        tag.put(LAST_SUMMON_KEY, last);
        return tag;
    }

    @Override
    public void deserializeNBT(HolderLookup.Provider provider, CompoundTag tag) {
        getItems().clear();
        ContainerHelper.loadAllItems(tag, getItems(), provider);
        lastSummon.clear();
        for (Tag beast : tag.getList(LAST_SUMMON_KEY, Tag.TAG_INT_ARRAY)) {
            lastSummon.add(NbtUtils.loadUUID(beast));
        }
    }
}
