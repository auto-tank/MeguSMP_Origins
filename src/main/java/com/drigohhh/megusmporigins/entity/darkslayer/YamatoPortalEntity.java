package com.drigohhh.megusmporigins.entity.darkslayer;

import com.drigohhh.megusmporigins.darkslayer.DarkSlayer;
import com.drigohhh.megusmporigins.darkslayer.YamatoPortal;
import com.drigohhh.megusmporigins.registry.darkslayer.DarkSlayerRegistry;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

// O corte no espaço do Portal da Yamato (ver YamatoPortal), em pé, de frente para quem abriu:
// - primeiro um risco branco de cima a baixo (o corte da Yamato), que se abre numa fenda em forma de olho, com o céu do
//   End dentro e a borda azul brilhando; aberta por 2s, ela se fecha de volta num risco e some;
// - aberta (pelo menos meio aberta), só o Dark Slayer que a abriu atravessa (ninguém mais entra nela): ele vai para o
//   destino escolhido e chega saindo de um corte igual, só de enfeite, do outro lado (exit).
// O desenho é do cliente (YamatoPortalRenderer); não fica salvo no mundo.
public class YamatoPortalEntity extends Entity {
    // A fenda: altura, meia largura no meio e onde ela começa acima do chão
    public static final float HEIGHT = 2.6f;
    public static final float HALF_WIDTH = 0.85f;
    public static final float BASE = 0.1f;
    // O risco antes de abrir, a abertura, o tempo aberta e o fechamento
    public static final int SLASH_TICKS = 4;
    public static final int OPEN_TICKS = 6;
    public static final int STAY_TICKS = 40;
    public static final int CLOSE_TICKS = 8;
    // O de chegada fica pouco tempo
    public static final int EXIT_STAY_TICKS = 12;
    private static final double FORWARD_DISTANCE = 2.0;

    private static final EntityDataAccessor<Long> DATA_START =
            SynchedEntityData.defineId(YamatoPortalEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Boolean> DATA_EXIT =
            SynchedEntityData.defineId(YamatoPortalEntity.class, EntityDataSerializers.BOOLEAN);

    // Quem abriu: o único que atravessa
    @Nullable
    private UUID owner;
    // O destino escolhido no menu: a dimensão (ou a praia dos mortos), um jogador ou uma coordenada
    @Nullable
    private YamatoPortal.Destination destination;
    // A chegada do outro lado: a coluna (com os chunks já carregando, ver YamatoPortal.preload), a altura de onde o
    // Dark Slayer partiu e o lugar exato, escolhido assim que os chunks ficam prontos (antes de alguém entrar)
    @Nullable
    private BlockPos arrivalColumn;
    private int originY;
    @Nullable
    private Vec3 arrival;
    private final Set<UUID> transported = new HashSet<>();

    public YamatoPortalEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    // O portal de ida: até 2 blocos à frente do Dark Slayer (antes, se tiver parede), de frente para ele
    public static void open(ServerPlayer owner, YamatoPortal.Destination destination, Vec3 origin,
                            @Nullable BlockPos column) {
        ServerLevel level = owner.serverLevel();
        YamatoPortalEntity portal = new YamatoPortalEntity(DarkSlayerRegistry.YAMATO_PORTAL.get(), level);
        portal.destination = destination;
        portal.owner = owner.getUUID();
        portal.arrivalColumn = column;
        portal.originY = (int) Math.floor(origin.y);
        Vec3 forward = Vec3.directionFromRotation(0.0f, owner.getYRot());
        double distance = FORWARD_DISTANCE;
        AABB box = owner.getBoundingBox();
        for (double d = 0.25; d <= FORWARD_DISTANCE; d += 0.25) {
            if (!level.noCollision(owner, box.move(forward.scale(d)))) {
                distance = Math.max(0.6, d - 0.4);
                break;
            }
        }
        portal.setPos(owner.getX() + forward.x * distance, owner.getY(), owner.getZ() + forward.z * distance);
        portal.setYRot(owner.getYRot());
        portal.entityData.set(DATA_START, level.getGameTime());
        level.addFreshEntity(portal);
        portal.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.0f, 0.7f);
        portal.playSound(SoundEvents.GLASS_BREAK, 0.8f, 0.7f);
    }

    // O corte de chegada, do outro lado (só o desenho), com o jogador saindo dele
    public static void exit(ServerLevel level, Vec3 feet, float yaw) {
        YamatoPortalEntity portal = new YamatoPortalEntity(DarkSlayerRegistry.YAMATO_PORTAL.get(), level);
        Vec3 back = Vec3.directionFromRotation(0.0f, yaw).scale(-0.5);
        portal.setPos(feet.x + back.x, feet.y, feet.z + back.z);
        portal.setYRot(yaw);
        portal.entityData.set(DATA_START, level.getGameTime() - SLASH_TICKS);
        portal.entityData.set(DATA_EXIT, true);
        level.addFreshEntity(portal);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_START, 0L);
        builder.define(DATA_EXIT, false);
    }

    public long startTime() {
        return this.entityData.get(DATA_START);
    }

    public boolean isExit() {
        return this.entityData.get(DATA_EXIT);
    }

    public int stayTicks() {
        return isExit() ? EXIT_STAY_TICKS : STAY_TICKS;
    }

    public int lifetime() {
        return SLASH_TICKS + OPEN_TICKS + stayTicks() + CLOSE_TICKS;
    }

    // Quanto a fenda está aberta (0 = só o risco ou nada, 1 = toda aberta), para a idade em ticks
    public float openness(float age) {
        float opening = (age - SLASH_TICKS) / OPEN_TICKS;
        float closing = (lifetime() - age) / CLOSE_TICKS;
        float t = Math.max(0.0f, Math.min(1.0f, Math.min(opening, closing)));
        return 1.0f - (1.0f - t) * (1.0f - t);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            return;
        }
        ServerLevel level = (ServerLevel) this.level();
        long age = level.getGameTime() - startTime();
        if (age >= lifetime() || age < -2) {
            discard();
            return;
        }
        Vec3 center = position().add(0.0, BASE + HEIGHT / 2, 0.0);
        if (age == SLASH_TICKS) {
            playSound(SoundEvents.END_PORTAL_SPAWN, isExit() ? 0.4f : 0.7f, 1.5f);
            playSound(SoundEvents.BEACON_ACTIVATE, 0.8f, 1.6f);
            level.sendParticles(ParticleTypes.FLASH, center.x, center.y, center.z, 1, 0.0, 0.0, 0.0, 0.0);
        }
        if (age == lifetime() - CLOSE_TICKS) {
            playSound(SoundEvents.BEACON_DEACTIVATE, 0.8f, 1.5f);
        }
        if (age > SLASH_TICKS && age % 3 == 0) {
            sparkle(level, center, openness(age));
        }
        if (!isExit() && age > SLASH_TICKS && age % 20 == 0) {
            playSound(SoundEvents.PORTAL_AMBIENT, 0.4f, 1.6f);
        }
        if (!isExit() && this.destination != null) {
            ServerLevel target = this.destination.level(level.getServer());
            if (target == null) {
                fail();
                return;
            }
            if (this.arrival == null && this.arrivalColumn != null && YamatoPortal.arrivalReady(target, this.arrivalColumn)) {
                this.arrival = findArrival(target, this.arrivalColumn, this.originY);
                if (this.arrival == null) {
                    fail();
                    return;
                }
            }
            if (openness(age) >= 0.5f) {
                transportPlayers(center, target);
            }
        }
    }

    // Não há mais como chegar ao destino (o jogador saiu, a coordenada está soterrada): fecha e devolve a recarga, a não
    // ser que o dono já tenha atravessado
    private void fail() {
        if (this.owner != null && !this.transported.contains(this.owner)) {
            YamatoPortal.failed(level().getServer().getPlayerList().getPlayer(this.owner), this.destination);
        }
        discard();
    }

    @Nullable
    private Vec3 findArrival(ServerLevel target, BlockPos column, int fromY) {
        return this.destination.exact() != null ? YamatoPortal.findExact(target, this.destination.exact())
                : YamatoPortal.findArrival(this.destination.place(), target, column, fromY);
    }

    // Brilho azul escapando pelas bordas da fenda
    private void sparkle(ServerLevel level, Vec3 center, float openness) {
        double yaw = Math.toRadians(getYRot());
        Vec3 side = new Vec3(Math.cos(yaw), 0.0, Math.sin(yaw));
        ParticleBatch batch = new ParticleBatch(level);
        for (int i = 0; i < 3; i++) {
            double s = this.random.nextDouble() * 2.0 - 1.0;
            double width = HALF_WIDTH * openness * Math.pow(Math.cos(s * Math.PI / 2), 0.8);
            double edge = this.random.nextBoolean() ? width : -width;
            Vec3 at = center.add(side.scale(edge)).add(0.0, s * HEIGHT / 2, 0.0);
            batch.add(DarkSlayer.CYAN_DUST, at.x, at.y, at.z, 1, 0.02, 0.02, 0.02, 0.0);
        }
        batch.add(ParticleTypes.END_ROD, center.x, center.y, center.z, 1, HALF_WIDTH * 0.4, HEIGHT * 0.3,
                HALF_WIDTH * 0.4, 0.01);
        batch.send();
    }

    // O dono, encostando na fenda (nas coordenadas do plano dela, que gira com a yaw dele), atravessa. Mais ninguém.
    private void transportPlayers(Vec3 center, ServerLevel target) {
        ServerLevel level = (ServerLevel) this.level();
        double yaw = Math.toRadians(getYRot());
        Vec3 side = new Vec3(Math.cos(yaw), 0.0, Math.sin(yaw));
        Vec3 normal = new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
        ServerPlayer owner = this.owner == null ? null : level.getServer().getPlayerList().getPlayer(this.owner);
        if (owner != null && owner.level() == level) {
            ServerPlayer player = owner;
            if (!player.isAlive() || player.isSpectator() || player.isOnPortalCooldown()
                    || this.transported.contains(player.getUUID()) || !YamatoPortal.canTravel(player, this.destination.place())) {
                return;
            }
            Vec3 offset = player.getBoundingBox().getCenter().subtract(center);
            double halfWidth = player.getBbWidth() / 2;
            if (Math.abs(offset.dot(normal)) <= 0.3 + halfWidth
                    && Math.abs(offset.dot(side)) <= HALF_WIDTH * 0.8 + halfWidth
                    && Math.abs(offset.y) <= HEIGHT / 2 + player.getBbHeight() / 2 - 0.3) {
                if (this.destination.player() != null) {
                    // Até um jogador: a chegada é onde ele estiver agora
                    if (YamatoPortal.travelToPlayer(player, this.destination.player())) {
                        this.transported.add(player.getUUID());
                    } else {
                        fail();
                    }
                    return;
                }
                if (this.arrival == null) {
                    // Os chunks do outro lado ainda não ficaram prontos: procura agora mesmo (pode demorar um pouco)
                    BlockPos column = this.arrivalColumn != null ? this.arrivalColumn
                            : YamatoPortal.arrivalColumn(this.destination.place(), level, target, player.position());
                    this.arrival = findArrival(target, column, this.originY != 0 ? this.originY : player.getBlockY());
                    if (this.arrival == null) {
                        fail();
                        return;
                    }
                }
                this.transported.add(player.getUUID());
                if (this.destination.exact() != null) {
                    YamatoPortal.cross(player, target, this.arrival, player.getYRot());
                } else {
                    YamatoPortal.travel(player, this.destination.place(), this.arrival);
                }
            }
        }
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(1.5, 0.5, 1.5);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 128.0 * 128.0;
    }

    @Override
    public SoundSource getSoundSource() {
        return SoundSource.PLAYERS;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
