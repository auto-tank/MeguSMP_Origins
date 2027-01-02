package com.drigohhh.megusmporigins.util;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.function.Predicate;

// A mira das skills que escolhem um jogador: o primeiro jogador olhado até range blocos, sem atravessar blocos (o
// Parasitismo da Aversão e Zelo, o Comando da Tocha da Tocha Escura). Nunca quem mira, mortos nem espectadores; which
// filtra o resto.
public final class Aim {
    private Aim() {}

    @Nullable
    public static ServerPlayer player(ServerPlayer from, double range, Predicate<ServerPlayer> which) {
        Vec3 eye = from.getEyePosition();
        Vec3 look = from.getViewVector(1.0f);
        Vec3 end = eye.add(look.scale(range));
        HitResult block = from.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, from));
        if (block.getType() != HitResult.Type.MISS) {
            end = block.getLocation();
        }
        AABB area = from.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(from, eye, end, area,
                entity -> entity instanceof ServerPlayer player && player != from && player.isAlive()
                        && !player.isSpectator() && which.test(player),
                eye.distanceToSqr(end));
        return hit != null && hit.getEntity() instanceof ServerPlayer player ? player : null;
    }
}
