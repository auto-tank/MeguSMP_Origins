package com.drigohhh.megusmporigins.entity.darkslayer;

import com.drigohhh.megusmporigins.registry.darkslayer.DarkSlayerRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// A distorção de cortes de um Judgement Cut (ver JudgementCut), no ponto mirado: uma esfera de brilho azul que se
// expande e se fecha, riscada por cortes brancos que aparecem um depois do outro. Só o desenho (o dano já foi dado):
// JudgementCutRenderer. O índice do corte (1 a 3) muda o desenho dos riscos.
public class JudgementCutEntity extends Entity {
    public static final int LIFETIME = 16;

    private static final EntityDataAccessor<Byte> DATA_INDEX =
            SynchedEntityData.defineId(JudgementCutEntity.class, EntityDataSerializers.BYTE);

    public JudgementCutEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    public static void spawn(ServerLevel level, Vec3 center, int index) {
        JudgementCutEntity cut = new JudgementCutEntity(DarkSlayerRegistry.JUDGEMENT_CUT.get(), level);
        cut.setPos(center.x, center.y - 0.25, center.z);
        cut.entityData.set(DATA_INDEX, (byte) index);
        level.addFreshEntity(cut);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_INDEX, (byte) 1);
    }

    public int index() {
        return this.entityData.get(DATA_INDEX);
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.level().isClientSide && this.tickCount >= LIFETIME) {
            discard();
        }
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(3.5);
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
