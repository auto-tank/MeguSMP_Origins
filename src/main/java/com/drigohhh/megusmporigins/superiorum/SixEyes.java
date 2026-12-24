package com.drigohhh.megusmporigins.superiorum;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.network.SixEyesGazePayload;
import com.drigohhh.megusmporigins.util.PrivateGlowTracker;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// Seis Olhos do Superior Um, passiva que só funciona à noite (SuperiorUm.phaseOf):
// - todo ser vivo a até SIGHT_RANGE (40) blocos fica com um contorno vermelho-escuro que só ela vê, inclusive através de
//   paredes (util/PrivateGlowTracker, o mesmo do O conhecimento é o seu sol do Ícarus), no máximo os MAX_LIT mais perto;
// - o olhar: encarando por GAZE_TICKS (5s) um jogador a pelo menos GAZE_MIN (20) blocos (até GAZE_RANGE), sem bloco no
//   meio, ele recebe Náusea e Fadiga de Mineração II por MARK_TICKS (10s), os seis olhos abrem na tela dele
//   (SixEyesGazePayload) e, em troca, ele passa a vê-la com um contorno vermelho por esses 10s (outro PrivateGlowTracker,
//   com a vítima vendo). Desviar o olhar por mais de GAZE_GRACE ticks zera a contagem, que recomeça depois de cada olhar
//   que pega. Aliados do FTB Teams, criativo e espectador ficam de fora do olhar.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class SixEyes {
    private static final double SIGHT_RANGE = 40.0;
    private static final int MAX_LIT = 80;
    private static final int SCAN_INTERVAL = 5;
    private static final double GAZE_RANGE = 128.0;
    private static final double GAZE_MIN = 20.0;
    private static final double GAZE_MARGIN = 0.6;
    private static final int GAZE_TICKS = 5 * 20;
    private static final int GAZE_GRACE = 10;
    private static final int MARK_TICKS = 10 * 20;

    private static final PrivateGlowTracker SIGHT =
            new PrivateGlowTracker("megusmp_origins_six_eyes", ChatFormatting.DARK_RED);
    private static final PrivateGlowTracker MARKED =
            new PrivateGlowTracker("megusmp_origins_six_eyes_mark", ChatFormatting.RED);

    private static final class Gaze {
        UUID target;
        int ticks;
        int lost;
    }

    // Só no servidor: o olhar de cada Superior Um
    private static final Map<UUID, Gaze> GAZES = new HashMap<>();
    // Quem foi olhado → (qual Superior Um ele vê brilhando → até quando, gameTime)
    private static final Map<UUID, Map<UUID, Long>> MARKS = new HashMap<>();
    // Quem já teve algo aceso pelo SIGHT (para apagar uma vez quando a noite acaba)
    private static final Map<UUID, Boolean> LIT = new HashMap<>();

    private SixEyes() {}

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean active = SuperiorUm.isSuperiorUm(player) && player.isAlive() && !player.isSpectator()
                && SuperiorUm.isNight(player.level());
        if (!active) {
            if (LIT.remove(player.getUUID()) != null) {
                SIGHT.clear(player);
            }
            GAZES.remove(player.getUUID());
            return;
        }
        long now = player.level().getGameTime();
        if (now % SCAN_INTERVAL == 0) {
            scan(player);
        }
        SIGHT.tick(player, now);
        gaze(player, now);
    }

    // ===== Os contornos =====

    private static void scan(ServerPlayer player) {
        Vec3 eye = player.getEyePosition();
        List<LivingEntity> seen = new ArrayList<>(player.level().getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(SIGHT_RANGE),
                living -> living != player && living.isAlive() && !living.isSpectator() && !(living instanceof ArmorStand)
                        && living.distanceToSqr(eye) <= SIGHT_RANGE * SIGHT_RANGE));
        if (seen.size() > MAX_LIT) {
            seen.sort(Comparator.comparingDouble(living -> living.distanceToSqr(eye)));
            seen = seen.subList(0, MAX_LIT);
        }
        SIGHT.show(player, seen);
        LIT.put(player.getUUID(), true);
    }

    // ===== O olhar =====

    private static void gaze(ServerPlayer player, long now) {
        Gaze gaze = GAZES.computeIfAbsent(player.getUUID(), id -> new Gaze());
        ServerPlayer target = gazeTarget(player);
        if (target == null) {
            if (gaze.target != null && ++gaze.lost > GAZE_GRACE) {
                gaze.target = null;
                gaze.ticks = 0;
                gaze.lost = 0;
            }
            return;
        }
        if (!target.getUUID().equals(gaze.target)) {
            gaze.target = target.getUUID();
            gaze.ticks = 0;
        }
        gaze.lost = 0;
        gaze.ticks++;
        if (gaze.ticks % 20 == 0 && gaze.ticks < GAZE_TICKS) {
            int filled = gaze.ticks / 20;
            String bar = "■".repeat(filled) + "□".repeat(GAZE_TICKS / 20 - filled);
            player.displayClientMessage(Component.translatable("message.megusmp_origins.six_eyes.staring",
                    target.getDisplayName(), bar).withStyle(ChatFormatting.DARK_RED), true);
        }
        if (gaze.ticks >= GAZE_TICKS) {
            gaze.ticks = 0;
            mark(player, target, now);
        }
    }

    // O jogador na mira (até GAZE_RANGE, sem bloco no meio, com uma folga em volta dele) a pelo menos GAZE_MIN blocos
    @Nullable
    private static ServerPlayer gazeTarget(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getViewVector(1.0f).scale(GAZE_RANGE));
        BlockHitResult block = level.clip(new ClipContext(eye, end, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
        Vec3 limit = block.getType() == HitResult.Type.MISS ? end : block.getLocation();
        ServerPlayer best = null;
        double bestDistance = Double.MAX_VALUE;
        for (ServerPlayer other : level.players()) {
            if (other == player || !canBeGazed(player, other)) {
                continue;
            }
            AABB box = other.getBoundingBox().inflate(GAZE_MARGIN);
            Optional<Vec3> hit = box.clip(eye, limit);
            if (hit.isEmpty()) {
                continue;
            }
            double distance = eye.distanceToSqr(hit.get());
            if (distance < bestDistance) {
                bestDistance = distance;
                best = other;
            }
        }
        if (best == null || best.distanceTo(player) < GAZE_MIN) {
            return null;
        }
        return best;
    }

    private static boolean canBeGazed(ServerPlayer player, ServerPlayer other) {
        return other.isAlive() && !other.isSpectator() && !other.getAbilities().invulnerable
                && !MediadorAllies.isAlly(player, other);
    }

    private static void mark(ServerPlayer player, ServerPlayer victim, long now) {
        victim.addEffect(new MobEffectInstance(MobEffects.CONFUSION, MARK_TICKS, 0, false, true, true), player);
        victim.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, MARK_TICKS, 1, false, true, true), player);
        MARKS.computeIfAbsent(victim.getUUID(), id -> new HashMap<>()).put(player.getUUID(), now + MARK_TICKS);
        SixEyesGazePayload.send(victim);
        player.serverLevel().playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.ELDER_GUARDIAN_CURSE,
                SoundSource.PLAYERS, 0.35f, 0.6f);
        player.playNotifySound(SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.0f, 0.7f);
        player.displayClientMessage(Component.translatable("message.megusmp_origins.six_eyes.marked", victim.getDisplayName())
                .withStyle(ChatFormatting.RED), true);
    }

    // ===== Quem foi olhado vê a Superior Um brilhando =====

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (MARKS.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        for (Iterator<Map.Entry<UUID, Map<UUID, Long>>> it = MARKS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Map<UUID, Long>> entry = it.next();
            ServerPlayer victim = server.getPlayerList().getPlayer(entry.getKey());
            if (victim == null) {
                it.remove();
                continue;
            }
            long now = victim.level().getGameTime();
            List<Entity> watchers = new ArrayList<>();
            entry.getValue().entrySet().removeIf(mark -> {
                ServerPlayer watcher = server.getPlayerList().getPlayer(mark.getKey());
                if (watcher == null || mark.getValue() <= now) {
                    return true;
                }
                if (watcher.level() == victim.level()) {
                    watchers.add(watcher);
                }
                return false;
            });
            MARKED.show(victim, watchers);
            MARKED.tick(victim, now);
            if (entry.getValue().isEmpty()) {
                MARKED.clear(victim);
                it.remove();
            }
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        SIGHT.forget(id);
        MARKED.forget(id);
        GAZES.remove(id);
        LIT.remove(id);
        MARKS.remove(id);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        GAZES.clear();
        MARKS.clear();
        LIT.clear();
    }
}
