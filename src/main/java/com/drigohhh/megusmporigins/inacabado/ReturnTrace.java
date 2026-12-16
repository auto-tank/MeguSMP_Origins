package com.drigohhh.megusmporigins.inacabado;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.inacabado.InacabadoRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

// Traço de Retorno: o poder do NeoOrigins só roda /megusmp_origins_return_trace; o MeguSMP Origins guarda por onde cada jogador passou
// nos últimos 5s e o leva de volta ao ponto mais antigo. Depois disso vem a passiva: 5s sem tomar dano nenhum,
// sendo que nos primeiros 2,5s ele também não causa dano.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class ReturnTrace {
    public static final int HISTORY_TICKS = 5 * 20;
    public static final int NAUSEA_TICKS = 13 * 20;
    public static final int IMMUNE_TICKS = 5 * 20;
    public static final int PACIFIED_TICKS = IMMUNE_TICKS / 2;
    public static final int COOLDOWN_TICKS = 30 * 20;

    // Posições de cada jogador no último HISTORY_TICKS, da mais antiga para a mais nova (só no servidor).
    // Vale para todos os jogadores: são só 100 Vec3 por jogador, e evita depender de saber a origem de cada um.
    private static final Map<UUID, Deque<Vec3>> HISTORY = new HashMap<>();
    // gameTime em que cada jogador usou o Retorno (só no servidor)
    private static final Map<UUID, Long> RETURNED_AT = new HashMap<>();

    private ReturnTrace() {}

    // Chamado pelo poder do Traço de Retorno no NeoOrigins (que roda comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_return_trace")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    cast(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    // A recarga é do MeguSMP Origins (cooldown_ticks 0 no JSON, para o ícone do NeoOrigins não aparecer no meio da tela): conta do
    // uso, salva com o jogador (RETURN_TRACE_USED); um retorno que não achou lugar não gasta a recarga
    private static void cast(ServerPlayer player) {
        if (!SkillClocks.freshPress(player, SkillClock.RETURN_TRACE)
                || SkillClocks.refuseIfCooling(player, player.getData(InacabadoRegistry.RETURN_TRACE_USED), COOLDOWN_TICKS,
                "Traço de Retorno")) {
            return;
        }
        Vec3 target = findTarget(player);
        if (target == null) {
            return;
        }
        player.setData(InacabadoRegistry.RETURN_TRACE_USED, player.level().getGameTime());
        // Refazer a forma encerra o Fora do Rascunho
        OutOfDraft.stop(player);

        ServerLevel level = player.serverLevel();
        Vec3 from = player.position();
        level.sendParticles(ParticleTypes.SQUID_INK, from.x, from.y + 1.0, from.z, 20, 0.3, 0.5, 0.3, 0.02);
        level.playSound(null, from.x, from.y, from.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8f, 0.5f);

        player.teleportTo(level, target.x, target.y, target.z, player.getYRot(), player.getXRot());
        player.setDeltaMovement(Vec3.ZERO);
        player.hurtMarked = true;
        player.resetFallDistance();

        level.sendParticles(ParticleTypes.WHITE_ASH, target.x, target.y + 1.0, target.z, 40, 0.3, 0.6, 0.3, 0.02);
        level.playSound(null, target.x, target.y, target.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8f, 0.7f);

        // A náusea segue a curva do próprio Minecraft: vai crescendo e some nos últimos 3s do efeito
        player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, NAUSEA_TICKS, 0, false, false, true));
        // e entre 6s e 12s a forma ainda engasga (ver LagGlitches)
        LagGlitches.schedule(player);
        RETURNED_AT.put(player.getUUID(), level.getGameTime());

        // O histórico recomeça a partir do ponto de chegada
        Deque<Vec3> history = HISTORY.get(player.getUUID());
        if (history != null) {
            history.clear();
        }
    }

    // O ponto mais antigo do histórico. Se alguém construiu ali nesse meio tempo, tenta os pontos seguintes.
    @Nullable
    private static Vec3 findTarget(ServerPlayer player) {
        Deque<Vec3> history = HISTORY.get(player.getUUID());
        if (history == null) {
            return null;
        }
        for (Vec3 pos : history) {
            Vec3 offset = pos.subtract(player.position());
            if (player.level().noCollision(player, player.getBoundingBox().move(offset))) {
                return pos;
            }
        }
        return null;
    }

    private static long ticksSinceReturn(Player player) {
        Long at = RETURNED_AT.get(player.getUUID());
        return at == null ? Long.MAX_VALUE : player.level().getGameTime() - at;
    }

    public static boolean isImmune(Player player) {
        return ticksSinceReturn(player) < IMMUNE_TICKS;
    }

    public static boolean isPacified(Player player) {
        return ticksSinceReturn(player) < PACIFIED_TICKS;
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            Deque<Vec3> history = HISTORY.computeIfAbsent(player.getUUID(), uuid -> new ArrayDeque<>());
            if (player.isSpectator() || player.isDeadOrDying() || player.isPassenger()) {
                history.clear();
                continue;
            }
            history.addLast(player.position());
            while (history.size() > HISTORY_TICKS) {
                history.removeFirst();
            }
        }
        long now = event.getServer().overworld().getGameTime();
        for (Iterator<Long> it = RETURNED_AT.values().iterator(); it.hasNext(); ) {
            if (now - it.next() >= IMMUNE_TICKS) {
                it.remove();
            }
        }
    }

    public static boolean isInacabado(Player player) {
        return player.getAttributeValue(InacabadoRegistry.INACABADO) > 0;
    }

    // O relógio acima da fome: os 5s de imunidade em laranja e depois o resto dos 30s de recarga em cinza
    @SubscribeEvent
    public static void onClockTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean inacabado = isInacabado(player);
        long used = 0L;
        if (player.hasData(InacabadoRegistry.RETURN_TRACE_USED)) {
            // O relógio do mundo pode ter voltado: o uso nunca fica no futuro
            SkillClocks.clampStoredTime(player, InacabadoRegistry.RETURN_TRACE_USED, 0);
            used = player.getData(InacabadoRegistry.RETURN_TRACE_USED);
        }
        long now = player.level().getGameTime();
        long immuneEnd = used == 0L ? 0L : used + IMMUNE_TICKS;
        SkillClocks.sync(player, SkillClock.RETURN_TRACE, inacabado, immuneEnd > now ? immuneEnd : 0L, IMMUNE_TICKS,
                0L, 0, used == 0L ? 0L : used + COOLDOWN_TICKS, COOLDOWN_TICKS - IMMUNE_TICKS);
    }

    // Passiva: imune a todo dano por 5s. Void e /kill continuam funcionando.
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        if (event.getEntity() instanceof Player player && isImmune(player)) {
            event.setCanceled(true);
            return;
        }
        // Nos primeiros 2,5s não causa dano em nada (nem com golpes, nem com projéteis)
        Entity attacker = event.getSource().getEntity();
        if (attacker instanceof Player player && isPacified(player)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        if (isPacified(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    // Trocar de dimensão, morrer ou sair do servidor apaga o rastro
    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        HISTORY.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        HISTORY.remove(event.getEntity().getUUID());
        RETURNED_AT.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        HISTORY.remove(event.getEntity().getUUID());
        RETURNED_AT.remove(event.getEntity().getUUID());
    }
}
