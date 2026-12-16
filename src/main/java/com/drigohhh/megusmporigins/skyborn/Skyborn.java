package com.drigohhh.megusmporigins.skyborn;

import com.drigohhh.megusmporigins.block.skyborn.WhiteFireBlock;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.skyborn.SkybornRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.level.BlockEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// O que as skills da Skyborn (Anjos do Caelum) usam em comum: quem é Skyborn, quem pode ser alvo, a mira e as áreas
// protegidas.
// Áreas protegidas (FTB Chunks e qualquer outro mod de proteção): cada bloco que uma skill quebraria e cada fogo que ela
// colocaria passam pelos mesmos eventos de um jogador quebrando (BlockEvent.BreakEvent) e colocando
// (BlockEvent.EntityPlaceEvent) ali; quem protege a área cancela o evento e a skill não mexe naquele bloco.
public final class Skyborn {
    private Skyborn() {}

    public static boolean isSkyborn(Player player) {
        return player.getAttributeValue(SkybornRegistry.SKYBORN) > 0;
    }

    // ===== As asas brilhando =====

    // Cada skill liga e desliga o seu motivo; as asas brilham (SkybornClient) enquanto houver algum. Só no servidor
    private static final Map<UUID, Set<String>> GLOW = new HashMap<>();

    public static void setGlow(ServerPlayer player, String reason, boolean on) {
        Set<String> reasons = GLOW.computeIfAbsent(player.getUUID(), id -> new HashSet<>());
        if (on) {
            reasons.add(reason);
        } else {
            reasons.remove(reason);
        }
        if (reasons.isEmpty()) {
            GLOW.remove(player.getUUID());
        }
        AttributeInstance instance = player.getAttribute(SkybornRegistry.WINGS_GLOW);
        if (instance != null) {
            instance.setBaseValue(reasons.isEmpty() ? 0.0 : 1.0);
        }
    }

    // Ao entrar e sair do jogo: o valor base fica salvo com o jogador, então zera
    public static void clearGlow(ServerPlayer player) {
        GLOW.remove(player.getUUID());
        AttributeInstance instance = player.getAttribute(SkybornRegistry.WINGS_GLOW);
        if (instance != null) {
            instance.setBaseValue(0.0);
        }
    }

    // Uma criatura viva que a Skyborn pode atingir de propósito (a lança, o Ultimato): nem ela, nem o time, nem os bichos
    // dela, nem suportes de armadura nem quem está no criativo ou espectador
    public static boolean isTarget(ServerPlayer skyborn, Entity entity) {
        if (!(entity instanceof LivingEntity living) || entity == skyborn || !living.isAlive() || entity.isSpectator()
                || entity instanceof ArmorStand) {
            return false;
        }
        if (entity instanceof Player player && player.isCreative()) {
            return false;
        }
        return !MediadorAllies.isAlly(skyborn, entity);
    }

    // A criatura na mira (até range blocos, sem bloco no meio), ou null
    @Nullable
    public static LivingEntity aimedTarget(ServerPlayer player, double range) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0f);
        Vec3 end = eye.add(look.scale(range));
        HitResult block = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (block.getType() != HitResult.Type.MISS) {
            end = block.getLocation();
        }
        AABB area = player.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, area,
                entity -> entity.isPickable() && isTarget(player, entity), eye.distanceToSqr(end));
        return hit == null ? null : (LivingEntity) hit.getEntity();
    }

    // O ponto da mira: a criatura ou o bloco olhado (até range blocos); sem nada, o ponto no fim do alcance
    public static Vec3 aimedPoint(ServerPlayer player, double range) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0f);
        Vec3 end = eye.add(look.scale(range));
        HitResult block = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (block.getType() != HitResult.Type.MISS) {
            end = block.getLocation();
        }
        AABB area = player.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, area,
                entity -> entity.isPickable() && !entity.isSpectator(), eye.distanceToSqr(end));
        return hit != null ? hit.getEntity().position() : end;
    }

    // Partículas vistas de longe (até 512 blocos, como as de explosão), para todos na dimensão
    public static <T extends ParticleOptions> void farParticles(ServerLevel level, T type, double x, double y, double z,
                                                                int count, double dx, double dy, double dz, double speed) {
        for (ServerPlayer viewer : level.players()) {
            level.sendParticles(viewer, type, true, x, y, z, count, dx, dy, dz, speed);
        }
    }

    // ===== Áreas protegidas =====

    // A skill pode quebrar esse bloco como se fosse ela quebrando com a mão
    public static boolean canBreak(ServerPlayer player, ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        BlockEvent.BreakEvent event = new BlockEvent.BreakEvent(level, pos, state, player);
        NeoForge.EVENT_BUS.post(event);
        return !event.isCanceled();
    }

    // A skill pode colocar um bloco ali como se fosse ela colocando com a mão
    public static boolean canPlace(ServerPlayer player, ServerLevel level, BlockPos pos) {
        BlockSnapshot snapshot = BlockSnapshot.create(level.dimension(), level, pos);
        BlockEvent.EntityPlaceEvent event =
                new BlockEvent.EntityPlaceEvent(snapshot, level.getBlockState(pos.below()), player);
        NeoForge.EVENT_BUS.post(event);
        return !event.isCanceled();
    }

    // Fogo branco ali, se couber (ar com uma face firme embaixo) e se a área deixar. Sem dono (saiu do jogo), não põe
    public static boolean placeWhiteFire(@Nullable ServerPlayer owner, ServerLevel level, BlockPos pos) {
        if (owner == null || !WhiteFireBlock.canPlaceAt(level, pos) || !canPlace(owner, level, pos)) {
            return false;
        }
        return level.setBlock(pos, SkybornRegistry.WHITE_FIRE.get().defaultBlockState(), 3);
    }

    // O chão debaixo de um ponto (o primeiro espaço livre acima de um bloco firme, procurando até 8 blocos para baixo)
    public static BlockPos groundAt(ServerLevel level, Vec3 point) {
        BlockPos pos = BlockPos.containing(point);
        for (int i = 0; i < 8; i++) {
            BlockPos below = pos.below();
            if (level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) {
                return pos;
            }
            pos = below;
        }
        return BlockPos.containing(point);
    }
}
