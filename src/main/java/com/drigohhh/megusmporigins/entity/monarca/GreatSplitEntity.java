package com.drigohhh.megusmporigins.entity.monarca;

import com.drigohhh.megusmporigins.registry.monarca.MonarcaRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// O corte do Great Split: Horizontal (ver GreatSplit): uma lâmina de luz enorme que varre a frente dele da direita para a
// esquerda em SWEEP_TICKS e some até LIFETIME (GreatSplitRenderer). Só o desenho: o dano já foi dado, todo de uma vez, no
// aperto da tecla. A direção é a yaw da entidade.
public class GreatSplitEntity extends Entity {
    public static final int LIFETIME = 14;
    public static final int SWEEP_TICKS = 3;
    public static final float RANGE = 10.0f;
    public static final float HALF_ANGLE = 80.0f;

    public GreatSplitEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static void spawn(ServerLevel level, Vec3 origin, float yaw) {
        GreatSplitEntity slash = new GreatSplitEntity(MonarcaRegistry.GREAT_SPLIT.get(), level);
        slash.setPos(origin.x, origin.y, origin.z);
        slash.setYRot(yaw);
        slash.yRotO = yaw;
        level.addFreshEntity(slash);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    public void tick() {
        super.tick();
        if (!this.level().isClientSide && this.tickCount >= LIFETIME) {
            discard();
        }
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(RANGE + 2.0, 3.0, RANGE + 2.0);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 128.0 * 128.0;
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
