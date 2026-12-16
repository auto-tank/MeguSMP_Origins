package com.drigohhh.megusmporigins.admin;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

// Lista de jogadores escondidos do Tab, salva em <mundo>/data/megusmp_origins_tabhide.dat
public class TabHideData extends SavedData {
    private static final String NAME = "megusmp_origins_tabhide";
    private static final String KEY_HIDDEN = "Hidden";

    private final Set<UUID> hidden = new HashSet<>();

    public static TabHideData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(TabHideData::new, TabHideData::load, null),
                NAME
        );
    }

    private static TabHideData load(CompoundTag tag, HolderLookup.Provider registries) {
        TabHideData data = new TabHideData();
        for (Tag entry : tag.getList(KEY_HIDDEN, Tag.TAG_INT_ARRAY)) {
            data.hidden.add(NbtUtils.loadUUID(entry));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (UUID uuid : hidden) {
            list.add(NbtUtils.createUUID(uuid));
        }
        tag.put(KEY_HIDDEN, list);
        return tag;
    }

    public boolean isHidden(UUID uuid) {
        return hidden.contains(uuid);
    }

    public Set<UUID> getHidden() {
        return Collections.unmodifiableSet(hidden);
    }

    // Retorna true se o estado mudou
    public boolean setHidden(UUID uuid, boolean hide) {
        boolean changed = hide ? hidden.add(uuid) : hidden.remove(uuid);
        if (changed) {
            setDirty();
        }
        return changed;
    }
}
