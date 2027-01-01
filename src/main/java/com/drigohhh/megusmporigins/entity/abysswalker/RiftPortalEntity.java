package com.drigohhh.megusmporigins.entity.abysswalker;

import com.drigohhh.megusmporigins.registry.abysswalker.AbysswalkerRegistry;
import com.drigohhh.megusmporigins.abysswalker.AbyssalInvitation;
import com.drigohhh.megusmporigins.abysswalker.RiftParticles;
import com.drigohhh.megusmporigins.abysswalker.TheHollow;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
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

// Fenda do Riftwalk: aberta por Riftwalk ao fim da canalização, 2 blocos à frente do Abysswalker e de frente para ele.
// É uma elipse em pé desenhada com partículas pelo servidor (o cliente não renderiza nada, ver RiftParticles). Abre
// crescendo, fica aberta pelo mesmo tempo que o Abysswalker canalizou e se fecha encolhendo. Quem atravessa enquanto
// ela está aberta vai para o The Hollow.
// A do Abyssal Invitation (openBehind) é igual, mas fica onde quem viajou estava e leva para o outro lado da conexão (Exit).
public class RiftPortalEntity extends Entity {
    private static final int GROW_TICKS = 10;
    private static final double FORWARD_DISTANCE = 2.0;

    // O outro lado de uma fenda do Abyssal Invitation
    public record Exit(ResourceKey<Level> dimension, Vec3 pos, float yaw) {}

    // null: leva ao The Hollow (Riftwalk)
    @Nullable
    private Exit exit;
    @Nullable
    private UUID owner;
    // gameTime do mundo em que a fenda fecha. O relógio do mundo anda mesmo quando o chunk da fenda para de ser
    // processado (ninguém por perto, por exemplo com o Abysswalker no The Hollow), então ela fecha na hora certa.
    private long closesAt;
    // Quanto tempo ela fica aberta (o mesmo tempo que o Abysswalker canalizou, ver Riftwalk)
    private int lifetime;
    private int age;
    // Quem já atravessou esta fenda: se voltar do The Hollow enquanto ela ainda está aberta, não é puxado de novo
    private final Set<UUID> transported = new HashSet<>();

    public RiftPortalEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static void open(ServerPlayer owner, int lifetimeTicks) {
        RiftPortalEntity portal = new RiftPortalEntity(AbysswalkerRegistry.RIFT_PORTAL.get(), owner.level());
        portal.owner = owner.getUUID();
        // 2 blocos à frente, na direção horizontal para onde o Abysswalker olha
        Vec3 forward = Vec3.directionFromRotation(0, owner.getYRot()).scale(FORWARD_DISTANCE);
        portal.setPos(owner.getX() + forward.x, owner.getY(), owner.getZ() + forward.z);
        portal.setYRot(owner.getYRot());
        portal.start(lifetimeTicks);
    }

    // A fenda que fica onde o viajante do Abyssal Invitation estava (ele já passou por ela)
    public static void openBehind(ServerLevel level, Vec3 pos, float yaw, ServerPlayer owner, ServerPlayer traveler, Exit exit,
                                  int lifetimeTicks) {
        RiftPortalEntity portal = new RiftPortalEntity(AbysswalkerRegistry.RIFT_PORTAL.get(), level);
        portal.owner = owner.getUUID();
        portal.exit = exit;
        portal.transported.add(traveler.getUUID());
        portal.setPos(pos);
        portal.setYRot(yaw);
        portal.start(lifetimeTicks);
    }

    private void start(int lifetimeTicks) {
        this.lifetime = lifetimeTicks;
        this.closesAt = this.level().getGameTime() + lifetimeTicks;
        if (!this.level().addFreshEntity(this)) {
            return;
        }

        Vec3 center = center();
        serverLevel().sendParticles(ParticleTypes.REVERSE_PORTAL, center.x, center.y, center.z,
                60, 0.4, 0.8, 0.4, 0.15);
        serverLevel().sendParticles(ParticleTypes.FLASH, center.x, center.y, center.z, 1, 0, 0, 0, 0);
        playSound(SoundEvents.END_PORTAL_SPAWN, 0.6f, 1.4f);
        playSound(SoundEvents.PORTAL_AMBIENT, 1.0f, 0.5f);
    }

    @Nullable
    public UUID owner() {
        return this.owner;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            return;
        }
        // Sem dono (por exemplo, criada com /summon): não faz nada
        if (this.owner == null) {
            this.discard();
            return;
        }

        long remaining = this.closesAt - this.level().getGameTime();
        if (remaining <= -2) {
            // Venceu enquanto ninguém estava por perto: some sem efeito nenhum
            this.discard();
            return;
        }
        if (remaining <= 0) {
            close();
            return;
        }
        this.age = this.lifetime - (int) remaining;
        RiftParticles.draw(serverLevel(), center(), this.getYRot(), scale(), this.age, this.random);
        if (this.age % 40 == 0) {
            playSound(SoundEvents.PORTAL_AMBIENT, 0.6f, 0.5f);
        }
        transportPlayers();
    }

    // Qualquer jogador que encostar na fenda (o Abysswalker ou quem estiver com ele) vai para o outro lado dela.
    // A fenda é fina e gira com a yaw de quem abriu, então a checagem é feita nas coordenadas do plano dela.
    // Só vale com ela pelo menos meio aberta.
    private void transportPlayers() {
        double scale = scale();
        if (scale < 0.5) {
            return;
        }
        Vec3 center = center();
        double yaw = Math.toRadians(this.getYRot());
        Vec3 side = new Vec3(Math.cos(yaw), 0, Math.sin(yaw));
        Vec3 normal = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        AABB nearby = new AABB(center, center).inflate(RiftParticles.RADIUS_X + 1, RiftParticles.RADIUS_Y + 1, RiftParticles.RADIUS_X + 1);
        for (ServerPlayer player : serverLevel().getEntitiesOfClass(ServerPlayer.class, nearby)) {
            if (!player.isAlive() || player.isSpectator() || player.isOnPortalCooldown()
                    || this.transported.contains(player.getUUID())) {
                continue;
            }
            Vec3 offset = player.getBoundingBox().getCenter().subtract(center);
            double halfWidth = player.getBbWidth() / 2;
            if (Math.abs(offset.dot(normal)) <= 0.25 + halfWidth
                    && Math.abs(offset.dot(side)) <= RiftParticles.RADIUS_X * scale + halfWidth
                    && Math.abs(offset.y) <= RiftParticles.RADIUS_Y * scale + player.getBbHeight() / 2) {
                this.transported.add(player.getUUID());
                if (this.exit == null) {
                    TheHollow.bringIn(player);
                } else {
                    AbyssalInvitation.cross(player, this.exit);
                }
            }
        }
    }

    // Tamanho de 0 a 1: cresce nos primeiros GROW_TICKS e encolhe nos últimos
    private double scale() {
        double opening = Math.min(1, this.age / (double) GROW_TICKS);
        double closing = Math.min(1, (this.lifetime - this.age) / (double) GROW_TICKS);
        double t = Math.min(opening, closing);
        return 1 - (1 - t) * (1 - t);
    }

    // A base da elipse fica no chão
    private Vec3 center() {
        return new Vec3(this.getX(), this.getY() + RiftParticles.RADIUS_Y, this.getZ());
    }

    private void close() {
        RiftParticles.collapse(serverLevel(), center(), this.getYRot());
        playSound(SoundEvents.BEACON_DEACTIVATE, 1.0f, 1.3f);
        this.discard();
    }

    // Usado pelo playSound do vanilla: os sons da fenda tocam na categoria "Jogadores"
    @Override
    public SoundSource getSoundSource() {
        return SoundSource.PLAYERS;
    }

    private ServerLevel serverLevel() {
        return (ServerLevel) this.level();
    }

    // A fenda é temporária: não fica salva no mundo
    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}
}
