package com.drigohhh.megusmporigins.phantomfantasia;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.compat.IronsSpellbooksCompat;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.registry.phantomfantasia.PhantomFantasiaRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundClearTitlesPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Mindless Dungeon (2ª habilidade do Phantom Fantasia): o poder do NeoOrigins só roda /megusmp_origins_mindless_dungeon. Em
// qualquer forma (fantasmagórica ou num corpo), mirando num jogador a até 20 blocos:
// - 7s de conjuração, como a de um evocador: na forma fantasmagórica ele ergue os braços (MindlessDungeonClient; num
//   corpo não, que o corpo pode ser de um bicho) e fica tangível; em qualquer forma, com Lentidão III. O alvo ouve o
//   coração acelerar e lê na tela "Você começa a sentir sua mente embaralhar os pensamentos...", cada vez mais
//   embaralhado. A conjuração cai se o alvo sair dos 20 blocos, se um jogador o acertar ou se ele mudar de corpo
//   (10s de recarga). Acertado na forma fantasmagórica, ele fica tangível por 5s, como num golpe com Julgamento.
// - Completa, o alvo vai para a psicose por 8s (Psychosis): o corpo fica paralisado no mundo e ele acorda na dimensão
//   dos backrooms, sem nada no inventário. Ao voltar, a habilidade fica 1 minuto em recarga.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class MindlessDungeon {
    private static final double RANGE = 20.0;
    private static final int CAST_TICKS = 7 * 20;
    private static final int PSYCHOSIS_TICKS = 8 * 20;
    private static final int COOLDOWN_TICKS = 60 * 20;
    private static final int CANCELLED_COOLDOWN_TICKS = 10 * 20;
    // Lentidão III renovada enquanto conjura (sobra no máximo meio segundo depois)
    private static final int SLOWNESS_TICKS = 10;
    private static final int SLOWNESS_AMPLIFIER = 2;
    private static final int TEXT_INTERVAL_TICKS = 10;
    // O coração do alvo: de ~1s entre batidas no começo a ~0,35s no fim (as mesmas batidas em 7s que antes em 10s)
    private static final int FIRST_BEAT_TICKS = 21;
    private static final int LAST_BEAT_TICKS = 7;
    private static final String WARNING = "Você começa a sentir sua mente embaralhar os pensamentos...";
    private static final String GLITCH = "abcdefghijklmnopqrstuvwxyz#%&?!";
    // A cor das partículas do feitiço (as do evocador, puxadas para o roxo)
    private static final ParticleOptions SPELL = ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, 0.45f, 0.2f, 0.6f);

    private static final ResourceLocation CAST_ID = Poltergeist.id("mindless_cast_state");

    private static final class Cast {
        final UUID target;
        final int body;
        int ticks;
        int nextBeat;

        Cast(UUID target, int body) {
            this.target = target;
            this.body = body;
        }
    }

    // Só no servidor
    private static final Map<UUID, Cast> CASTS = new HashMap<>();
    private static final Map<UUID, Long> COOLDOWN_ENDS = new HashMap<>();
    // Para o relógio: a duração da última recarga e quando acaba a psicose do alvo de cada um
    private static final Map<UUID, Integer> COOLDOWN_PHASE = new HashMap<>();
    private static final Map<UUID, Long> PSYCHOSIS_ENDS = new HashMap<>();
    // Contagem de apertos de tecla de habilidade no último uso (ver WindUp): segurar a tecla não repete a habilidade
    private static final Map<UUID, Integer> LAST_PRESS = new HashMap<>();

    private MindlessDungeon() {}

    // Vale nos dois lados: o atributo é sincronizado
    public static boolean isCasting(Player player) {
        return player.getAttributeValue(PhantomFantasiaRegistry.MINDLESS_CAST) > 0;
    }

    // Alguém está conjurando a psicose nele (servidor)
    static boolean isTargeted(Player player) {
        for (Cast cast : CASTS.values()) {
            if (cast.target.equals(player.getUUID())) {
                return true;
            }
        }
        return false;
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_mindless_dungeon")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void use(ServerPlayer player) {
        if (!GhostlyComposition.isPhantom(player) || !freshPress(player) || CASTS.containsKey(player.getUUID())
                || SpiritDuel.duelRole(player) != 0 || Poltergeist.isChanneling(player) || Psychosis.isInPsychosis(player)) {
            return;
        }
        long remaining = remainingCooldown(player);
        if (remaining > 0) {
            player.displayClientMessage(Component.literal("Mindless Dungeon em recarga (" + (remaining + 19) / 20 + "s)"), true);
            return;
        }
        LivingEntity hit = Poltergeist.raycast(player, RANGE, entity -> entity instanceof Player);
        if (!(hit instanceof ServerPlayer target)) {
            player.displayClientMessage(Component.literal("Nenhuma mente ao seu alcance"), true);
            return;
        }
        if (MediadorAllies.isAlly(player, target)) {
            player.displayClientMessage(Component.literal("Essa mente é de um aliado"), true);
            return;
        }
        String refusal = isTargeted(target) ? "A mente desse jogador já está sendo embaralhada" : refusal(target);
        if (refusal != null) {
            player.displayClientMessage(Component.literal(refusal), true);
            return;
        }
        start(player, target);
    }

    private static boolean freshPress(ServerPlayer player) {
        int presses = SkillKeyPayload.presses(player);
        Integer last = LAST_PRESS.put(player.getUUID(), presses);
        return last == null || presses > last;
    }

    // Por que esse jogador não pode ir (ou continuar indo) para a psicose; null se pode
    @Nullable
    private static String refusal(ServerPlayer target) {
        if (target.isSpectator() || target.isCreative()) {
            return "Não dá para alcançar a mente desse jogador agora";
        }
        if (Psychosis.isInPsychosis(target)) {
            return "A mente desse jogador já está perdida";
        }
        if (SpiritDuel.bodyUnavailable(target)) {
            return "Esse jogador não tem um corpo para deixar para trás agora";
        }
        return null;
    }

    static void setCooldown(UUID caster, long now, int ticks) {
        COOLDOWN_ENDS.put(caster, now + ticks);
        // A fase de recarga do relógio: o minuto (a parte da psicose aparece antes, em laranja) ou os 10s
        COOLDOWN_PHASE.put(caster, Math.min(ticks, COOLDOWN_TICKS));
    }

    // O relógio acima da fome (só do Phantom Fantasia, que tem a marca do Third Eye Tango): os 10s de conjuração e os 8s
    // do alvo na psicose em laranja, e depois a recarga em cinza (1 minuto, ou 10s se a conjuração caiu)
    @SubscribeEvent
    public static void onClockTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        UUID id = player.getUUID();
        long now = player.server.overworld().getGameTime();
        long activeEnd = 0L;
        int activeTicks = 0;
        Cast cast = CASTS.get(id);
        Long psychosisEnd = PSYCHOSIS_ENDS.get(id);
        if (cast != null) {
            activeEnd = now + Math.max(1, CAST_TICKS - cast.ticks);
            activeTicks = CAST_TICKS;
        } else if (psychosisEnd != null && psychosisEnd > now) {
            activeEnd = psychosisEnd;
            activeTicks = PSYCHOSIS_TICKS;
        }
        Long cooldownEnd = COOLDOWN_ENDS.get(id);
        SkillClocks.sync(player, SkillClock.MINDLESS_DUNGEON,
                player.getAttributeValue(PhantomFantasiaRegistry.THIRD_EYE) > 0, activeEnd, activeTicks, 0L, 0,
                cooldownEnd == null ? 0L : cooldownEnd, COOLDOWN_PHASE.getOrDefault(id, COOLDOWN_TICKS));
    }

    private static long remainingCooldown(ServerPlayer player) {
        Long end = COOLDOWN_ENDS.get(player.getUUID());
        return end == null ? 0 : end - player.server.overworld().getGameTime();
    }

    // O alvo voltou da psicose: o minuto de recarga começa agora
    static void onPsychosisOver(MinecraftServer server, UUID caster) {
        PSYCHOSIS_ENDS.remove(caster);
        setCooldown(caster, server.overworld().getGameTime(), COOLDOWN_TICKS);
    }

    // ===== A conjuração =====

    private static void start(ServerPlayer caster, ServerPlayer target) {
        Cast cast = new Cast(target.getUUID(), Poltergeist.body(caster));
        cast.nextBeat = FIRST_BEAT_TICKS;
        CASTS.put(caster.getUUID(), cast);
        Poltergeist.setState(caster, PhantomFantasiaRegistry.MINDLESS_CAST, CAST_ID, 1);
        holdCaster(caster, cast);

        caster.level().playSound(null, caster.getX(), caster.getY(), caster.getZ(),
                SoundEvents.EVOKER_PREPARE_WOLOLO, SoundSource.PLAYERS, 1.0f, 0.6f);
        caster.displayClientMessage(Component.literal("Você começa a embaralhar a mente de " + target.getName().getString())
                .withStyle(ChatFormatting.DARK_PURPLE), true);
        target.playNotifySound(SoundEvents.AMBIENT_CAVE.value(), SoundSource.AMBIENT, 1.0f, 0.8f);
        showWarning(target, 0);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (CASTS.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        for (UUID casterId : List.copyOf(CASTS.keySet())) {
            ServerPlayer caster = server.getPlayerList().getPlayer(casterId);
            Cast cast = CASTS.get(casterId);
            if (caster == null) {
                CASTS.remove(casterId);
                continue;
            }
            ServerPlayer target = server.getPlayerList().getPlayer(cast.target);
            String broken = brokenBy(caster, target, cast);
            if (broken != null) {
                cancel(caster, cast, broken);
                continue;
            }
            cast.ticks++;
            tickCast(caster, target, cast);
            if (cast.ticks >= CAST_TICKS) {
                succeed(caster, target);
            }
        }
    }

    // O que quebrou a conjuração; null se ela continua
    @Nullable
    private static String brokenBy(ServerPlayer caster, @Nullable ServerPlayer target, Cast cast) {
        if (caster.isDeadOrDying() || Poltergeist.body(caster) != cast.body || SpiritDuel.duelRole(caster) != 0) {
            return "Você perdeu a concentração";
        }
        if (target == null || !target.isAlive() || refusal(target) != null) {
            return "A mente do alvo escapou de você";
        }
        if (target.level() != caster.level() || target.distanceToSqr(caster) > RANGE * RANGE) {
            return "O alvo saiu do seu alcance";
        }
        return null;
    }

    private static void tickCast(ServerPlayer caster, ServerPlayer target, Cast cast) {
        holdCaster(caster, cast);
        ServerLevel level = caster.serverLevel();
        float progress = cast.ticks / (float) CAST_TICKS;
        castParticles(level, caster, cast);
        if (cast.ticks % 50 == 0) {
            level.playSound(null, caster.getX(), caster.getY(), caster.getZ(),
                    SoundEvents.ILLUSIONER_PREPARE_BLINDNESS, SoundSource.PLAYERS, 0.8f, 0.7f);
        }

        // O alvo: o coração acelerando, as partículas na cabeça e o aviso cada vez mais embaralhado
        if (cast.ticks >= cast.nextBeat) {
            target.playNotifySound(SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.0f, 1.0f);
            cast.nextBeat = cast.ticks + Math.round(Mth.lerp(progress, FIRST_BEAT_TICKS, LAST_BEAT_TICKS));
        }
        if (cast.ticks % 5 == 0) {
            level.sendParticles(ParticleTypes.WITCH, target.getX(), target.getEyeY() + 0.4, target.getZ(), 2, 0.25, 0.15, 0.25, 0.0);
        }
        if (cast.ticks % TEXT_INTERVAL_TICKS == 0) {
            showWarning(target, progress);
        }
    }

    // Lentidão III em qualquer forma; na forma fantasmagórica, tangível
    private static void holdCaster(ServerPlayer caster, Cast cast) {
        // Uma Lentidão mais forte que já estivesse nele fica
        MobEffectInstance slowness = caster.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        if (slowness == null || slowness.getAmplifier() < SLOWNESS_AMPLIFIER
                || (slowness.getAmplifier() == SLOWNESS_AMPLIFIER && slowness.getDuration() < SLOWNESS_TICKS / 2)) {
            caster.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SLOWNESS_TICKS, SLOWNESS_AMPLIFIER, false, false, true));
        }
        if (cast.body == PhantomFantasiaRegistry.BODY_GHOST) {
            GhostlyComposition.holdTangible(caster);
        }
    }

    // Como as do evocador: na forma fantasmagórica, saindo das mãos erguidas; num corpo (que pode ser de um bicho),
    // girando em volta dele
    private static void castParticles(ServerLevel level, ServerPlayer caster, Cast cast) {
        if (cast.body == PhantomFantasiaRegistry.BODY_GHOST) {
            float angle = caster.yBodyRot * Mth.DEG_TO_RAD + Mth.cos(caster.tickCount * 0.6662f) * 0.25f;
            double dx = Mth.cos(angle) * 0.7;
            double dz = Mth.sin(angle) * 0.7;
            level.sendParticles(SPELL, caster.getX() + dx, caster.getY() + 1.85, caster.getZ() + dz, 1, 0, 0, 0, 0);
            level.sendParticles(SPELL, caster.getX() - dx, caster.getY() + 1.85, caster.getZ() - dz, 1, 0, 0, 0, 0);
        } else if (cast.ticks % 2 == 0) {
            float angle = cast.ticks * 0.35f;
            double radius = Math.max(0.6, caster.getBbWidth());
            level.sendParticles(SPELL, caster.getX() + Mth.cos(angle) * radius, caster.getY() + caster.getBbHeight() * 0.6,
                    caster.getZ() + Mth.sin(angle) * radius, 1, 0, 0, 0, 0);
        }
    }

    // O aviso na tela do alvo: com o progresso, cada vez mais letras trocadas ou ilegíveis, do cinza ao vermelho
    private static void showWarning(ServerPlayer target, float progress) {
        RandomSource random = target.getRandom();
        ChatFormatting color = progress < 0.4f ? ChatFormatting.GRAY : progress < 0.75f ? ChatFormatting.DARK_PURPLE : ChatFormatting.DARK_RED;
        MutableComponent text = Component.empty();
        for (char letter : WARNING.toCharArray()) {
            if (letter == ' ' || random.nextFloat() >= progress * 0.85f) {
                text.append(Component.literal(String.valueOf(letter)).withStyle(color));
            } else if (random.nextBoolean()) {
                text.append(Component.literal(String.valueOf(letter)).withStyle(color, ChatFormatting.OBFUSCATED));
            } else {
                text.append(Component.literal(String.valueOf(GLITCH.charAt(random.nextInt(GLITCH.length())))).withStyle(color));
            }
        }
        target.connection.send(new ClientboundSetTitlesAnimationPacket(0, TEXT_INTERVAL_TICKS + 10, 10));
        target.connection.send(new ClientboundSetSubtitleTextPacket(text));
        target.connection.send(new ClientboundSetTitleTextPacket(Component.empty()));
    }

    private static void endCast(ServerPlayer caster) {
        CASTS.remove(caster.getUUID());
        Poltergeist.setState(caster, PhantomFantasiaRegistry.MINDLESS_CAST, CAST_ID, 0);
        MobEffectInstance slowness = caster.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        if (slowness != null && slowness.getAmplifier() == SLOWNESS_AMPLIFIER && slowness.getDuration() <= SLOWNESS_TICKS) {
            caster.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        }
    }

    private static void releaseTarget(@Nullable ServerPlayer target) {
        if (target != null) {
            target.connection.send(new ClientboundClearTitlesPacket(true));
        }
    }

    private static void cancel(ServerPlayer caster, Cast cast, String reason) {
        endCast(caster);
        releaseTarget(caster.server.getPlayerList().getPlayer(cast.target));
        setCooldown(caster.getUUID(), caster.server.overworld().getGameTime(), CANCELLED_COOLDOWN_TICKS);
        caster.level().playSound(null, caster.getX(), caster.getY(), caster.getZ(),
                SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.6f, 0.8f);
        caster.displayClientMessage(Component.literal(reason).withStyle(ChatFormatting.GRAY), true);
    }

    private static void succeed(ServerPlayer caster, ServerPlayer target) {
        endCast(caster);
        releaseTarget(target);
        ServerLevel level = target.serverLevel();
        double x = target.getX();
        double y = target.getY();
        double z = target.getZ();
        if (!Psychosis.send(target, caster, PSYCHOSIS_TICKS)) {
            setCooldown(caster.getUUID(), caster.server.overworld().getGameTime(), CANCELLED_COOLDOWN_TICKS);
            caster.displayClientMessage(Component.literal("A psicose não encontrou para onde levar o alvo").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        // Até ele voltar, e mais o minuto depois disso (que recomeça quando ele volta, ver onPsychosisOver)
        setCooldown(caster.getUUID(), caster.server.overworld().getGameTime(), PSYCHOSIS_TICKS + COOLDOWN_TICKS);
        PSYCHOSIS_ENDS.put(caster.getUUID(), caster.server.overworld().getGameTime() + PSYCHOSIS_TICKS);
        caster.level().playSound(null, caster.getX(), caster.getY(), caster.getZ(),
                SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 1.0f, 0.7f);
        level.playSound(null, x, y, z, SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 1.0f, 0.6f);
        level.sendParticles(ParticleTypes.WITCH, x, y + 1.0, z, 30, 0.3, 0.7, 0.3, 0.05);
        caster.displayClientMessage(Component.literal("A mente de " + target.getName().getString() + " se perdeu na psicose")
                .withStyle(ChatFormatting.DARK_PURPLE), true);
    }

    // ===== O que quebra a conjuração =====

    // Um golpe de jogador (ou de um projétil dele) no Phantom Fantasia, em qualquer forma. HIGHEST: antes da Composição
    // Fantasmagórica cancelar o dano (que vai para o espírito). Um golpe que a Evasão ou o Manto Abissal do Iron's
    // Spellbooks vão esquivar (mais tarde, no mesmo evento) não acerta, então não quebra nada
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer caster)
                || IronsSpellbooksCompat.wouldEvade(caster, event.getSource())) {
            return;
        }
        Cast cast = CASTS.get(caster.getUUID());
        Entity attacker = event.getSource().getEntity();
        if (cast != null && attacker instanceof Player && attacker != caster) {
            cancel(caster, cast, "Um golpe quebrou a sua concentração");
            // O espírito pego no meio da conjuração (já tangível por ela) continua tangível, com as regras do Julgamento
            if (cast.body == PhantomFantasiaRegistry.BODY_GHOST && GhostlyComposition.isGhost(caster)) {
                GhostlyComposition.destabilize(caster);
            }
        }
    }

    // ===== Saída e desligamento =====

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        LAST_PRESS.remove(player.getUUID());
        Cast cast = CASTS.get(player.getUUID());
        if (cast != null) {
            cancel(player, cast, "Você perdeu a concentração");
        }
    }

    // As recargas são do relógio do mundo: num jogo sozinho, o mundo seguinte começa com o relógio do zero, então nada
    // pode passar de um para o outro
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (UUID casterId : List.copyOf(CASTS.keySet())) {
            ServerPlayer caster = event.getServer().getPlayerList().getPlayer(casterId);
            if (caster != null) {
                endCast(caster);
            }
        }
        CASTS.clear();
        COOLDOWN_ENDS.clear();
        COOLDOWN_PHASE.clear();
        PSYCHOSIS_ENDS.clear();
        LAST_PRESS.clear();
    }
}
