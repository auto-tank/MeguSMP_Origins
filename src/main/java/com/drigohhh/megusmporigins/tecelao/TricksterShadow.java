package com.drigohhh.megusmporigins.tecelao;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.network.TricksterShadowPayload;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

// Sombra do Trapaceiro: o poder do NeoOrigins só roda /megusmp_origins_trickster_shadow; daqui para frente é o MeguSMP Origins.
// O Tecelão se dissolve numa névoa e some do mundo por 5s: os outros clientes deixam de desenhá-lo por inteiro
// (corpo, armadura, itens, nome e modelo), e ele ganha a Invisibilidade vanilla sem partículas nem ícone, que tira a
// sombra e atrapalha os mobs de enxergá-lo. Ele continua vendo tudo normalmente, com uma borda esmeralda na tela.
// A recarga de 30s só começa quando a invisibilidade acaba (controlada aqui, como nas outras skills).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class TricksterShadow {
    public static final int DURATION_TICKS = 5 * 20;
    public static final int COOLDOWN_TICKS = 30 * 20;
    // Distância em que os mobs que o perseguiam o esquecem ao sumir (cobre o alcance de perseguição de quase todos)
    private static final double FORGET_RADIUS = 64.0;
    // Na vertical basta menos: quem o persegue está perto da altura dele, e uma caixa mais baixa varre menos do mundo
    private static final double FORGET_HEIGHT = 32.0;
    // Volume dos passos enquanto invisível (fração do normal)
    public static final float STEP_VOLUME = 0.5f;

    // gameTime em que a invisibilidade de cada jogador acaba / em que a recarga termina (só no servidor)
    private static final Map<UUID, Long> HIDDEN_UNTIL = new HashMap<>();
    private static final Map<UUID, Long> COOLDOWN_ENDS = new HashMap<>();

    private TricksterShadow() {}

    // O relógio acima da fome: os 5s invisível em laranja e depois os 30s de recarga em cinza
    @SubscribeEvent
    public static void onClockTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        long now = gameTime(player.server);
        Long hiddenUntil = HIDDEN_UNTIL.get(player.getUUID());
        Long cooldownEnd = COOLDOWN_ENDS.get(player.getUUID());
        SkillClocks.sync(player, SkillClock.TRICKSTER_SHADOW, SlipperyPresence.has(player),
                hiddenUntil != null && hiddenUntil > now ? hiddenUntil : 0L, DURATION_TICKS, 0L, 0,
                cooldownEnd == null ? 0L : cooldownEnd, COOLDOWN_TICKS);
    }

    // Chamado pelo poder no NeoOrigins (que roda comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_trickster_shadow")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    cast(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void cast(ServerPlayer player) {
        // Já invisível: apertar de novo não faz nada
        if (HIDDEN_UNTIL.containsKey(player.getUUID())) {
            return;
        }
        long now = gameTime(player.server);
        Long cooldownEnd = COOLDOWN_ENDS.get(player.getUUID());
        if (cooldownEnd != null && cooldownEnd > now) {
            player.displayClientMessage(Component.literal("Sombra do Trapaceiro em recarga (" + (cooldownEnd - now + 19) / 20 + "s)"), true);
            return;
        }

        HIDDEN_UNTIL.put(player.getUUID(), now + DURATION_TICKS);
        // Sem partículas e sem ícone; se ele já tinha uma Invisibilidade mais longa (poção), ela continua
        player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, DURATION_TICKS, 0, false, false, false));
        TricksterShadowPayload.sendToAll(player.getUUID(), DURATION_TICKS);
        shakeOffPursuers(player);

        // Dissolve numa névoa com um vento abafado
        ServerLevel level = player.serverLevel();
        DuplicateProjection.spawnIllusionBurst(level, player.position(), 30);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, player.getX(), player.getY() + 1.0, player.getZ(),
                12, 0.3, 0.6, 0.3, 0.01);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ILLUSIONER_PREPARE_BLINDNESS, SoundSource.PLAYERS, 0.7f, 1.3f);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BREEZE_IDLE_GROUND, SoundSource.PLAYERS, 0.5f, 0.6f);
    }

    // Os mobs por perto que o perseguiam param na hora e esquecem dele: perdem o alvo, a lembrança de quem os feriu
    // e a raiva (mobs neutros, piglins, warden)
    private static void shakeOffPursuers(ServerPlayer player) {
        AABB area = player.getBoundingBox().inflate(FORGET_RADIUS, FORGET_HEIGHT, FORGET_RADIUS);
        for (Mob mob : player.serverLevel().getEntitiesOfClass(Mob.class, area)) {
            if (mob.getTarget() == player) {
                mob.setTarget(null);
            }
            if (mob.getLastHurtByMob() == player) {
                mob.setLastHurtByMob(null);
            }
            if (mob instanceof NeutralMob neutral && player.getUUID().equals(neutral.getPersistentAngerTarget())) {
                neutral.stopBeingAngry();
            }
            Brain<?> brain = mob.getBrain();
            if (brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
                    && brain.getMemory(MemoryModuleType.ATTACK_TARGET).get() == player) {
                brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
            }
            if (brain.hasMemoryValue(MemoryModuleType.ANGRY_AT)
                    && player.getUUID().equals(brain.getMemory(MemoryModuleType.ANGRY_AT).get())) {
                brain.eraseMemory(MemoryModuleType.ANGRY_AT);
            }
            if (mob instanceof Warden warden) {
                warden.clearAnger(player);
            }
        }
    }

    // Enquanto ele está invisível, nenhum mob volta a mirar nele (a Invisibilidade vanilla sozinha não segura: com
    // armadura, os mobs ainda o enxergam de longe). A exceção é revidar: um mob que ele feriu pode mirar nele.
    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        // Roda para todo mob que troca de alvo no servidor: sai na hora quando ninguém está invisível
        if (HIDDEN_UNTIL.isEmpty()) {
            return;
        }
        if (event.getNewAboutToBeSetTarget() instanceof ServerPlayer player
                && HIDDEN_UNTIL.containsKey(player.getUUID())
                && event.getEntity().getLastHurtByMob() != player) {
            event.setCanceled(true);
        }
    }

    // Passos a 50% enquanto invisível, para quem está por perto. O servidor toca os passos dele para os outros jogadores;
    // os que ele mesmo ouve saem do próprio cliente (TricksterShadowClient faz a mesma redução lá).
    @SubscribeEvent
    public static void onPlaySound(PlayLevelSoundEvent.AtPosition event) {
        if (HIDDEN_UNTIL.isEmpty() || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        for (ServerPlayer player : level.players()) {
            if (HIDDEN_UNTIL.containsKey(player.getUUID()) && isStepOf(event, player)) {
                event.setNewVolume(event.getNewVolume() * STEP_VOLUME);
                return;
            }
        }
    }

    // Som de passo (block.<tipo>.step, também nos blocos de mods) tocado pelo jogador, na posição exata dele
    public static boolean isStepOf(PlayLevelSoundEvent.AtPosition event, Player player) {
        return event.getSource() == SoundSource.PLAYERS
                && event.getPosition().distanceToSqr(player.position()) < 1.0E-4
                && event.getSound().value().getLocation().getPath().endsWith(".step");
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        long now = gameTime(server);
        for (Iterator<Map.Entry<UUID, Long>> it = HIDDEN_UNTIL.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Long> entry = it.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            // Acaba no tempo, ou antes se ele morre ou sai do jogo
            if (player == null || !player.isAlive() || now >= entry.getValue()) {
                it.remove();
                COOLDOWN_ENDS.put(entry.getKey(), now + COOLDOWN_TICKS);
                TricksterShadowPayload.sendToAll(entry.getKey(), 0);
                if (player != null && player.isAlive()) {
                    reveal(player);
                }
            }
        }
    }

    private static void reveal(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        DuplicateProjection.spawnIllusionBurst(level, player.position(), 20);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.6f, 0.8f);
    }

    // Quem entra no meio da invisibilidade de alguém também não pode vê-lo
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer joined)) {
            return;
        }
        long now = gameTime(joined.server);
        HIDDEN_UNTIL.forEach((hidden, until) ->
                TricksterShadowPayload.sendTo(joined, hidden, (int) Math.max(1, until - now)));
    }

    private static long gameTime(MinecraftServer server) {
        return server.overworld().getGameTime();
    }
}
