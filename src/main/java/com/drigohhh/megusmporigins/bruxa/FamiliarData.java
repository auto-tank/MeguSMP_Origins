package com.drigohhh.megusmporigins.bruxa;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// O familiar de cada Bruxa Coração, salvo em <mundo>/data/megusmp_origins_familiars.dat: o UUID do gato e, enquanto ele está
// morto esperando para voltar, o corpo dele (o NBT do gato, com nome, dono e coleira) e o gameTime do mundo normal em
// que ele volta. Fica salvo aqui (e não no jogador) porque o gato pode morrer com a bruxa fora do jogo.
// Quando a dona deixa de ser a Bruxa Coração o pacto adormece (asleep): o gato é guardado como na morte (o corpo, com a
// volta liberada na hora) e só volta quando ela for a Bruxa de novo. Se ele não estava carregado quando ela trocou, a
// marca fica salva aqui para ele sumir quando carregar.
public class FamiliarData extends SavedData {
    private static final String NAME = "megusmp_origins_familiars";
    private static final String KEY_LIST = "Familiars";
    private static final String KEY_OWNER = "Owner";
    private static final String KEY_CAT = "Cat";
    private static final String KEY_NAME = "Name";
    private static final String KEY_BODY = "Body";
    private static final String KEY_RESPAWN_AT = "RespawnAt";
    private static final String KEY_ASLEEP = "Asleep";

    public static final class Entry {
        UUID cat;
        // Nome dado com etiqueta (vazio se não tem), para o menu mostrar quando o gato não está carregado
        String name;
        @Nullable
        CompoundTag body;
        long respawnAt;
        // A dona deixou de ser a Bruxa Coração: o gato não pode estar no mundo
        boolean asleep;

        Entry(UUID cat, String name) {
            this.cat = cat;
            this.name = name;
        }

        public UUID cat() {
            return cat;
        }

        public String name() {
            return name;
        }

        public boolean isDead() {
            return body != null;
        }

        @Nullable
        public CompoundTag body() {
            return body;
        }

        public long respawnAt() {
            return respawnAt;
        }

        public boolean asleep() {
            return asleep;
        }
    }

    private final Map<UUID, Entry> entries = new HashMap<>();

    public static FamiliarData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(FamiliarData::new, FamiliarData::load, null),
                NAME
        );
    }

    private static FamiliarData load(CompoundTag tag, HolderLookup.Provider registries) {
        FamiliarData data = new FamiliarData();
        for (Tag raw : tag.getList(KEY_LIST, Tag.TAG_COMPOUND)) {
            CompoundTag item = (CompoundTag) raw;
            if (!item.hasUUID(KEY_OWNER) || !item.hasUUID(KEY_CAT)) {
                continue;
            }
            Entry entry = new Entry(item.getUUID(KEY_CAT), item.getString(KEY_NAME));
            if (item.contains(KEY_BODY, Tag.TAG_COMPOUND)) {
                entry.body = item.getCompound(KEY_BODY);
                entry.respawnAt = item.getLong(KEY_RESPAWN_AT);
            }
            entry.asleep = item.getBoolean(KEY_ASLEEP);
            data.entries.put(item.getUUID(KEY_OWNER), entry);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        entries.forEach((owner, entry) -> {
            CompoundTag item = new CompoundTag();
            item.putUUID(KEY_OWNER, owner);
            item.putUUID(KEY_CAT, entry.cat);
            item.putString(KEY_NAME, entry.name);
            if (entry.body != null) {
                item.put(KEY_BODY, entry.body);
                item.putLong(KEY_RESPAWN_AT, entry.respawnAt);
            }
            if (entry.asleep) {
                item.putBoolean(KEY_ASLEEP, true);
            }
            list.add(item);
        });
        tag.put(KEY_LIST, list);
        return tag;
    }

    @Nullable
    public Entry get(UUID owner) {
        return entries.get(owner);
    }

    public Map<UUID, Entry> entries() {
        return Collections.unmodifiableMap(entries);
    }

    public void bind(UUID owner, UUID cat, String name) {
        entries.put(owner, new Entry(cat, name));
        setDirty();
    }

    public void died(UUID owner, CompoundTag body, String name, long respawnAt) {
        Entry entry = entries.get(owner);
        if (entry != null) {
            entry.body = body;
            entry.name = name;
            entry.respawnAt = respawnAt;
            setDirty();
        }
    }

    public void revived(UUID owner, UUID cat) {
        Entry entry = entries.get(owner);
        if (entry != null) {
            entry.cat = cat;
            entry.body = null;
            entry.respawnAt = 0L;
            setDirty();
        }
    }

    public void delay(UUID owner, long respawnAt) {
        Entry entry = entries.get(owner);
        if (entry != null) {
            entry.respawnAt = respawnAt;
            setDirty();
        }
    }

    public void setAsleep(UUID owner, boolean asleep) {
        Entry entry = entries.get(owner);
        if (entry != null && entry.asleep != asleep) {
            entry.asleep = asleep;
            setDirty();
        }
    }

    public void rename(UUID owner, String name) {
        Entry entry = entries.get(owner);
        if (entry != null && !entry.name.equals(name)) {
            entry.name = name;
            setDirty();
        }
    }

    public boolean remove(UUID owner) {
        boolean removed = entries.remove(owner) != null;
        if (removed) {
            setDirty();
        }
        return removed;
    }
}
