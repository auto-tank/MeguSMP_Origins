package com.drigohhh.megusmporigins.inkling;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import com.drigohhh.megusmporigins.util.PrivateGlowTracker;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// O que a área de tinta faz com quem pisa nela:
// - o dono: Visão Noturna e Velocidade I, ou II com a área do tamanho máximo e inteira (somem ao sair dela);
// - qualquer outro (aliados e mobs também) que fique mais de MARK_TICKS seguidos: marcado até a área acabar, com um
//   contorno roxo que só o dono vê, mesmo longe dela e através das paredes.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class InkSight {
    private static final int WATCH_TICKS = 5;
    private static final int MARK_TICKS = 3 * 20;
    private static final int SHOW_TICKS = 10;
    private static final double HEIGHT = 36.0;
    // A Visão Noturna pisca com menos de 10s: fica sempre acima disso
    private static final int NIGHT_VISION_TICKS = 15 * 20;
    private static final int NIGHT_VISION_RENEW = 11 * 20;
    private static final int SPEED_TICKS = 40;
    private static final int SPEED_RENEW = 20;
    private static final PrivateGlowTracker GLOW =
            new PrivateGlowTracker("megusmp_origins_ink_sight", ChatFormatting.DARK_PURPLE);

    // Quem estava com os efeitos da área no último tick
    private static final Map<UUID, Boolean> BLESSED = PlayerMemory.untilLogout();
    private static final Map<UUID, Boolean> SEEING = PlayerMemory.untilLogout();

    private InkSight() {}

    // Quem está na área (InkZones, com o dono na mesma dimensão)
    static void watch(ServerLevel level, InkZone zone, ServerPlayer owner, long now) {
        if (now % WATCH_TICKS != 0) {
            return;
        }
        double reach = zone.radius + 1;
        AABB area = new AABB(zone.center).inflate(reach, HEIGHT, reach);
        Set<UUID> here = new HashSet<>();
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, area, living -> living != owner
                && living.isAlive() && !living.isSpectator() && !(living instanceof ArmorStand)
                && !(living instanceof InkCreature) && !(living instanceof Player player && InkFusion.isInside(player)))) {
            if (!zone.covers(entity)) {
                continue;
            }
            here.add(entity.getUUID());
            if (zone.inside.merge(entity.getUUID(), WATCH_TICKS, Integer::sum) > MARK_TICKS) {
                zone.marked.add(entity.getUUID());
            }
        }
        zone.inside.keySet().retainAll(here);
    }

    // ===== O dono, a cada tick =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean inkling = Inkling.isInkling(player);
        if (inkling) {
            showMarked(player);
        } else if (SEEING.remove(player.getUUID()) != null) {
            GLOW.clear(player);
        }
        InkZone zone = inkling && player.isAlive() ? InkZones.under(player) : null;
        if (zone != null) {
            BLESSED.put(player.getUUID(), true);
            if (player.tickCount % WATCH_TICKS == 0) {
                keep(player, MobEffects.NIGHT_VISION, 0, NIGHT_VISION_TICKS, NIGHT_VISION_RENEW);
                keep(player, MobEffects.MOVEMENT_SPEED, zone.isFull() ? 1 : 0, SPEED_TICKS, SPEED_RENEW);
            }
        } else if (BLESSED.remove(player.getUUID()) != null) {
            drop(player, MobEffects.NIGHT_VISION, NIGHT_VISION_TICKS);
            drop(player, MobEffects.MOVEMENT_SPEED, SPEED_TICKS);
        }
    }

    private static void showMarked(ServerPlayer owner) {
        long now = owner.server.overworld().getGameTime();
        if (now % SHOW_TICKS == 0) {
            List<Entity> shown = new ArrayList<>();
            for (InkZone zone : InkZones.of(owner)) {
                if (zone.dimension != owner.level().dimension()) {
                    continue;
                }
                for (UUID id : zone.marked) {
                    Entity entity = owner.serverLevel().getEntity(id);
                    if (entity != null && entity.isAlive() && !(entity instanceof Player player && InkFusion.isInside(player))) {
                        shown.add(entity);
                    }
                }
            }
            if (!shown.isEmpty() || SEEING.containsKey(owner.getUUID())) {
                GLOW.show(owner, shown);
                SEEING.put(owner.getUUID(), true);
            }
        }
        if (SEEING.containsKey(owner.getUUID())) {
            GLOW.tick(owner, now);
        }
    }

    // O efeito (ambiente, sem partículas) renovado quando está para acabar. Um mais forte (uma poção) fica
    private static void keep(ServerPlayer player, Holder<MobEffect> effect, int amplifier, int ticks, int renewBelow) {
        MobEffectInstance current = player.getEffect(effect);
        if (current != null && (current.getAmplifier() > amplifier || current.getAmplifier() == amplifier
                && (current.isInfiniteDuration() || current.getDuration() > renewBelow))) {
            return;
        }
        player.addEffect(new MobEffectInstance(effect, ticks, amplifier, true, false, true));
    }

    // Só o que foi dado aqui: uma poção fica
    private static void drop(ServerPlayer player, Holder<MobEffect> effect, int longest) {
        MobEffectInstance current = player.getEffect(effect);
        if (current != null && current.isAmbient() && !current.isVisible() && !current.isInfiniteDuration()
                && current.getDuration() <= longest) {
            player.removeEffect(effect);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        GLOW.forget(event.getEntity().getUUID());
    }
}
