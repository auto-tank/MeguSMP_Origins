package com.drigohhh.megusmporigins.inkling;

import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Uma área de tinta no chão (InkZones guarda todas). Nenhum bloco do mundo muda: ela é a lista das colunas (x, z) pintadas
// e a altura do chão de cada uma, e o cliente desenha a tinta por cima (client/InkZoneRenderer).
// - Cresce do centro para fora, de bloco em bloco pelo chão (InkGround), até MAX_RADIUS em SPREAD_TICKS. A borda é
//   irregular, como uma mancha.
// - Acompanha o chão: se ele muda (cavaram, construíram, jogaram água), a coluna é refeita em até 1s.
// - Lava e fogo encostados nela a queimam: a cada BURN_TICKS, mais uma camada, a partir de onde eles estão. O que queimou
//   vira cinza (ash) e só volta a ser tinta quando o calor some ou é coberto.
// - Ao ser recolhida (o Alternância Local e o Descarte), some de fora para dentro, na direção do dono.
public final class InkZone {
    public static final int MAX_RADIUS = 24;
    static final int SPREAD_TICKS = 20 * 20;
    static final int GROW_TICKS = 5;
    static final int BURN_TICKS = 20;
    private static final double START_RADIUS = 1.6;
    private static final int SETTLED_CHECK_TICKS = 40;
    private static final int MAX_HEIGHT = 30;
    // Uma volta inteira da conferência do chão
    private static final int SCAN_TICKS = 20;
    // Até quanto acima do chão alguém ainda está na área (um pulo, um cavalo)
    private static final double REACH_UP = 4.0;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int[][] CORNERS = {{1, 1}, {-1, 1}, {1, -1}, {-1, -1}};

    // O que a área está fazendo: só uma coisa por vez (a zona fechada, closed, é à parte)
    public enum Mode { NONE, SOLDIERS, TRAVEL, DISCARD }

    final int id;
    final UUID owner;
    final ResourceKey<Level> dimension;
    final BlockPos center;
    // Coluna (ChunkPos.asLong de x, z) → Y do bloco do chão
    final Long2IntOpenHashMap ink = new Long2IntOpenHashMap();
    private final Long2IntOpenHashMap ash = new Long2IntOpenHashMap();
    // As posições de lava e fogo encostadas, e as colunas por onde o fogo está passando agora
    private final LongOpenHashSet heat = new LongOpenHashSet();
    private final LongOpenHashSet hot = new LongOpenHashSet();
    double radius = START_RADIUS;
    boolean settled;
    private boolean oddRing;

    Mode mode = Mode.NONE;
    int modeTicks;
    // Ao ser recolhida: até onde ia a tinta quando começou
    private double eatenFrom;
    // A área de chegada do Alternância Local
    int travelTo;

    // A zona fechada (InkWalls); null = aberta
    @Nullable
    InkWalls.Shell shell;

    // Quem está nela agora (há quantos ticks) e quem já foi marcado, até a área sumir
    final Map<UUID, Integer> inside = new HashMap<>();
    final Set<UUID> marked = new HashSet<>();
    // O dono e os aliados dele que estão no jogo: passam pela parede
    Set<UUID> friends = Set.of();
    final List<Entity> soldiers = new ArrayList<>();
    int strangerTicks;
    // Já saiu da lista do InkZones
    boolean ended;

    // O que mudou desde o último envio aos clientes, e quem já a recebeu inteira
    final Long2IntOpenHashMap added = new Long2IntOpenHashMap();
    final LongOpenHashSet removed = new LongOpenHashSet();
    final Map<UUID, Integer> viewers = new HashMap<>();
    boolean dirty = true;

    private long[] scan = {};
    private int scanned;

    InkZone(int id, UUID owner, ResourceKey<Level> dimension, BlockPos center) {
        this.id = id;
        this.owner = owner;
        this.dimension = dimension;
        this.center = center.immutable();
        setInk(ChunkPos.asLong(center.getX(), center.getZ()), center.getY());
    }

    // ===== Consultas =====

    boolean isGone() {
        return this.ink.isEmpty();
    }

    boolean isBurning() {
        return !this.hot.isEmpty();
    }

    // Do tamanho máximo e inteira: a velocidade do dono sobe
    boolean isFull() {
        return this.radius >= MAX_RADIUS && this.ash.isEmpty() && this.heat.isEmpty() && !isBeingEaten();
    }

    boolean isBeingEaten() {
        return this.mode == Mode.TRAVEL || this.mode == Mode.DISCARD;
    }

    int percent() {
        return (int) Math.round(100.0 * Math.min(1.0, this.ink.size() / (Math.PI * MAX_RADIUS * MAX_RADIUS * 0.84)));
    }

    boolean covers(Entity entity) {
        long column = ChunkPos.asLong(entity.getBlockX(), entity.getBlockZ());
        int floor = this.ink.getOrDefault(column, InkGround.NONE);
        return floor != InkGround.NONE && entity.getY() >= floor - 0.1 && entity.getY() <= floor + 1 + REACH_UP;
    }

    // Alguma coluna da área (ou da cinza dela) a até reach blocos desta
    boolean nearColumn(BlockPos pos, int reach) {
        for (int x = -reach; x <= reach; x++) {
            for (int z = -reach; z <= reach; z++) {
                long column = ChunkPos.asLong(pos.getX() + x, pos.getZ() + z);
                if (this.ink.containsKey(column) || this.ash.containsKey(column)) {
                    return true;
                }
            }
        }
        return false;
    }

    // Na área ou a até reach blocos dela
    boolean isNear(Entity entity, int reach) {
        for (int x = -reach; x <= reach; x++) {
            for (int z = -reach; z <= reach; z++) {
                int floor = this.ink.getOrDefault(ChunkPos.asLong(entity.getBlockX() + x, entity.getBlockZ() + z), InkGround.NONE);
                if (floor != InkGround.NONE && Math.abs(entity.getY() - floor - 1) <= REACH_UP + reach) {
                    return true;
                }
            }
        }
        return false;
    }

    double distanceSqr(Vec3 pos) {
        double dx = pos.x - this.center.getX() - 0.5;
        double dz = pos.z - this.center.getZ() - 0.5;
        return dx * dx + dz * dz;
    }

    // Um lugar de pé na tinta, o mais perto possível do centro
    @Nullable
    Vec3 standingSpot(ServerLevel level, Entity who) {
        Vec3 best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Long2IntMap.Entry cell : this.ink.long2IntEntrySet()) {
            int x = ChunkPos.getX(cell.getLongKey());
            int z = ChunkPos.getZ(cell.getLongKey());
            double distance = Mth.square(x - this.center.getX()) + Mth.square(z - this.center.getZ());
            if (distance >= bestDistance) {
                continue;
            }
            Vec3 spot = top(level, x, cell.getIntValue(), z);
            if (level.noCollision(who, who.getDimensions(who.getPose()).makeBoundingBox(spot))) {
                best = spot;
                bestDistance = distance;
            }
        }
        return best;
    }

    static Vec3 top(ServerLevel level, int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        double height = level.getBlockState(pos).getCollisionShape(level, pos).max(Direction.Axis.Y);
        return new Vec3(x + 0.5, y + Math.clamp(height, 0.0, 1.0), z + 0.5);
    }

    // ===== Crescer =====

    private void setInk(long column, int y) {
        this.ink.put(column, y);
        this.ash.remove(column);
        this.added.put(column, y);
        this.removed.remove(column);
        this.dirty = true;
    }

    private void removeInk(long column) {
        if (this.ink.containsKey(column)) {
            this.ink.remove(column);
            this.added.remove(column);
            this.removed.add(column);
            this.dirty = true;
            this.settled = false;
        }
    }

    // A borda de uma mancha: o raio varia um pouco com a direção, sempre do mesmo jeito na mesma área
    private boolean isWithin(int x, int z) {
        if (this.shell != null) {
            // Fechada, a tinta encosta na parede
            return InkWalls.isBehind(this.shell, x, z);
        }
        double dx = x - this.center.getX();
        double dz = z - this.center.getZ();
        double angle = Math.atan2(dz, dx);
        double wobble = Math.sin(angle * 3 + this.id * 1.7) + 0.8 * Math.sin(angle * 5 - this.id * 0.9)
                + 0.5 * Math.sin(angle * 11 + this.id * 2.3);
        double edge = this.radius * (0.94 + 0.026 * wobble);
        return dx * dx + dz * dz <= edge * edge;
    }

    void tick(ServerLevel level, long now) {
        check(level);
        if (now % BURN_TICKS == 0) {
            burn(level);
        }
        if (now % GROW_TICKS == 0 && !isBeingEaten()) {
            // Fechada, ela não passa das paredes
            if (this.radius < MAX_RADIUS && this.shell == null) {
                this.radius = Math.min(MAX_RADIUS, this.radius + (MAX_RADIUS - START_RADIUS) * GROW_TICKS / SPREAD_TICKS);
                this.settled = false;
            }
            if (!this.settled || now % SETTLED_CHECK_TICKS == 0) {
                this.settled = !grow(level) && this.radius >= MAX_RADIUS;
            }
        }
    }

    // Uma camada a mais em volta do que já é tinta
    private boolean grow(ServerLevel level) {
        Long2IntOpenHashMap fresh = new Long2IntOpenHashMap();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (Long2IntMap.Entry cell : this.ink.long2IntEntrySet()) {
            int x = ChunkPos.getX(cell.getLongKey());
            int z = ChunkPos.getZ(cell.getLongKey());
            for (int[] side : SIDES) {
                int nextX = x + side[0];
                int nextZ = z + side[1];
                long next = ChunkPos.asLong(nextX, nextZ);
                if (this.ink.containsKey(next) || fresh.containsKey(next) || this.hot.contains(next)
                        || !isWithin(nextX, nextZ) || !level.isLoaded(pos.set(nextX, cell.getIntValue(), nextZ))) {
                    continue;
                }
                int y = InkGround.floorFrom(level, nextX, nextZ, cell.getIntValue(), this.heat);
                if (y != InkGround.NONE && Math.abs(y - this.center.getY()) <= MAX_HEIGHT) {
                    fresh.put(next, y);
                }
            }
        }
        for (Long2IntMap.Entry cell : fresh.long2IntEntrySet()) {
            setInk(cell.getLongKey(), cell.getIntValue());
        }
        return !fresh.isEmpty();
    }

    // ===== Acompanhar o chão =====

    // Um pedaço da área por tick, a área inteira em SCAN_TICKS
    private void check(ServerLevel level) {
        if (this.scanned >= this.scan.length) {
            LongArrayList all = new LongArrayList(this.ink.size() + this.ash.size());
            all.addAll(this.ink.keySet());
            all.addAll(this.ash.keySet());
            this.scan = all.toLongArray();
            this.scanned = 0;
        }
        int until = Math.min(this.scan.length, this.scanned + this.scan.length / SCAN_TICKS + 1);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (; this.scanned < until; this.scanned++) {
            long column = this.scan[this.scanned];
            if (this.ink.containsKey(column)) {
                checkColumn(level, pos, column, this.ink.get(column), false);
            } else if (this.ash.containsKey(column)) {
                checkColumn(level, pos, column, this.ash.get(column), true);
            }
        }
    }

    private void checkColumn(ServerLevel level, BlockPos.MutableBlockPos pos, long column, int y, boolean burned) {
        int x = ChunkPos.getX(column);
        int z = ChunkPos.getZ(column);
        if (!level.isLoaded(pos.set(x, y, z))) {
            return;
        }
        BlockState above = level.getBlockState(pos.set(x, y + 1, z));
        if (InkGround.isHeat(above)) {
            this.heat.add(pos.asLong());
            return;
        }
        for (int[] side : SIDES) {
            if (!this.ink.containsKey(ChunkPos.asLong(x + side[0], z + side[1])) && isWithin(x + side[0], z + side[1])) {
                for (int up = 1; up >= 0; up--) {
                    pos.set(x + side[0], y + up, z + side[1]);
                    if (level.isLoaded(pos) && InkGround.isHeat(level.getBlockState(pos))) {
                        this.heat.add(pos.asLong());
                    }
                }
            }
        }
        if (burned) {
            return;
        }
        pos.set(x, y, z);
        BlockState floor = level.getBlockState(pos);
        boolean standing = InkGround.isFloor(level, pos, floor);
        pos.setY(y + 1);
        if (standing && !InkGround.isFloor(level, pos, above) && above.getFluidState().isEmpty()) {
            return;
        }
        int moved = InkGround.floorFrom(level, x, z, y, this.heat);
        if (moved == InkGround.NONE) {
            removeInk(column);
        } else if (moved != y) {
            setInk(column, moved);
        }
    }

    // ===== Queimar =====

    private void burn(ServerLevel level) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        this.heat.removeIf(where -> level.isLoaded(pos.set(where)) && !InkGround.isHeat(level.getBlockState(pos)));
        boolean wasBurning = !this.hot.isEmpty();
        this.hot.clear();
        if (this.heat.isEmpty()) {
            if (wasBurning) {
                this.dirty = true;
            }
            this.settled &= !wasBurning;
            return;
        }
        this.settled = false;
        // Do calor, por dentro da cinza, até a borda da tinta: só queima o que ainda está ligado a uma chama acesa
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        LongOpenHashSet burning = new LongOpenHashSet();
        LongIterator sources = this.heat.iterator();
        while (sources.hasNext()) {
            pos.set(sources.nextLong());
            long column = ChunkPos.asLong(pos.getX(), pos.getZ());
            if (this.hot.add(column)) {
                queue.enqueue(column);
                if (this.ink.containsKey(column)) {
                    burning.add(column);
                }
            }
        }
        this.oddRing = !this.oddRing;
        while (!queue.isEmpty()) {
            long column = queue.dequeueLong();
            spreadHeat(column, SIDES, queue, burning);
            if (this.oddRing) {
                spreadHeat(column, CORNERS, queue, burning);
            }
        }
        for (long column : burning.toLongArray()) {
            int y = this.ink.get(column);
            removeInk(column);
            this.ash.put(column, y);
            this.hot.add(column);
        }
        if (!wasBurning) {
            this.dirty = true;
        }
    }

    private void spreadHeat(long column, int[][] around, LongArrayFIFOQueue queue, LongOpenHashSet burning) {
        int x = ChunkPos.getX(column);
        int z = ChunkPos.getZ(column);
        for (int[] side : around) {
            long next = ChunkPos.asLong(x + side[0], z + side[1]);
            if (this.ash.containsKey(next)) {
                if (this.hot.add(next)) {
                    queue.enqueue(next);
                }
            } else if (this.ink.containsKey(next)) {
                burning.add(next);
            }
        }
    }

    // As chamas que a estão queimando (Darken as cobre com tinta)
    List<BlockPos> heatSources() {
        List<BlockPos> list = new ArrayList<>(this.heat.size());
        for (long where : this.heat) {
            list.add(BlockPos.of(where));
        }
        return list;
    }

    // Cobertas: a tinta volta a crescer por cima
    void cool() {
        this.heat.clear();
        this.hot.clear();
        this.settled = false;
        this.dirty = true;
    }

    // ===== Ser recolhida =====

    void startEating(Mode how, Vec3 toward) {
        this.mode = how;
        this.modeTicks = 0;
        this.eatenFrom = 1.0;
        for (long column : this.ink.keySet()) {
            this.eatenFrom = Math.max(this.eatenFrom, distance(column, toward));
        }
        this.dirty = true;
    }

    // done de 0 a 1. Só sobra a tinta a até (1 - done) da distância inicial do dono (e sempre a coluna mais perto dele)
    void eat(Vec3 toward, double done) {
        double keep = Math.max(1.0, (this.eatenFrom + 0.5) * (1.0 - done));
        long nearest = 0L;
        double least = Double.MAX_VALUE;
        for (long column : this.ink.keySet()) {
            double distance = distance(column, toward);
            if (distance < least) {
                least = distance;
                nearest = column;
            }
        }
        for (long column : this.ink.keySet().toLongArray()) {
            if (column != nearest && distance(column, toward) > keep) {
                removeInk(column);
            }
        }
    }

    private static double distance(long column, Vec3 to) {
        double dx = ChunkPos.getX(column) + 0.5 - to.x;
        double dz = ChunkPos.getZ(column) + 0.5 - to.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    // Interrompida: o que foi recolhido volta a se espalhar
    void stopMode() {
        this.mode = Mode.NONE;
        this.modeTicks = 0;
        this.settled = false;
        this.dirty = true;
    }

    // ===== Salvar =====

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("id", this.id);
        tag.putUUID("owner", this.owner);
        tag.putString("dimension", this.dimension.location().toString());
        tag.putLong("center", this.center.asLong());
        tag.putDouble("radius", this.radius);
        putCells(tag, "ink", this.ink);
        putCells(tag, "ash", this.ash);
        return tag;
    }

    private static void putCells(CompoundTag tag, String name, Long2IntOpenHashMap cells) {
        long[] columns = new long[cells.size()];
        int[] heights = new int[cells.size()];
        int i = 0;
        for (Long2IntMap.Entry cell : cells.long2IntEntrySet()) {
            columns[i] = cell.getLongKey();
            heights[i++] = cell.getIntValue();
        }
        tag.putLongArray(name, columns);
        tag.put(name + "_y", new IntArrayTag(heights));
    }

    @Nullable
    static InkZone load(CompoundTag tag) {
        ResourceLocation dimension = ResourceLocation.tryParse(tag.getString("dimension"));
        if (dimension == null || !tag.hasUUID("owner")) {
            return null;
        }
        InkZone zone = new InkZone(tag.getInt("id"), tag.getUUID("owner"),
                ResourceKey.create(Registries.DIMENSION, dimension), BlockPos.of(tag.getLong("center")));
        zone.radius = tag.getDouble("radius");
        zone.ink.clear();
        readCells(tag, "ink", zone.ink);
        readCells(tag, "ash", zone.ash);
        zone.added.clear();
        return zone;
    }

    private static void readCells(CompoundTag tag, String name, Long2IntOpenHashMap cells) {
        long[] columns = tag.getLongArray(name);
        int[] heights = tag.getIntArray(name + "_y");
        for (int i = 0; i < Math.min(columns.length, heights.length); i++) {
            cells.put(columns[i], heights[i]);
        }
    }
}
