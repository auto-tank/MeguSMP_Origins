package com.drigohhh.drismp.voidwalker;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.entity.voidwalker.RiftPortalEntity;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

// Riftwalk: o poder do NeoOrigins só roda /drismp_riftwalk; daqui para frente é o DriSMP.
// Canaliza por 10s com Lentidão III (não precisa segurar a tecla) e, no fim, abre uma fenda (RiftPortalEntity)
// onde o Voidwalker está. Qualquer dano durante a canalização a interrompe. A recarga é controlada aqui e começa
// ao abrir a fenda ou na interrupção, não no aperto da tecla (como seria no NeoOrigins), igual à Posse do Absurdo.
@EventBusSubscriber(modid = DriSMP.MODID)
public final class Riftwalk {
    public static final int CHANNEL_TICKS = 10 * 20;
    public static final int COOLDOWN_TICKS = 10 * 20;
    public static final int INTERRUPTED_COOLDOWN_TICKS = 10 * 20;
    private static final double PULL_RADIUS = 2.5;
    private static final double RING_RADIUS = 1.2;
    private static final ParticleOptions RING_DUST = new DustParticleOptions(new Vector3f(0.55f, 0.2f, 0.95f), 1.0f);

    // Ticks de canalização de cada jogador (só no servidor)
    private static final Map<UUID, Integer> CHANNELING = new HashMap<>();
    // gameTime em que a recarga de cada jogador termina (só no servidor)
    private static final Map<UUID, Long> COOLDOWN_ENDS = new HashMap<>();

    private Riftwalk() {}

    // Chamado pelo poder do Riftwalk no NeoOrigins (que roda comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("drismp_riftwalk")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    cast(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void cast(ServerPlayer player) {
        if (isChanneling(player)) {
            return;
        }
        long remaining = remainingCooldown(player);
        if (remaining > 0) {
            player.displayClientMessage(Component.literal("Riftwalk em recarga (" + (remaining + 19) / 20 + "s)"), true);
            return;
        }
        CHANNELING.put(player.getUUID(), 0);
        showCountdown(player, CHANNEL_TICKS);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.PORTAL_TRIGGER, SoundSource.PLAYERS, 0.5f, 0.6f);
    }

    public static boolean isChanneling(Player player) {
        return CHANNELING.containsKey(player.getUUID());
    }

    // O Voidwalker sofreu dano (ou mudou de dimensão): a canalização se perde e a recarga começa
    public static void interrupt(ServerPlayer player) {
        if (CHANNELING.remove(player.getUUID()) == null) {
            return;
        }
        startCooldown(player, INTERRUPTED_COOLDOWN_TICKS);
        player.displayClientMessage(Component.literal("O Riftwalk foi interrompido!"), true);

        ServerLevel level = player.serverLevel();
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, player.getX(), player.getY() + 1.0, player.getZ(),
                25, 0.3, 0.5, 0.3, 0.08);
        level.sendParticles(ParticleTypes.SMOKE, player.getX(), player.getY() + 1.0, player.getZ(),
                10, 0.3, 0.5, 0.3, 0.02);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.6f, 1.2f);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.8f, 0.6f);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (Iterator<Map.Entry<UUID, Integer>> it = CHANNELING.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Integer> entry = it.next();
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player == null || !player.isAlive() || player.isSpectator()) {
                it.remove();
                continue;
            }

            int ticks = entry.getValue() + 1;
            if (ticks >= CHANNEL_TICKS) {
                it.remove();
                RiftPortalEntity.open(player);
                startCooldown(player, COOLDOWN_TICKS);
                continue;
            }
            entry.setValue(ticks);
            channel(player, ticks);
        }
    }

    private static void channel(ServerPlayer player, int ticks) {
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 5, 2, false, false, true));
        spawnChannelParticles(player, ticks);

        if (ticks % 20 == 0) {
            showCountdown(player, CHANNEL_TICKS - ticks);
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 0.7f, 0.5f + ticks / 20 * 0.1f);
        }
        // Nos 2s finais a fenda "ruge" antes de abrir
        if (ticks == CHANNEL_TICKS - 2 * 20) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.PLAYERS, 0.8f, 0.7f);
        }
    }

    private static void showCountdown(ServerPlayer player, int remainingTicks) {
        player.displayClientMessage(Component.literal("Abrindo a fenda... " + (remainingTicks + 19) / 20 + "s"), true);
    }

    // Partículas de portal sendo puxadas para o Voidwalker (mais quanto mais perto de abrir)
    // e um anel girando no chão que vai se fechando conforme a fenda se forma
    private static void spawnChannelParticles(ServerPlayer player, int ticks) {
        ServerLevel level = player.serverLevel();
        RandomSource random = player.getRandom();
        double progress = ticks / (double) CHANNEL_TICKS;
        Vec3 center = player.position().add(0, 1.0, 0);

        // Com contagem 0, o "deslocamento" vira o vetor de onde a partícula de portal nasce até o ponto onde converge
        int pulls = 1 + (int) (progress * 5);
        for (int i = 0; i < pulls; i++) {
            Vec3 from = new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian())
                    .normalize().scale(PULL_RADIUS);
            level.sendParticles(ParticleTypes.PORTAL, center.x, center.y, center.z, 0, from.x, from.y, from.z, 1.0);
        }

        int points = 3 + (int) (progress * 9);
        double spin = ticks * 0.15;
        double radius = RING_RADIUS * (1 - 0.4 * progress);
        for (int i = 0; i < points; i++) {
            double angle = spin + 2 * Math.PI * i / points;
            level.sendParticles(RING_DUST, player.getX() + radius * Math.cos(angle), player.getY() + 0.1,
                    player.getZ() + radius * Math.sin(angle), 1, 0, 0, 0, 0);
        }
    }

    public static void startCooldown(ServerPlayer player, int ticks) {
        COOLDOWN_ENDS.put(player.getUUID(), player.level().getGameTime() + ticks);
    }

    private static long remainingCooldown(ServerPlayer player) {
        Long end = COOLDOWN_ENDS.get(player.getUUID());
        return end == null ? 0 : Math.max(0, end - player.level().getGameTime());
    }

    // Qualquer dano (inclusive queda, fogo e veneno, e o que só tirou corações de absorção) interrompe a canalização
    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && isChanneling(player)
                && (event.getNewDamage() > 0 || event.getReduction(DamageContainer.Reduction.ABSORPTION) > 0)) {
            interrupt(player);
        }
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            interrupt(player);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        CHANNELING.remove(event.getEntity().getUUID());
    }
}
