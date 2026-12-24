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

// O vórtice da Go no Kata: Calamidade: Lua Crescente do Céu (ver CrescentMoonCalamity), no ponto onde ela usou: cortes
// lilás girando em espiral e dezenas de pequenas luas azul-claras voando para fora até RADIUS blocos, durante os
// golpes (MoonVortexRenderer). Só o desenho: os golpes, os blocos cortados e o empurrão são do CrescentMoonCalamity.
public class MoonVortexEntity extends Entity {
    public static final int LIFETIME = 50;
    public static final float RADIUS = 20.0f;

    public MoonVortexEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static void spawn(ServerLevel level, Vec3 center) {
        MoonVortexEntity vortex = new MoonVortexEntity(SuperiorUmRegistry.MOON_VORTEX.get(), level);
        vortex.setPos(center.x, center.y, center.z);
        level.addFreshEntity(vortex);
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
        return getBoundingBox().inflate(RADIUS + 2.0, 7.0, RADIUS + 2.0);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 160.0 * 160.0;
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
