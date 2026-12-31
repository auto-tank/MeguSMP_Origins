package com.drigohhh.megusmporigins.pinoquio;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Cada Pinóquio fora do normal (petrificado ou em forma de coração), salvo com o mundo: o Órgão P pode estar por aí
// com o dono offline, e as cópias de vidas passadas precisam saber que não valem mais. Sem registro, ele está normal.
public final class HeartRecords extends SavedData {
    private static final String NAME = MeguSMPOrigins.MODID + "_clockwork_hearts";

    // Onde o Órgão P está: no chão, com um jogador, num bloco-container ou sumido (só a última posição)
    public enum Where { GROUND, CARRIED, CONTAINER, UNKNOWN }

    public static final class Record {
        public final UUID owner;
        public final String ownerName;
        // Vida atual do Órgão P: as cópias com outra vida viram pó
        public UUID life;
        public boolean heartForm;
        public long petrifiedAt;
        public Pose pose = Pose.STANDING;

        public Where where = Where.UNKNOWN;
        public ResourceKey<Level> dimension = Level.OVERWORLD;
        public Vec3 position = Vec3.ZERO;
        @Nullable
        public UUID heartEntity;
        // Último jogador que teve o Órgão P
        @Nullable
        public UUID carrier;

        @Nullable
        public UUID statue;
        public ResourceKey<Level> statueDimension = Level.OVERWORLD;
        public Vec3 statuePosition = Vec3.ZERO;
        public boolean statueLost;

        // O que aconteceu com o Órgão P enquanto o dono estava offline
        public boolean becomeHeartOnLogin;
        public boolean diesOnLogin;
        // Pinóquio Evoluído ao parar (guardado aqui porque ele pode estar offline quando o Órgão P cai no vazio) e, se
        // o Órgão P caiu no vazio com ele offline, ele revive ao entrar
        public boolean evolved;
        public boolean revivesOnLogin;

        Record(UUID owner, String ownerName, UUID life) {
            this.owner = owner;
            this.ownerName = ownerName;
            this.life = life;
        }
    }

    private final Map<UUID, Record> records = new HashMap<>();

    public static HeartRecords get(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(new SavedData.Factory<>(HeartRecords::new, HeartRecords::load, null), NAME);
    }

    @Nullable
    public Record get(UUID owner) {
        return records.get(owner);
    }

    public Record start(UUID owner, String ownerName, UUID life) {
        Record record = new Record(owner, ownerName, life);
        records.put(owner, record);
        setDirty();
        return record;
    }

    public void remove(UUID owner) {
        if (records.remove(owner) != null) {
            setDirty();
        }
    }

    public Collection<Record> all() {
        return records.values();
    }

    private static HeartRecords load(CompoundTag tag, HolderLookup.Provider registries) {
        HeartRecords data = new HeartRecords();
        ListTag list = tag.getList("Records", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            Record record = read(list.getCompound(i));
            data.records.put(record.owner, record);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Record record : records.values()) {
            list.add(write(record));
        }
        tag.put("Records", list);
        return tag;
    }

    private static CompoundTag write(Record record) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Owner", record.owner);
        tag.putString("OwnerName", record.ownerName);
        tag.putUUID("Life", record.life);
        tag.putBoolean("HeartForm", record.heartForm);
        tag.putLong("PetrifiedAt", record.petrifiedAt);
        tag.putString("Pose", record.pose.name());
        tag.putString("Where", record.where.name());
        tag.putString("Dimension", record.dimension.location().toString());
        tag.put("Position", vec(record.position));
        if (record.heartEntity != null) {
            tag.putUUID("HeartEntity", record.heartEntity);
        }
        if (record.carrier != null) {
            tag.putUUID("Carrier", record.carrier);
        }
        if (record.statue != null) {
            tag.putUUID("Statue", record.statue);
        }
        tag.putString("StatueDimension", record.statueDimension.location().toString());
        tag.put("StatuePosition", vec(record.statuePosition));
        tag.putBoolean("StatueLost", record.statueLost);
        tag.putBoolean("BecomeHeartOnLogin", record.becomeHeartOnLogin);
        tag.putBoolean("DiesOnLogin", record.diesOnLogin);
        tag.putBoolean("Evolved", record.evolved);
        tag.putBoolean("RevivesOnLogin", record.revivesOnLogin);
        return tag;
    }

    private static Record read(CompoundTag tag) {
        Record record = new Record(tag.getUUID("Owner"), tag.getString("OwnerName"), tag.getUUID("Life"));
        record.heartForm = tag.getBoolean("HeartForm");
        record.petrifiedAt = tag.getLong("PetrifiedAt");
        record.pose = parse(Pose.class, tag.getString("Pose"), Pose.STANDING);
        record.where = parse(Where.class, tag.getString("Where"), Where.UNKNOWN);
        record.dimension = dimension(tag.getString("Dimension"));
        record.position = vec(tag.getList("Position", Tag.TAG_DOUBLE));
        record.heartEntity = tag.hasUUID("HeartEntity") ? tag.getUUID("HeartEntity") : null;
        record.carrier = tag.hasUUID("Carrier") ? tag.getUUID("Carrier") : null;
        record.statue = tag.hasUUID("Statue") ? tag.getUUID("Statue") : null;
        record.statueDimension = dimension(tag.getString("StatueDimension"));
        record.statuePosition = vec(tag.getList("StatuePosition", Tag.TAG_DOUBLE));
        record.statueLost = tag.getBoolean("StatueLost");
        record.becomeHeartOnLogin = tag.getBoolean("BecomeHeartOnLogin");
        record.diesOnLogin = tag.getBoolean("DiesOnLogin");
        record.evolved = tag.getBoolean("Evolved");
        record.revivesOnLogin = tag.getBoolean("RevivesOnLogin");
        return record;
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String name, E fallback) {
        try {
            return Enum.valueOf(type, name);
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    private static ResourceKey<Level> dimension(String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        return location == null ? Level.OVERWORLD : ResourceKey.create(Registries.DIMENSION, location);
    }

    private static ListTag vec(Vec3 vec) {
        ListTag list = new ListTag();
        list.add(DoubleTag.valueOf(vec.x));
        list.add(DoubleTag.valueOf(vec.y));
        list.add(DoubleTag.valueOf(vec.z));
        return list;
    }

    private static Vec3 vec(ListTag list) {
        return list.size() == 3 ? new Vec3(list.getDouble(0), list.getDouble(1), list.getDouble(2)) : Vec3.ZERO;
    }
}
