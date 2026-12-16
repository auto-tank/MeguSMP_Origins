package com.drigohhh.megusmporigins.entity.skyborn;

import com.drigohhh.megusmporigins.registry.skyborn.SkybornRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;

// A bolha branca do Ultimato: só o desenho (a esfera da bolha de sabão do Clown Town, em branco, UltimatumBubbleRenderer)
// em volta de quem está preso. Acompanha o alvo e some quando o Ultimato acaba (Ultimatum); não fica salva.
public class UltimatumBubbleEntity extends Entity {
    private static final EntityDataAccessor<Integer> DATA_TARGET =
            SynchedEntityData.defineId(UltimatumBubbleEntity.class, EntityDataSerializers.INT);

    public UltimatumBubbleEntity(EntityType<? extends UltimatumBubbleEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    public static UltimatumBubbleEntity around(LivingEntity target) {
        UltimatumBubbleEntity bubble = new UltimatumBubbleEntity(SkybornRegistry.ULTIMATUM_BUBBLE.get(), target.level());
        bubble.entityData.set(DATA_TARGET, target.getId());
        bubble.setPos(target.position());
        return bubble;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_TARGET, -1);
    }

    // Quem está preso dentro dela (nos dois lados), ou null
    @Nullable
    public Entity trapped() {
        int id = this.entityData.get(DATA_TARGET);
        return id < 0 ? null : this.level().getEntity(id);
    }

    @Override
    public void tick() {
        super.tick();
        Entity target = trapped();
        if (target != null) {
            this.setPos(target.position());
        } else if (!this.level().isClientSide) {
            this.discard();
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    // A esfera é bem maior que a caixa da entidade: não some da tela antes da hora
    @Override
    public AABB getBoundingBoxForCulling() {
        return this.getBoundingBox().inflate(2.0, 3.0, 2.0);
    }
}
