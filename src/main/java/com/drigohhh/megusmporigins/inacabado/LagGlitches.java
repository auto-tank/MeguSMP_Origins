package com.drigohhh.megusmporigins.inacabado;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

// Colateral do Traço de Retorno: a forma refeita ainda "engasga". Entre 6s e 12s depois do Retorno, em 3 momentos
// sorteados, o jogador é jogado 1 bloco para o lado (em X e Z) e, 0,25s depois, puxado de volta para onde estava,
// como um lag de rede.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class LagGlitches {
    public static final int DELAY_TICKS = 6 * 20;
    public static final int WINDOW_TICKS = 6 * 20;
    public static final int COUNT = 3;
    public static final int DISPLACED_TICKS = 5;
    // Entre o início de um engasgo e o do próximo: os 0,25s fora do lugar e mais 0,25s no lugar certo
    public static final int MIN_GAP_TICKS = DISPLACED_TICKS * 2;

    private static final class Glitches {
        // gameTime em que cada engasgo começa, em ordem
        final Deque<Long> starts = new ArrayDeque<>();
        // Onde o jogador estava antes do engasgo atual (null quando ele está no lugar) e quando ele volta
        @Nullable Vec3 origin;
        long returnsAt;
    }

    // Jogadores com engasgos pendentes (só no servidor)
    private static final Map<UUID, Glitches> ACTIVE = new HashMap<>();

    private LagGlitches() {}

    // Chamado logo depois do Retorno; um novo Retorno sorteia tudo de novo
    public static void schedule(ServerPlayer player) {
        Glitches glitches = new Glitches();
        long windowStart = player.level().getGameTime() + DELAY_TICKS;
        for (int offset : drawOffsets(player.getRandom())) {
            glitches.starts.addLast(windowStart + offset);
        }
        ACTIVE.put(player.getUUID(), glitches);
    }

    // Sorteia COUNT momentos dentro da janela (cada engasgo inteiro cabe nela), separados por pelo menos MIN_GAP_TICKS
    private static int[] drawOffsets(RandomSource random) {
        int[] offsets = new int[COUNT];
        int latestStart = WINDOW_TICKS - DISPLACED_TICKS;
        while (true) {
            for (int i = 0; i < COUNT; i++) {
                offsets[i] = random.nextInt(latestStart + 1);
            }
            Arrays.sort(offsets);
            boolean spaced = true;
            for (int i = 1; i < COUNT; i++) {
                spaced &= offsets[i] - offsets[i - 1] >= MIN_GAP_TICKS;
            }
            if (spaced) {
                return offsets;
            }
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (Iterator<Map.Entry<UUID, Glitches>> it = ACTIVE.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Glitches> entry = it.next();
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player == null || player.isDeadOrDying()) {
                it.remove();
                continue;
            }
            Glitches glitches = entry.getValue();
            long now = player.level().getGameTime();
            if (glitches.origin != null) {
                if (now >= glitches.returnsAt) {
                    snapBack(player, glitches.origin);
                    glitches.origin = null;
                }
            } else if (!glitches.starts.isEmpty() && now >= glitches.starts.peekFirst()) {
                glitches.starts.removeFirst();
                glitches.origin = displace(player);
                glitches.returnsAt = now + DISPLACED_TICKS;
            }
            if (glitches.origin == null && glitches.starts.isEmpty()) {
                it.remove();
            }
        }
    }

    // Joga o jogador 1 bloco na diagonal (sinais de X e Z sorteados). Se todas as diagonais estiverem bloqueadas,
    // o engasgo é pulado. Devolve onde ele estava, ou null se não saiu do lugar.
    @Nullable
    private static Vec3 displace(ServerPlayer player) {
        RandomSource random = player.getRandom();
        int signX = random.nextBoolean() ? 1 : -1;
        int signZ = random.nextBoolean() ? 1 : -1;
        for (int i = 0; i < 4; i++) {
            int dx = (i & 1) == 0 ? signX : -signX;
            int dz = (i & 2) == 0 ? signZ : -signZ;
            Vec3 offset = new Vec3(dx, 0, dz);
            if (player.level().noCollision(player, player.getBoundingBox().move(offset))) {
                Vec3 origin = player.position();
                teleport(player, origin.add(offset));
                return origin;
            }
        }
        return null;
    }

    // Volta para onde estava antes do engasgo, a não ser que o lugar tenha sido ocupado nesse meio tempo
    private static void snapBack(ServerPlayer player, Vec3 origin) {
        Vec3 offset = origin.subtract(player.position());
        if (player.level().noCollision(player, player.getBoundingBox().move(offset))) {
            teleport(player, origin);
        }
    }

    // Os traços que se soltam do corpo do Inacabado (também usados enquanto o Fora do Rascunho está ativo)
    public static void traceParticles(ServerPlayer player) {
        player.serverLevel().sendParticles(ParticleTypes.WHITE_ASH,
                player.getX(), player.getY() + 1.0, player.getZ(), 8, 0.2, 0.5, 0.2, 0.0);
    }

    private static void teleport(ServerPlayer player, Vec3 to) {
        ServerLevel level = player.serverLevel();
        traceParticles(player);
        player.teleportTo(level, to.x, to.y, to.z, player.getYRot(), player.getXRot());
        player.resetFallDistance();
        level.playSound(null, to.x, to.y, to.z, SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, 0.3f, 1.8f);
    }

    // Trocar de dimensão, morrer ou sair do servidor cancela o que faltava
    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        ACTIVE.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        ACTIVE.remove(event.getEntity().getUUID());
    }

    // Também quando outro mod cancela a morte (Player Revive): um jogador caído não fica sendo teleportado
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onDeath(LivingDeathEvent event) {
        ACTIVE.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        ACTIVE.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        ACTIVE.clear();
    }
}
