package com.drigohhh.megusmporigins.entity.superiorum;

import com.drigohhh.megusmporigins.registry.superiorum.SuperiorUmRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// O corte do Go no Kata: Ouroboros (ver Ouroboros): uma meia-lua lilás de borda azul-clara que sai dela na horizontal e
// corre até RANGE blocos em SWEEP_TICKS, com pequenas luas crescentes em volta (MoonSlashRenderer). Só o desenho: o
// dano é dado pelo Ouroboros, junto com a frente do corte. A direção é a yaw da entidade.
public class MoonSlashEntity extends Entity {
    public static final int LIFETIME = 16;
    public static final int SWEEP_TICKS = 6;
    public static final float RANGE = 15.0f;
    public static final float HALF_ANGLE = 70.0f;

    public MoonSlashEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static void spawn(ServerLevel level, Vec3 origin, float yaw) {
        MoonSlashEntity slash = new MoonSlashEntity(SuperiorUmRegistry.MOON_SLASH.get(), level);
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
