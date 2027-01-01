package com.drigohhh.megusmporigins.entity.aversaozelo;

import com.drigohhh.megusmporigins.aversaozelo.Parasitism;
import com.drigohhh.megusmporigins.registry.aversaozelo.AversaoZeloRegistry;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.UUID;

// O pedaço da Apatia que o Parasitismo lança (ver Parasitism): voa sem gravidade e persegue o jogador escolhido por até
// 6s. Só acerta ele (atravessa os outros seres); bate num bloco e some. Desenhado como a corrente vanilla girando
// (ThrownItemRenderer), com um rastro escuro.
public class ParasiteShardEntity extends ThrowableItemProjectile {
    private static final int LIFETIME = 6 * 20;
    private static final double SPEED = 1.1;
    private static final DustParticleOptions TRAIL = new DustParticleOptions(new Vector3f(0.25f, 0.25f, 0.28f), 1.0f);

    @Nullable
    private UUID target;

    public ParasiteShardEntity(EntityType<? extends ParasiteShardEntity> type, Level level) {
        super(type, level);
    }

    public ParasiteShardEntity(ServerPlayer owner, Player target) {
        super(AversaoZeloRegistry.PARASITE_SHARD.get(), owner, owner.level());
        this.target = target.getUUID();
        setItem(new ItemStack(Items.CHAIN));
    }

    @Override
    protected Item getDefaultItem() {
        return Items.CHAIN;
    }

    @Override
    protected double getDefaultGravity() {
        return 0.0;
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            return;
        }
        if (tickCount > LIFETIME) {
            discard();
            return;
        }
        Entity chased = target == null ? null : level.getEntity(target);
        if (chased != null && chased.isAlive()) {
            Vec3 aim = chased.position().add(0.0, chased.getBbHeight() * 0.6, 0.0).subtract(position());
            if (aim.lengthSqr() > 1.0E-4) {
                setDeltaMovement(aim.normalize().scale(SPEED));
            }
        }
        level.sendParticles(TRAIL, getX(), getY(), getZ(), 1, 0.05, 0.05, 0.05, 0.0);
    }

    // Só o alvo
    @Override
    protected boolean canHitEntity(Entity entity) {
        return target != null && target.equals(entity.getUUID()) && super.canHitEntity(entity);
    }

    @Override
    protected void onHitEntity(EntityHitResult result) {
        if (!level().isClientSide && result.getEntity() instanceof ServerPlayer victim
                && getOwner() instanceof ServerPlayer host) {
            Parasitism.onShardHit(host, victim);
        }
        discard();
    }

    @Override
    protected void onHitBlock(BlockHitResult result) {
        super.onHitBlock(result);
        if (!level().isClientSide) {
            level().playSound(null, getX(), getY(), getZ(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 0.8f, 1.2f);
            discard();
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (target != null) {
            tag.putUUID("Target", target);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        target = tag.hasUUID("Target") ? tag.getUUID("Target") : null;
    }
}
