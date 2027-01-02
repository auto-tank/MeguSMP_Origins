package com.drigohhh.megusmporigins.inkling;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.network.InkZonePayload;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Todas as áreas de tinta do servidor (InkZone): até MAX_PER_PLAYER por Inkling, sem limite de tempo. Ficam salvas no
// Overworld e sobrevivem à morte do dono, à saída dele e ao servidor reiniciar; com ele fora do jogo elas ficam paradas.
// Só acabam recolhidas (Descarte e Alternância Local), queimadas inteiras ou se ele deixar de ser um Inkling.
// Aqui fica o tick de todas e o envio aos clientes: cada jogador perto recebe a área inteira uma vez e depois só o que
// muda. O que a área faz com quem está nela: InkSight. As opções do menu: InkWalls, InkTide, InkSoldiers e InkTravel.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class InkZones extends SavedData {
    private static final String NAME = "megusmp_origins_ink_zones";
    public static final int MAX_PER_PLAYER = 2;
    // Até onde os clientes recebem a área
    private static final double VIEW_RANGE = 160.0;
    private static final int VIEWERS_TICKS = 10;
    private static final int SYNC_TICKS = 5;
    private static final int FRIENDS_TICKS = 20;
    private static final int SAVE_TICKS = 100;
    // As marcas das origens levam alguns ticks para voltar ao entrar no jogo
    private static final int STRANGER_TICKS = 10 * 20;

    private final List<InkZone> zones = new ArrayList<>();
    private int nextId = 1;

    // A área do próprio Inkling em que ele está pisando (refeita a cada tick)
    private static final Map<UUID, InkZone> STANDING = PlayerMemory.untilLogout();

    private InkZones() {}

    public static InkZones get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(InkZones::new, InkZones::load), NAME);
    }

    private static InkZones load(CompoundTag tag, HolderLookup.Provider registries) {
        InkZones data = new InkZones();
        data.nextId = Math.max(1, tag.getInt("next_id"));
        for (Tag saved : tag.getList("zones", Tag.TAG_COMPOUND)) {
            InkZone zone = InkZone.load((CompoundTag) saved);
            if (zone != null && !zone.isGone()) {
                data.zones.add(zone);
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        this.zones.forEach(zone -> list.add(zone.save()));
        tag.put("zones", list);
        tag.putInt("next_id", this.nextId);
        return tag;
    }

    // ===== Consultas =====

    List<InkZone> all() {
        return this.zones;
    }

    static List<InkZone> of(ServerPlayer owner) {
        return get(owner.server).zones.stream().filter(zone -> zone.owner.equals(owner.getUUID())).toList();
    }

    @Nullable
    static InkZone byId(ServerPlayer owner, int id) {
        for (InkZone zone : of(owner)) {
            if (zone.id == id) {
                return zone;
            }
        }
        return null;
    }

    // A área dele em que ele está pisando agora
    @Nullable
    static InkZone under(ServerPlayer owner) {
        return STANDING.get(owner.getUUID());
    }

    public static boolean isOnOwnInk(ServerPlayer owner) {
        return STANDING.containsKey(owner.getUUID());
    }

    // ===== Criar e acabar =====

    static InkZone create(ServerPlayer owner, BlockPos floor) {
        InkZones data = get(owner.server);
        InkZone zone = new InkZone(data.nextId++, owner.getUUID(), owner.level().dimension(), floor);
        data.zones.add(zone);
        data.setDirty();
        return zone;
    }

    static void remove(MinecraftServer server, InkZone zone) {
        InkZones data = get(server);
        ServerLevel level = server.getLevel(zone.dimension);
        if (level != null) {
            InkWalls.open(level, zone);
        }
        InkSoldiers.dismiss(zone);
        zone.ended = true;
        data.zones.remove(zone);
        data.setDirty();
        STANDING.values().removeIf(standing -> standing == zone);
        for (UUID viewer : zone.viewers.keySet()) {
            ServerPlayer player = server.getPlayerList().getPlayer(viewer);
            if (player != null) {
                PacketDistributor.sendToPlayer(player, InkZonePayload.gone(zone.id));
            }
        }
        zone.viewers.clear();
    }

    // Para de fazer o que estiver fazendo (a zona fechada é à parte)
    static void stopMode(InkZone zone) {
        if (zone.mode == InkZone.Mode.SOLDIERS) {
            InkSoldiers.dismiss(zone);
        } else if (zone.mode == InkZone.Mode.TRAVEL) {
            InkTravel.forget(zone.owner);
        }
        zone.stopMode();
    }

    // ===== A cada tick =====

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        InkWalls.tickCollapsing(server);
        InkZones data = get(server);
        if (data.zones.isEmpty()) {
            if (!STANDING.isEmpty()) {
                STANDING.clear();
            }
            return;
        }
        long now = server.overworld().getGameTime();
        STANDING.clear();
        for (InkZone zone : List.copyOf(data.zones)) {
            tick(server, zone, now);
        }
        if (now % SAVE_TICKS == 0) {
            data.setDirty();
        }
    }

    private static void tick(MinecraftServer server, InkZone zone, long now) {
        ServerLevel level = server.getLevel(zone.dimension);
        if (level == null) {
            return;
        }
        ServerPlayer owner = server.getPlayerList().getPlayer(zone.owner);
        if (owner != null && owner.isAlive()) {
            zone.strangerTicks = Inkling.isInkling(owner) ? 0 : zone.strangerTicks + 1;
            if (zone.strangerTicks > STRANGER_TICKS) {
                remove(server, zone);
                return;
            }
        }
        boolean here = owner != null && owner.isAlive() && !owner.isSpectator() && owner.level() == level
                && zone.strangerTicks == 0;
        if (!here) {
            InkWalls.open(level, zone);
            // Recolher continua de longe; o resto precisa dele ali
            if (zone.mode == InkZone.Mode.SOLDIERS || zone.mode == InkZone.Mode.TRAVEL) {
                stopMode(zone);
            }
        }
        if (now % FRIENDS_TICKS == 0 || zone.friends.isEmpty()) {
            zone.friends = friends(level, zone);
        }
        if (owner != null && level.isLoaded(zone.center)) {
            zone.tick(level, now);
            if (here) {
                if (zone.covers(owner)) {
                    STANDING.put(owner.getUUID(), zone);
                }
                InkWalls.tick(level, zone, owner, now);
            }
            InkTravel.tick(level, zone, owner, now);
            if (zone.ended) {
                return;
            }
            if (here) {
                InkSight.watch(level, zone, owner, now);
                InkSoldiers.tick(level, zone, owner, now);
            }
        } else if (owner != null && zone.mode == InkZone.Mode.DISCARD) {
            // Longe demais para ver a tinta voltando
            zone.ink.clear();
        }
        if (zone.isGone()) {
            boolean burned = zone.mode == InkZone.Mode.NONE || zone.mode == InkZone.Mode.SOLDIERS;
            remove(server, zone);
            if (owner != null && burned) {
                Inkling.notice(owner, "burned_out");
                owner.playNotifySound(SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.8f, 0.7f);
            }
            return;
        }
        sync(level, zone, now);
    }

    private static Set<UUID> friends(ServerLevel level, InkZone zone) {
        Set<UUID> friends = new HashSet<>();
        friends.add(zone.owner);
        for (ServerPlayer player : level.players()) {
            if (MediadorAllies.isAlly(zone.owner, player)) {
                friends.add(player.getUUID());
            }
        }
        return friends;
    }

    // ===== Os clientes =====

    private static int flags(InkZone zone, UUID viewer) {
        return (zone.shell != null ? InkZonePayload.CLOSED : 0)
                | (zone.friends.contains(viewer) ? InkZonePayload.FRIENDLY : 0)
                | (zone.isBeingEaten() ? InkZonePayload.EATEN : 0)
                | (zone.isBurning() ? InkZonePayload.BURNING : 0);
    }

    private static void sync(ServerLevel level, InkZone zone, long now) {
        InkZonePayload full = null;
        if (now % VIEWERS_TICKS == 0) {
            zone.viewers.keySet().removeIf(id -> {
                ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
                return player == null || player.level() != level || zone.distanceSqr(player.position()) > VIEW_RANGE * VIEW_RANGE * 1.2;
            });
            for (ServerPlayer player : level.players()) {
                if (!zone.viewers.containsKey(player.getUUID())
                        && zone.distanceSqr(player.position()) <= VIEW_RANGE * VIEW_RANGE) {
                    if (full == null) {
                        full = InkZonePayload.full(zone.id, zone.owner, zone.center, pack(zone, zone.ink));
                    }
                    int flags = flags(zone, player.getUUID());
                    PacketDistributor.sendToPlayer(player, full.with(flags, wallRadius(zone)));
                    zone.viewers.put(player.getUUID(), flags);
                }
            }
        }
        if (now % SYNC_TICKS != 0) {
            return;
        }
        boolean cells = !zone.added.isEmpty() || !zone.removed.isEmpty();
        InkZonePayload delta = cells ? InkZonePayload.delta(zone.id, zone.owner, zone.center, pack(zone, zone.added),
                packColumns(zone)) : InkZonePayload.delta(zone.id, zone.owner, zone.center, new int[0], new int[0]);
        for (Map.Entry<UUID, Integer> viewer : zone.viewers.entrySet()) {
            int flags = flags(zone, viewer.getKey());
            if (!cells && flags == viewer.getValue()) {
                continue;
            }
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(viewer.getKey());
            if (player != null) {
                PacketDistributor.sendToPlayer(player, delta.with(flags, wallRadius(zone)));
                viewer.setValue(flags);
            }
        }
        zone.added.clear();
        zone.removed.clear();
        if (zone.dirty) {
            zone.dirty = false;
            get(level.getServer()).setDirty();
        }
    }

    private static float wallRadius(InkZone zone) {
        return zone.shell == null ? 0.0f : (float) zone.shell.radius;
    }

    private static int[] pack(InkZone zone, Long2IntOpenHashMap cells) {
        int[] packed = new int[cells.size()];
        int i = 0;
        for (Long2IntMap.Entry cell : cells.long2IntEntrySet()) {
            packed[i++] = InkZonePayload.cell(ChunkPos.getX(cell.getLongKey()) - zone.center.getX(),
                    cell.getIntValue() - zone.center.getY(), ChunkPos.getZ(cell.getLongKey()) - zone.center.getZ());
        }
        return packed;
    }

    private static int[] packColumns(InkZone zone) {
        int[] packed = new int[zone.removed.size()];
        int i = 0;
        for (long column : zone.removed) {
            packed[i++] = InkZonePayload.cell(ChunkPos.getX(column) - zone.center.getX(), 0,
                    ChunkPos.getZ(column) - zone.center.getZ());
        }
        return packed;
    }

    // O cliente esquece tudo ao trocar de mundo: a área vai inteira de novo
    private static void forgetViewer(ServerPlayer player) {
        for (InkZone zone : get(player.server).zones) {
            zone.viewers.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            forgetViewer(player);
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            forgetViewer(player);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            forgetViewer(player);
            rest(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !event.isCanceled()) {
            rest(player);
        }
    }

    // Morreu ou saiu: as áreas ficam, mas param de fazer o que estavam fazendo
    private static void rest(ServerPlayer owner) {
        for (InkZone zone : of(owner)) {
            ServerLevel level = owner.server.getLevel(zone.dimension);
            if (level != null) {
                InkWalls.open(level, zone);
            }
            if (zone.mode != InkZone.Mode.NONE) {
                stopMode(zone);
            }
        }
    }

    // O nome da dimensão de uma área, para o menu
    static Component dimensionName(ResourceKey<Level> dimension) {
        return Component.translatableWithFallback("dimension." + dimension.location().toLanguageKey(),
                dimension.location().getPath());
    }
}
