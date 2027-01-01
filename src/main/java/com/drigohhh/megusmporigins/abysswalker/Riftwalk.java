package com.drigohhh.megusmporigins.abysswalker;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.abysswalker.RiftPortalEntity;
import com.drigohhh.megusmporigins.network.RiftwalkHudPayload;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.registry.abysswalker.AbysswalkerRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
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
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

// Riftwalk: o poder do NeoOrigins só roda /megusmp_origins_riftwalk; daqui para frente é o MeguSMP Origins.
// Aperta para começar a canalizar (com Lentidão III) e aperta de novo para soltar: a fenda (RiftPortalEntity) abre
// à frente do Abysswalker e fica aberta pelo mesmo tempo que ele canalizou. Precisa de pelo menos 5s; soltar antes
// não abre nada. No máximo 60s: aí ela abre sozinha, aberta por 60s. Qualquer dano durante a canalização a interrompe.
// A recarga é controlada aqui, não no aperto da tecla (como seria no NeoOrigins), igual à Posse do Absurdo:
// 30s contados a partir de quando a fenda fecha, ou da interrupção por dano; 5s se soltar antes dos 5s.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Riftwalk {
    public static final int MIN_CHANNEL_TICKS = 5 * 20;
    public static final int MAX_CHANNEL_TICKS = 60 * 20;
    public static final int COOLDOWN_TICKS = 30 * 20;
    public static final int EARLY_RELEASE_COOLDOWN_TICKS = 5 * 20;
    private static final double PULL_RADIUS = 2.5;
    private static final double RING_RADIUS = 1.2;
    private static final ParticleOptions RING_DUST = new DustParticleOptions(new Vector3f(0.55f, 0.2f, 0.95f), 1.0f);

    // Canalização de cada jogador (só no servidor). "pressesAtStart" é a contagem de apertos de tecla de habilidade
    // (SkillKeyPayload) quando ela começou: segurar a tecla gera repetições do teclado que o NeoOrigins também entende
    // como ativação, então só um aperto novo (soltar e apertar de novo) solta a fenda.
    private static final class Channel {
        final int pressesAtStart;
        int ticks;

        Channel(int pressesAtStart) {
            this.pressesAtStart = pressesAtStart;
        }
    }

    private static final Map<UUID, Channel> CHANNELING = new HashMap<>();
    // Para o relógio (SkillClock.RIFTWALK), só no servidor: a fenda aberta de cada um (quando fecha e quanto durou) e a
    // duração da última recarga (30s, ou 5s soltando antes dos 5s). Saindo do jogo eles se perdem: o relógio volta só com
    // a recarga que falta.
    private record Open(long end, int ticks) {}

    private static final Map<UUID, Open> OPEN = new HashMap<>();
    private static final Map<UUID, Integer> COOLDOWN_PHASE = new HashMap<>();
    // A maior recarga possível: fenda aberta pelo máximo (60s) + os 30s depois que ela fecha
    private static final long MAX_COOLDOWN_TICKS = MAX_CHANNEL_TICKS + COOLDOWN_TICKS;

    private Riftwalk() {}

    // Chamado pelo poder do Riftwalk no NeoOrigins (que roda comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_riftwalk")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    cast(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void cast(ServerPlayer player) {
        Channel channel = CHANNELING.get(player.getUUID());
        if (channel != null) {
            if (SkillKeyPayload.presses(player) > channel.pressesAtStart) {
                release(player, channel);
            }
            return;
        }
        // Rompendo o Hollow (Hollow Break): uma canalização de cada vez
        if (HollowBreak.isChanneling(player)) {
            return;
        }
        long remaining = remainingCooldown(player);
        if (remaining > 0) {
            player.displayClientMessage(Component.literal("Riftwalk em recarga (" + (remaining + 19) / 20 + "s)"), true);
            return;
        }
        CHANNELING.put(player.getUUID(), new Channel(SkillKeyPayload.presses(player)));
        RiftwalkHudPayload.send(player, true);
        showProgress(player, 0);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.PORTAL_TRIGGER, SoundSource.PLAYERS, 0.5f, 0.6f);
    }

    // Apertou de novo: com 5s ou mais a fenda abre pelo tempo canalizado; antes disso ela não chega a se formar
    private static void release(ServerPlayer player, Channel channel) {
        if (channel.ticks < MIN_CHANNEL_TICKS) {
            stop(player, EARLY_RELEASE_COOLDOWN_TICKS, "A fenda não chegou a se formar");
            return;
        }
        CHANNELING.remove(player.getUUID());
        openRift(player, channel.ticks);
    }

    // A recarga de 30s só começa quando a fenda fecha
    private static void openRift(ServerPlayer player, int lifetimeTicks) {
        RiftwalkHudPayload.send(player, false);
        RiftPortalEntity.open(player, lifetimeTicks);
        startCooldown(player, lifetimeTicks + COOLDOWN_TICKS);
        OPEN.put(player.getUUID(), new Open(player.level().getGameTime() + lifetimeTicks, lifetimeTicks));
        COOLDOWN_PHASE.put(player.getUUID(), COOLDOWN_TICKS);
    }

    public static boolean isChanneling(Player player) {
        return CHANNELING.containsKey(player.getUUID());
    }

    // O Abysswalker sofreu dano (ou mudou de dimensão): a canalização se perde e a recarga começa
    public static void interrupt(ServerPlayer player) {
        stop(player, COOLDOWN_TICKS, "O Riftwalk foi interrompido!");
    }

    // Encerra a canalização sem abrir a fenda (dano, troca de dimensão ou soltar antes dos 5s)
    private static void stop(ServerPlayer player, int cooldownTicks, String message) {
        if (CHANNELING.remove(player.getUUID()) == null) {
            return;
        }
        RiftwalkHudPayload.send(player, false);
        startCooldown(player, cooldownTicks);
        OPEN.remove(player.getUUID());
        COOLDOWN_PHASE.put(player.getUUID(), cooldownTicks);
        player.displayClientMessage(Component.literal(message), true);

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
        for (Iterator<Map.Entry<UUID, Channel>> it = CHANNELING.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Channel> entry = it.next();
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player == null || !player.isAlive() || player.isSpectator()) {
                it.remove();
                if (player != null) {
                    RiftwalkHudPayload.send(player, false);
                }
                continue;
            }

            int ticks = ++entry.getValue().ticks;
            // No limite de 60s a fenda abre sozinha
            if (ticks >= MAX_CHANNEL_TICKS) {
                it.remove();
                openRift(player, MAX_CHANNEL_TICKS);
                continue;
            }
            channel(player, ticks);
        }
    }

    private static void channel(ServerPlayer player, int ticks) {
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 5, 2, false, false, true));
        spawnChannelParticles(player, ticks);

        if (ticks % 20 == 0) {
            showProgress(player, ticks);
            // O tom sobe até a fenda ficar pronta (5s) e depois se mantém
            int seconds = Math.min(ticks, MIN_CHANNEL_TICKS) / 20;
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 0.7f, 0.5f + seconds * 0.1f);
        }
        // Aos 5s a fenda "ruge": a partir daqui, soltar já abre
        if (ticks == MIN_CHANNEL_TICKS) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.PLAYERS, 0.8f, 0.7f);
        }
    }

    // Segundos canalizados; a partir de 5s, é também o tempo que a fenda vai ficar aberta
    private static void showProgress(ServerPlayer player, int ticks) {
        int seconds = ticks / 20;
        String text = ticks < MIN_CHANNEL_TICKS
                ? "Canalizando a fenda... " + seconds + "s (mín. " + MIN_CHANNEL_TICKS / 20 + "s)"
                : "Fenda pronta: " + seconds + "s aberta (máx. " + MAX_CHANNEL_TICKS / 20 + "s)";
        player.displayClientMessage(Component.literal(text), true);
    }

    // Partículas de portal sendo puxadas para o Abysswalker (mais quanto mais perto de ficar pronta)
    // e um anel girando no chão que vai se fechando conforme a fenda se forma; depois dos 5s ficam no máximo. O Hollow
    // Break usa as mesmas
    static void spawnChannelParticles(ServerPlayer player, int ticks) {
        ServerLevel level = player.serverLevel();
        RandomSource random = player.getRandom();
        double progress = Math.min(1, ticks / (double) MIN_CHANNEL_TICKS);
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

    // A recarga fica salva com o jogador (AbysswalkerRegistry.RIFTWALK_COOLDOWN_END)
    public static void startCooldown(ServerPlayer player, int ticks) {
        player.setData(AbysswalkerRegistry.RIFTWALK_COOLDOWN_END, player.level().getGameTime() + ticks);
    }

    // Nunca passa da maior recarga possível, mesmo se o relógio do mundo voltar (mundo não salvo, por exemplo)
    private static long remainingCooldown(ServerPlayer player) {
        if (!player.hasData(AbysswalkerRegistry.RIFTWALK_COOLDOWN_END)) {
            return 0;
        }
        long remaining = player.getData(AbysswalkerRegistry.RIFTWALK_COOLDOWN_END) - player.level().getGameTime();
        return Math.clamp(remaining, 0, MAX_COOLDOWN_TICKS);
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

    // O relógio acima da fome: a fenda aberta em laranja (o tempo canalizado) e depois a recarga em cinza. Canalizando,
    // nada: a barra embaixo da mira já mostra (RiftwalkHudLayer)
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        UUID id = player.getUUID();
        long now = player.level().getGameTime();
        long cooldownEnd = now + remainingCooldown(player);
        long openEnd = 0L;
        int openTicks = 0;
        Open open = OPEN.get(id);
        if (open != null) {
            if (open.end() > now && open.end() <= cooldownEnd) {
                openEnd = open.end();
                openTicks = open.ticks();
            } else {
                OPEN.remove(id);
            }
        }
        SkillClocks.sync(player, SkillClock.RIFTWALK, VoidKeyCrafting.isAbysswalker(player), openEnd, openTicks, 0L, 0,
                cooldownEnd, COOLDOWN_PHASE.getOrDefault(id, COOLDOWN_TICKS));
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        CHANNELING.remove(event.getEntity().getUUID());
        OPEN.remove(event.getEntity().getUUID());
        COOLDOWN_PHASE.remove(event.getEntity().getUUID());
    }
}
