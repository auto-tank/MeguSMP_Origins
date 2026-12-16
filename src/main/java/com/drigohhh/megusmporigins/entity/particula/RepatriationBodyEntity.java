package com.drigohhh.megusmporigins.entity.particula;

import com.drigohhh.megusmporigins.entity.phantomfantasia.PsychosisBodyEntity;
import com.drigohhh.megusmporigins.particula.Repatriation;
import com.drigohhh.megusmporigins.registry.particula.ParticulaRegistry;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

import java.util.UUID;

// Os dois corpos da Repatriação da Partícula de Deus (ver Repatriation), com a cara e o equipamento do dono (o mesmo
// corpo do Mindless Dungeon, PsychosisBodyEntity, desenhado pelo IllusionCloneRenderer):
// - o corpo que fica no mundo: parado no ar onde ele "morreu", um fantasma cinza e translúcido que todos veem, pingando
//   piche e soltando as cinzas do Basalt Deltas. Intangível: nada o acerta, empurra ou machuca;
// - a réplica na praia dos mortos: com as cores de sempre, só o dono a vê, com o contorno brilhante da flecha espectral
//   (sem tempo para acabar), bolhas e uma coluna de faíscas brancas subindo (visível de longe) para ele achá-la. O
//   clique direito dele nela o traz de volta.
// Nenhum dos dois é salvo com o mundo; somem sozinhos quando a Repatriação acaba.
public class RepatriationBodyEntity extends PsychosisBodyEntity {
    private static final EntityDataAccessor<Boolean> DATA_REPLICA =
            SynchedEntityData.defineId(RepatriationBodyEntity.class, EntityDataSerializers.BOOLEAN);
    private static final BlockParticleOption TAR_DRIP =
            new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.BLACK_CONCRETE_POWDER.defaultBlockState());

    public RepatriationBodyEntity(EntityType<? extends RepatriationBodyEntity> type, Level level) {
        super(type, level);
    }

    public static RepatriationBodyEntity create(ServerPlayer owner, ServerLevel level, boolean replica) {
        RepatriationBodyEntity body = new RepatriationBodyEntity(ParticulaRegistry.REPATRIATION_BODY.get(), level);
        body.copyOwner(owner);
        body.entityData.set(DATA_REPLICA, replica);
        body.setNoGravity(true);
        // O contorno da flecha espectral: não é um efeito com tempo, dura enquanto a réplica existir (e o tick o põe de
        // volta se algo tirar). Só o dono vê a réplica, então só ele vê o contorno
        body.setGlowingTag(replica);
        return body;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_REPLICA, false);
    }

    public boolean isReplica() {
        return entityData.get(DATA_REPLICA);
    }

    @Override
    protected boolean isActive() {
        return Repatriation.isActiveBody(this);
    }

    @Override
    public boolean isGhost() {
        return !isReplica();
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level) || isRemoved()) {
            return;
        }
        double y = getY() + getBbHeight() / 2;
        if (!isReplica()) {
            if (tickCount % 3 == 0) {
                level.sendParticles(TAR_DRIP, getX(), y, getZ(), 1, getBbWidth() / 2, getBbHeight() / 3, getBbWidth() / 2, 0.0);
            }
            if (tickCount % 6 == 0) {
                level.sendParticles(ParticleTypes.WHITE_ASH, getX(), y, getZ(), 2, getBbWidth(), getBbHeight() / 2, getBbWidth(), 0.0);
            }
        } else if (!hasGlowingTag()) {
            setGlowingTag(true);
        } else if (tickCount % 4 == 0) {
            // Só o dono vê a réplica e o sinal dela: bolhas e uma coluna de faíscas brancas subindo, visível de longe
            UUID owner = getOwnerUUID();
            ServerPlayer player = owner == null ? null : level.getServer().getPlayerList().getPlayer(owner);
            if (player != null && player.level() == level) {
                level.sendParticles(player, ParticleTypes.BUBBLE_COLUMN_UP, true, getX(), getY() + 1.0, getZ(), 2, 0.3, 0.6, 0.3, 0.0);
                level.sendParticles(player, ParticleTypes.END_ROD, true, getX(), getY() + 2.0, getZ(), 0, 0.0, 1.0, 0.0, 0.12);
            }
        }
    }

    // Intangível: nada o machuca (o /kill ainda o tira do mundo)
    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    // O corpo no mundo nem é mirado; a réplica é, para o dono clicar nela
    @Override
    public boolean isPickable() {
        return isReplica();
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    // A réplica só existe para o dono
    @Override
    public boolean broadcastToPlayer(ServerPlayer player) {
        return !isReplica() || player.getUUID().equals(getOwnerUUID());
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("Replica", isReplica());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(DATA_REPLICA, tag.getBoolean("Replica"));
    }
}
