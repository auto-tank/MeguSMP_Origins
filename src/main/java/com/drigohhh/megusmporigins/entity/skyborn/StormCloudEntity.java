package com.drigohhh.megusmporigins.entity.skyborn;

import com.drigohhh.megusmporigins.registry.skyborn.SkybornRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// A nuvem de tempestade do Lamento das Nuvens: só o desenho (StormCloudRenderer, uma nuvem de blocos como as do
// Minecraft, escura), no centro dela. Aparece crescendo, gira devagar e pisca branca por dentro a cada raio (flash); no
// fim (startFading) se desfaz em FADE_TICKS e some. Quem está debaixo dela vê o céu escurecer (SkybornFx). Não fica salva.
public class StormCloudEntity extends Entity {
    public static final int FADE_TICKS = 30;
    // Garantia: some sozinha se ninguém a encerrar (o servidor caiu no meio)
    private static final int MAX_LIFE_TICKS = 60 * 20;

    private static final EntityDataAccessor<Float> DATA_RADIUS =
            SynchedEntityData.defineId(StormCloudEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> DATA_FLASHES =
            SynchedEntityData.defineId(StormCloudEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_FADING =
            SynchedEntityData.defineId(StormCloudEntity.class, EntityDataSerializers.BOOLEAN);

    private int fadeTicks;
    // No cliente: quantos raios já viu e quando foi o último clarão, e quando começou a se desfazer
    public int seenFlashes;
    public float flashTime = -100.0f;
    public float fadeStart = -1.0f;

    public StormCloudEntity(EntityType<? extends StormCloudEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    public static StormCloudEntity spawn(ServerLevel level, Vec3 center, float radius) {
        StormCloudEntity cloud = new StormCloudEntity(SkybornRegistry.STORM_CLOUD.get(), level);
        cloud.setPos(center);
        cloud.entityData.set(DATA_RADIUS, radius);
        level.addFreshEntity(cloud);
        return cloud;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_RADIUS, 50.0f);
        builder.define(DATA_FLASHES, 0);
        builder.define(DATA_FADING, false);
    }

    public float radius() {
        return this.entityData.get(DATA_RADIUS);
    }

    public int flashes() {
        return this.entityData.get(DATA_FLASHES);
    }

    public boolean isFading() {
        return this.entityData.get(DATA_FADING);
    }

    // Um raio caiu: ela pisca
    public void flash() {
        this.entityData.set(DATA_FLASHES, flashes() + 1);
    }

    public void startFading() {
        this.entityData.set(DATA_FADING, true);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            if (flashes() != this.seenFlashes) {
                this.seenFlashes = flashes();
                this.flashTime = this.tickCount;
            }
            if (isFading() && this.fadeStart < 0.0f) {
                this.fadeStart = this.tickCount;
            }
            return;
        }
        if ((isFading() && ++this.fadeTicks >= FADE_TICKS) || this.tickCount > MAX_LIFE_TICKS) {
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

    @Override
    public AABB getBoundingBoxForCulling() {
        float radius = radius() + 8.0f;
        return new AABB(getX() - radius, getY() - 12.0, getZ() - radius, getX() + radius, getY() + 12.0, getZ() + radius);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 320.0 * 320.0;
    }
}
