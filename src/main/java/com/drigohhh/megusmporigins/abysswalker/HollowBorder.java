package com.drigohhh.megusmporigins.abysswalker;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.AABB;

// A border do The Hollow no servidor: a do cubo continua como sempre (21 blocos em volta do Ponto Zero), mas a região das
// arenas do Hollow Break (HollowArena), longe dali, conta como "dentro" dela. Sem isto o vanilla feriria quem estivesse
// numa arena e recusaria os golpes e os cliques de todo mundo lá. Quem segura as pessoas na arena são as paredes de
// barreira e o HollowBreak, e o cliente de quem está nela recebe uma border só dela (TheHollow.sendBorder).
class HollowBorder extends WorldBorder {
    // Longe o bastante para nada achar que está perto da borda
    private static final double FAR = 1000.0;

    @Override
    public boolean isWithinBounds(double x, double z, double offset) {
        return HollowArena.isArenaRegion(x) || super.isWithinBounds(x, z, offset);
    }

    @Override
    public double getDistanceToBorder(double x, double z) {
        return HollowArena.isArenaRegion(x) ? FAR : super.getDistanceToBorder(x, z);
    }

    @Override
    public boolean isInsideCloseToBorder(Entity entity, AABB bounds) {
        return !HollowArena.isArenaRegion(entity.getX()) && super.isInsideCloseToBorder(entity, bounds);
    }

    @Override
    public BlockPos clampToBounds(double x, double y, double z) {
        return HollowArena.isArenaRegion(x) ? BlockPos.containing(x, y, z) : super.clampToBounds(x, y, z);
    }
}
