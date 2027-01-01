package com.drigohhh.megusmporigins.darkslayer;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.abysswalker.EnderLock;
import com.drigohhh.megusmporigins.entity.darkslayer.BladeRingEntity;
import com.drigohhh.megusmporigins.entity.darkslayer.IllusoryBladeEntity;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.registry.darkslayer.DarkSlayerRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.PrivateGlowTracker;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Lâmina Ilusória (o poder do NeoOrigins só roda /megusmp_origins_illusory_blade): as lâminas e o teleporte são a mesma skill.
// - Toque na tecla (com a Yamato na mão): uma lâmina ilusória (uma adaga azul espectral, IllusoryBladeEntity) surge
//   sobre o ombro e voa na direção da mira, até 24 blocos. No máximo uma a cada 0,3s. Acertar um mob ou jogador dá 2 de
//   dano e deixa a lâmina cravada nele por 10s: a marca (só o Dark Slayer vê o alvo brilhando em azul).
// - Com um alvo marcado, o próximo toque teleporta o Dark Slayer para 1 bloco dele, já de frente para ele (com ou sem a
//   Yamato na mão), com 0,5s sem levar dano nenhum (para golpear antes de ser golpeado), e o teleporte entra em
//   recarga: 1 min. As lâminas continuam liberadas e acertando normalmente, só sem marcar: quando a recarga acaba, a
//   próxima lâmina que acertar marca de novo. A marca que vence sem o teleporte não gasta nada.
// - Segurar a tecla (0,4s): em vez da lâmina, um anel de 9 lâminas gira em volta dele por 8s, acertando todo mob ou
//   jogador a até 2 blocos com 2 de dano (cada alvo no máximo a cada 0,5s). Recarga: 40s a partir da conjuração.
// O toque e o segurar são separados pelo SkillKeyPayload: o comando chega com a tecla ainda segura; se ela for solta
// antes de 0,4s é um toque, senão é o anel. Aliados (FTB Teams) não são acertados.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class IllusoryBlades {
    public static final int FIRE_INTERVAL = 6;
    public static final int HOLD_TICKS = 8;
    public static final double RANGE = 24.0;
    public static final float BLADE_DAMAGE = 2.0f;
    public static final int MARK_TICKS = 10 * 20;
    public static final int TELEPORT_COOLDOWN_TICKS = 60 * 20;
    public static final double TELEPORT_MAX_DISTANCE = 64.0;
    // Sem levar dano logo depois de chegar no alvo
    public static final int TELEPORT_IFRAME_TICKS = 10;
    public static final int RING_TICKS = 8 * 20;
    public static final int RING_COOLDOWN_TICKS = 40 * 20;
    public static final float RING_DAMAGE = 2.0f;
    public static final double RING_REACH = 2.0;
    public static final int RING_HIT_INTERVAL = 10;

    private static final class Mark {
        final LivingEntity target;
        final IllusoryBladeEntity blade;
        final long until;

        Mark(LivingEntity target, IllusoryBladeEntity blade, long until) {
            this.target = target;
            this.blade = blade;
            this.until = until;
        }
    }

    // Só no servidor: o gameTime do aperto que ainda está seguro (toque ou anel?), a última lâmina, a marca e o anel
    private static final Map<UUID, Long> HOLDING = new HashMap<>();
    private static final Map<UUID, Long> LAST_BLADE = new HashMap<>();
    private static final Map<UUID, Mark> MARKS = new HashMap<>();
    private static final Map<UUID, BladeRingEntity> RINGS = new HashMap<>();
    // Até quando (gameTime) ele não leva dano depois do teleporte. Um relógio próprio, não o invulnerableTime vanilla:
    // esse deixa passar golpes mais fortes, e outros mods do modpack o zeram ao acertar
    private static final Map<UUID, Long> TELEPORT_IFRAME_UNTIL = new HashMap<>();
    // O alvo marcado brilha em azul só para quem marcou
    private static final PrivateGlowTracker GLOW = new PrivateGlowTracker("megusmp_origins_illusory_mark", ChatFormatting.AQUA);

    private IllusoryBlades() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_illusory_blade")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    press(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void press(ServerPlayer player) {
        if (!DarkSlayer.isDarkSlayer(player) || !SkillClocks.freshPress(player, SkillClock.BLADE_RING)
                || player.isSpectator() || !player.isAlive() || HOLDING.containsKey(player.getUUID())) {
            return;
        }
        // Com um alvo marcado, a tecla é o teleporte
        Mark mark = MARKS.get(player.getUUID());
        if (mark != null && isValid(player, mark)) {
            teleportToMark(player, mark);
            return;
        }
        if (!Yamato.isDrawn(player)) {
            player.displayClientMessage(Component.translatable("message.megusmp_origins.illusory_blade.needs_yamato")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (SkillKeyPayload.isHeld(player)) {
            // Ainda segurando: decide no tick (soltar logo = toque; segurar 0,4s = anel)
            HOLDING.put(player.getUUID(), player.level().getGameTime());
        } else {
            tap(player);
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (Iterator<Map.Entry<UUID, Long>> it = HOLDING.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Long> entry = it.next();
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player == null || !player.isAlive() || !Yamato.isDrawn(player)) {
                it.remove();
                continue;
            }
            long held = player.level().getGameTime() - entry.getValue();
            if (!SkillKeyPayload.isHeld(player)) {
                it.remove();
                tap(player);
            } else if (held >= HOLD_TICKS) {
                it.remove();
                conjureRing(player);
            } else {
                // As lâminas se juntando em volta dele enquanto a tecla está segura
                ServerLevel level = player.serverLevel();
                double angle = held * 0.8;
                for (int i = 0; i < 3; i++) {
                    double a = angle + i * Math.PI * 2 / 3;
                    level.sendParticles(DarkSlayer.CYAN_DUST, player.getX() + Math.cos(a) * 1.4,
                            player.getY() + 1.0, player.getZ() + Math.sin(a) * 1.4, 1, 0.0, 0.0, 0.0, 0.0);
                }
            }
        }

        // As marcas: somem no fim dos 10s, se o alvo morrer ou se ele (ou o Dark Slayer) mudar de dimensão
        for (Iterator<Map.Entry<UUID, Mark>> it = MARKS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Mark> entry = it.next();
            ServerPlayer owner = event.getServer().getPlayerList().getPlayer(entry.getKey());
            Mark mark = entry.getValue();
            if (owner == null || !isValid(owner, mark)) {
                it.remove();
                mark.blade.release();
                if (owner != null) {
                    GLOW.clear(owner);
                }
                continue;
            }
            GLOW.tick(owner, owner.level().getGameTime());
        }

        RINGS.values().removeIf(ring -> ring.isRemoved());
    }

    private static boolean isValid(ServerPlayer owner, Mark mark) {
        return owner.isAlive() && mark.target.isAlive() && !mark.target.isRemoved() && mark.target.level() == owner.level()
                && owner.level().getGameTime() < mark.until && !mark.blade.isRemoved();
    }

    // ===== Toque: a lâmina (ou o teleporte, se um alvo foi marcado enquanto a tecla estava segura) =====

    private static void tap(ServerPlayer player) {
        Mark mark = MARKS.get(player.getUUID());
        if (mark != null && isValid(player, mark)) {
            teleportToMark(player, mark);
            return;
        }
        // Depois do teleporte só ele fica em recarga: as lâminas seguem (sem marcar até a recarga acabar, onBladeHit)
        long now = player.level().getGameTime();
        Long last = LAST_BLADE.get(player.getUUID());
        if (last != null && now - last < FIRE_INTERVAL && now >= last) {
            return;
        }
        LAST_BLADE.put(player.getUUID(), now);
        IllusoryBladeEntity.summon(player, DarkSlayer.aim(player, RANGE, 0.6f));
    }

    private static boolean teleportReady(ServerPlayer player) {
        long used = player.getData(DarkSlayerRegistry.BLADE_TELEPORT_USED);
        long now = player.level().getGameTime();
        return used == 0L || now - used >= TELEPORT_COOLDOWN_TICKS || now < used;
    }

    // Uma lâmina acertou (e feriu) um alvo: com o teleporte pronto, ele fica marcado e a lâmina fica cravada nele.
    // Devolve se marcou.
    public static boolean onBladeHit(ServerPlayer owner, LivingEntity target, IllusoryBladeEntity blade) {
        if (!teleportReady(owner) || !DarkSlayer.isDarkSlayer(owner)) {
            return false;
        }
        Mark old = MARKS.put(owner.getUUID(), new Mark(target, blade, owner.level().getGameTime() + MARK_TICKS));
        if (old != null && old.blade != blade) {
            old.blade.release();
        }
        GLOW.show(owner, List.of(target));
        owner.serverLevel().playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE,
                net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 1.8f);
        owner.displayClientMessage(Component.translatable("message.megusmp_origins.illusory_blade.marked", target.getDisplayName())
                .withStyle(ChatFormatting.AQUA), true);
        return true;
    }

    private static void clearMark(ServerPlayer owner) {
        Mark mark = MARKS.remove(owner.getUUID());
        if (mark != null) {
            mark.blade.release();
            GLOW.clear(owner);
        }
    }

    // O teleporte: para 1 bloco do alvo, do lado de onde o Dark Slayer vem (ou o primeiro lado livre em volta dele),
    // olhando para ele
    private static void teleportToMark(ServerPlayer player, Mark mark) {
        // O Ender Lock do Abysswalker não deixa ninguém se teleportar
        if (EnderLock.refuse(player)) {
            return;
        }
        LivingEntity target = mark.target;
        if (player.distanceTo(target) > TELEPORT_MAX_DISTANCE) {
            player.displayClientMessage(Component.translatable("message.megusmp_origins.illusory_blade.too_far")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        Vec3 spot = findSpotNear(player, target);
        if (spot == null) {
            player.displayClientMessage(Component.translatable("message.megusmp_origins.illusory_blade.no_room")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        ServerLevel level = player.serverLevel();
        Vec3 from = player.position();
        DarkSlayer.afterimage(player, from);
        flash(level, from, player.getBbHeight());

        Vec3 look = target.getEyePosition().subtract(spot.add(0.0, player.getEyeHeight(), 0.0));
        float yaw = (float) (Mth.atan2(look.z, look.x) * Mth.RAD_TO_DEG) - 90.0f;
        float pitch = (float) -(Mth.atan2(look.y, look.horizontalDistance()) * Mth.RAD_TO_DEG);
        if (player.isPassenger()) {
            player.stopRiding();
        }
        player.teleportTo(level, spot.x, spot.y, spot.z, yaw, pitch);
        player.setYHeadRot(yaw);
        player.setDeltaMovement(Vec3.ZERO);
        player.hurtMarked = true;
        player.resetFallDistance();
        player.setData(DarkSlayerRegistry.BLADE_TELEPORT_USED, level.getGameTime());
        TELEPORT_IFRAME_UNTIL.put(player.getUUID(), level.getGameTime() + TELEPORT_IFRAME_TICKS);
        clearMark(player);

        flash(level, spot, player.getBbHeight());
        DarkSlayer.sound(level, from, SoundEvents.ILLUSIONER_MIRROR_MOVE, 1.0f, 1.1f);
        DarkSlayer.sound(level, spot, SoundEvents.ENDERMAN_TELEPORT, 0.5f, 1.5f);
        DarkSlayer.sound(level, spot, SoundEvents.TRIDENT_RETURN, 0.7f, 1.6f);
    }

    @Nullable
    private static Vec3 findSpotNear(ServerPlayer player, LivingEntity target) {
        Vec3 center = target.position();
        Vec3 toPlayer = new Vec3(player.getX() - center.x, 0.0, player.getZ() - center.z);
        double baseAngle = toPlayer.lengthSqr() < 1.0E-4 ? 0.0 : Math.atan2(toPlayer.z, toPlayer.x);
        // 1 bloco entre os dois: da borda do alvo até a borda do Dark Slayer
        double distance = target.getBbWidth() / 2 + 1.0 + player.getBbWidth() / 2;
        double[] angleSteps = {0, 1, -1, 2, -2, 3, -3, 4};
        double[] heights = {0.0, 1.0, -1.0};
        for (double height : heights) {
            for (double step : angleSteps) {
                double angle = baseAngle + step * Math.PI / 4;
                Vec3 spot = new Vec3(center.x + Math.cos(angle) * distance, Math.floor(center.y) + height,
                        center.z + Math.sin(angle) * distance);
                if (target.getY() != Math.floor(target.getY()) && height == 0.0) {
                    spot = new Vec3(spot.x, target.getY(), spot.z);
                }
                AABB box = player.getDimensions(Pose.STANDING).makeBoundingBox(spot);
                if (player.level().noCollision(player, box) && player.level().getBlockStatesIfLoaded(box)
                        .noneMatch(state -> state.getFluidState().is(FluidTags.LAVA))) {
                    return spot;
                }
            }
        }
        return null;
    }

    private static void flash(ServerLevel level, Vec3 feet, float height) {
        double y = feet.y + height * 0.5;
        level.sendParticles(DarkSlayer.CYAN_DUST, feet.x, y, feet.z, 18, 0.3, height * 0.35, 0.3, 0.0);
        level.sendParticles(ParticleTypes.END_ROD, feet.x, y, feet.z, 8, 0.25, height * 0.3, 0.25, 0.04);
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, feet.x, y, feet.z, 6, 0.3, height * 0.3, 0.3, 0.1);
    }

    // ===== Segurar: o anel =====

    private static void conjureRing(ServerPlayer player) {
        if (SkillClocks.refuseIfCooling(player, player.getData(DarkSlayerRegistry.RING_USED), RING_COOLDOWN_TICKS,
                "Anel de Lâminas")) {
            return;
        }
        BladeRingEntity old = RINGS.remove(player.getUUID());
        if (old != null && !old.isRemoved()) {
            old.discard();
        }
        BladeRingEntity ring = BladeRingEntity.spawn(player);
        if (ring == null) {
            return;
        }
        RINGS.put(player.getUUID(), ring);
        player.setData(DarkSlayerRegistry.RING_USED, player.level().getGameTime());
        ServerLevel level = player.serverLevel();
        DarkSlayer.sound(level, player.position(), SoundEvents.ILLUSIONER_PREPARE_MIRROR, 1.0f, 1.3f);
        DarkSlayer.sound(level, player.position(), SoundEvents.AMETHYST_BLOCK_RESONATE, 1.0f, 1.2f);
        DarkSlayer.sound(level, player.position(), SoundEvents.BEACON_POWER_SELECT, 0.6f, 1.8f);
        level.sendParticles(DarkSlayer.CYAN_DUST, player.getX(), player.getY() + 1.0, player.getZ(), 30, 1.2, 0.3, 1.2, 0.0);
        DarkSlayer.swingYamato(player);
    }

    // O fim do anel ativo (0 = nenhum), para o relógio
    public static long ringActiveEnd(ServerPlayer player) {
        BladeRingEntity ring = RINGS.get(player.getUUID());
        return ring == null || ring.isRemoved() ? 0L : ring.endsAt();
    }

    // Os 0,5s depois do teleporte: nada o fere (só o void e o /kill)
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        Long until = TELEPORT_IFRAME_UNTIL.get(player.getUUID());
        if (until == null) {
            return;
        }
        long now = player.level().getGameTime();
        if (now < until && now >= until - TELEPORT_IFRAME_TICKS) {
            event.setCanceled(true);
        } else {
            TELEPORT_IFRAME_UNTIL.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        TELEPORT_IFRAME_UNTIL.remove(id);
        HOLDING.remove(id);
        LAST_BLADE.remove(id);
        Mark mark = MARKS.remove(id);
        if (mark != null) {
            mark.blade.release();
        }
        GLOW.forget(id);
        BladeRingEntity ring = RINGS.remove(id);
        if (ring != null) {
            ring.discard();
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        HOLDING.clear();
        LAST_BLADE.clear();
        TELEPORT_IFRAME_UNTIL.clear();
        MARKS.clear();
        RINGS.clear();
    }
}
