package com.drigohhh.megusmporigins.inkling.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.inkling.InkWalls;
import com.drigohhh.megusmporigins.network.InkZonePayload;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// As áreas de tinta que este cliente conhece (o InkZonePayload conta o que mudou). Cada coluna nova cresce como um pingo
// por GROW_TICKS e a que some encolhe por SHRINK_TICKS; o resto fica numa malha pronta (InkZoneMesh), refeita só quando
// algo muda e a cada REFRESH_TICKS (o chão e a luz). InkZoneRenderer desenha as duas coisas.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class InkZoneView {
    static final int GROW_TICKS = 9;
    static final int SHRINK_TICKS = 9;
    private static final int REBUILD_TICKS = 3;
    private static final int REFRESH_TICKS = 40;
    private static final double PARTICLE_RANGE = 48.0;

    static final class Cell {
        int y;
        final int bornAt;
        // -1 = viva
        int diesAt = -1;
        boolean inMesh;

        Cell(int y, int bornAt) {
            this.y = y;
            this.bornAt = bornAt;
        }

        // De 0 a 1: o tamanho do pingo
        float size(float time) {
            return this.diesAt >= 0 ? 1.0f - (time - this.diesAt) / SHRINK_TICKS : (time - this.bornAt) / GROW_TICKS;
        }
    }

    private static final Map<Integer, InkZoneView> ZONES = new HashMap<>();
    @Nullable
    private static ClientLevel level;
    private static int ticks;

    final BlockPos center;
    private final UUID owner;
    final Long2ObjectOpenHashMap<Cell> cells = new Long2ObjectOpenHashMap<>();
    // As colunas que ainda não estão (ou já não estão) na malha
    final Long2ObjectOpenHashMap<Cell> loose = new Long2ObjectOpenHashMap<>();
    InkZoneMesh mesh = InkZoneMesh.EMPTY;
    private int builtAt = -1000;
    private boolean changed = true;
    private boolean leaving;
    private int flags;

    private InkZoneView(BlockPos center, UUID owner) {
        this.center = center;
        this.owner = owner;
    }

    static Collection<InkZoneView> all() {
        return ZONES.values();
    }

    static int ticks() {
        return ticks;
    }

    // ===== O que o servidor conta =====

    public static void receive(InkZonePayload payload) {
        forgetOldLevel();
        InkZoneView zone = ZONES.get(payload.id());
        if (payload.kind() == InkZonePayload.GONE) {
            InkWalls.setClientView(payload.id(), null);
            if (zone != null) {
                // Some com calma, como o resto
                zone.leaving = true;
                for (long column : zone.cells.keySet().toLongArray()) {
                    zone.remove(column);
                }
            }
            return;
        }
        if (zone == null || !zone.center.equals(payload.center())) {
            zone = new InkZoneView(payload.center(), payload.owner());
            ZONES.put(payload.id(), zone);
        }
        zone.leaving = false;
        zone.flags = payload.flags();
        if (payload.kind() == InkZonePayload.FULL) {
            Long2ObjectOpenHashMap<Cell> known = new Long2ObjectOpenHashMap<>(zone.cells);
            for (int cell : payload.added()) {
                known.remove(zone.column(cell));
            }
            for (long column : known.keySet().toLongArray()) {
                zone.remove(column);
            }
        }
        for (int cell : payload.added()) {
            zone.put(zone.column(cell), zone.center.getY() + InkZonePayload.cellY(cell), payload.kind() == InkZonePayload.FULL);
        }
        for (int cell : payload.removed()) {
            zone.remove(zone.column(cell));
        }
        InkWalls.setClientView(payload.id(), (zone.flags & InkZonePayload.CLOSED) == 0 ? null
                : new InkWalls.View(payload.center(), payload.wallRadius(), (zone.flags & InkZonePayload.FRIENDLY) != 0));
    }

    private long column(int cell) {
        return ChunkPos.asLong(this.center.getX() + InkZonePayload.cellX(cell), this.center.getZ() + InkZonePayload.cellZ(cell));
    }

    private void put(long column, int y, boolean already) {
        this.changed = true;
        Cell cell = this.cells.get(column);
        if (cell != null) {
            // O chão mudou de altura: a tinta só acompanha
            cell.y = y;
            return;
        }
        cell = new Cell(y, already ? ticks - GROW_TICKS : ticks);
        this.cells.put(column, cell);
        this.loose.put(column, cell);
    }

    private void remove(long column) {
        Cell cell = this.cells.remove(column);
        if (cell == null) {
            return;
        }
        this.changed = true;
        cell.diesAt = ticks;
        this.loose.put(column, cell);
        effect(column, cell);
    }

    // Queimando, a coluna vira fumaça; sendo recolhida, a tinta corre para o dono
    private void effect(long column, Cell cell) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || level.random.nextInt(3) != 0) {
            return;
        }
        double x = ChunkPos.getX(column) + level.random.nextDouble();
        double z = ChunkPos.getZ(column) + level.random.nextDouble();
        if ((this.flags & InkZonePayload.EATEN) != 0) {
            Player who = level.getPlayerByUUID(this.owner);
            if (who != null) {
                Vec3 way = who.position().subtract(x, cell.y + 1.0, z);
                Vec3 speed = way.normalize().scale(Math.min(0.9, way.length() * 0.09));
                level.addParticle(ParticleTypes.SQUID_INK, x, cell.y + 1.15, z, speed.x, 0.02, speed.z);
            }
        } else if ((this.flags & InkZonePayload.BURNING) != 0) {
            level.addParticle(ParticleTypes.LARGE_SMOKE, x, cell.y + 1.1, z, 0.0, 0.03, 0.0);
            level.addParticle(ParticleTypes.FLAME, x, cell.y + 1.1, z, 0.0, 0.02, 0.0);
        }
    }

    // ===== A cada tick =====

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        forgetOldLevel();
        if (level == null || ZONES.isEmpty() || minecraft.isPaused()) {
            return;
        }
        ticks++;
        ZONES.values().removeIf(zone -> zone.leaving && zone.loose.isEmpty() && zone.cells.isEmpty());
        for (InkZoneView zone : ZONES.values()) {
            zone.tick(minecraft);
        }
    }

    private void tick(Minecraft minecraft) {
        boolean settled = false;
        for (Cell cell : this.loose.values()) {
            settled |= cell.diesAt < 0 && !cell.inMesh && ticks - cell.bornAt >= GROW_TICKS;
        }
        this.loose.values().removeIf(cell -> cell.diesAt >= 0 && ticks - cell.diesAt >= SHRINK_TICKS);
        if ((this.changed || settled) && ticks - this.builtAt >= REBUILD_TICKS || ticks - this.builtAt >= REFRESH_TICKS) {
            rebuild();
        }
        bubble(minecraft);
    }

    private void rebuild() {
        this.changed = false;
        this.builtAt = ticks;
        Long2ObjectOpenHashMap<Cell> grown = new Long2ObjectOpenHashMap<>(this.cells.size());
        for (Long2ObjectMap.Entry<Cell> entry : this.cells.long2ObjectEntrySet()) {
            Cell cell = entry.getValue();
            if (cell.inMesh || ticks - cell.bornAt >= GROW_TICKS) {
                cell.inMesh = true;
                grown.put(entry.getLongKey(), cell);
            }
        }
        this.mesh = InkZoneMesh.build(level, this.center, grown, this.cells);
        this.loose.values().removeIf(cell -> cell.diesAt < 0 && cell.inMesh);
    }

    // Uma bolha de vez em quando, perto de quem olha
    private void bubble(Minecraft minecraft) {
        if (minecraft.player == null || this.cells.isEmpty() || ticks % 4 != 0) {
            return;
        }
        RandomSource random = level.random;
        Vec3 eye = minecraft.player.position();
        for (int i = 0; i < 6; i++) {
            int x = this.center.getX() + random.nextInt(49) - 24;
            int z = this.center.getZ() + random.nextInt(49) - 24;
            Cell cell = this.cells.get(ChunkPos.asLong(x, z));
            if (cell != null && eye.distanceToSqr(x, cell.y, z) < PARTICLE_RANGE * PARTICLE_RANGE) {
                level.addParticle(ParticleTypes.SQUID_INK, x + random.nextDouble(), cell.y + 1.05, z + random.nextDouble(),
                        0.0, 0.03, 0.0);
                return;
            }
        }
    }

    // ===== Esquecer =====

    private static void forgetOldLevel() {
        ClientLevel now = Minecraft.getInstance().level;
        if (now != level) {
            level = now;
            forget();
        }
    }

    private static void forget() {
        ZONES.clear();
        InkWalls.forgetClientViews();
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        forget();
    }
}
