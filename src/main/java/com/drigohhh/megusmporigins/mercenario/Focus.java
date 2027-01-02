package com.drigohhh.megusmporigins.mercenario;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.mercenario.MercenarioRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.Modifiers;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import com.drigohhh.megusmporigins.util.PrivateGlowTracker;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.List;
import java.util.Map;
import java.util.UUID;

// Foco (tecla 1 do Mercenário; /megusmp_origins_merc_focus): por 8s, ao som de uma batida de coração que só ele ouve,
// todo mob e jogador a até 30 blocos fica com um contorno vermelho que só ele vê, inclusive através das paredes (o
// mesmo PrivateGlowTracker da Ecolocalização Sísmica da Encrid).
// - Os marcados levam +25% do dano dele (+40% procurado, no Neutro e no Agressivo do Livro de Contas) e Fraqueza I
//   por 5s a cada acerto dele.
// - Arco, besta e tridente carregam 50% mais rápido (no lugar dos 25% do Caçador: Mercenary.updateQuickDraw).
// - Ele fica com Lentidão II, que é um modificador de velocidade: o leite não tira.
// - Recarga de 90s depois dos 8s, salva com o jogador. O relógio (SkillClock.MERC_FOCUS) mostra os 8s e a recarga.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Focus {
    private static final int ACTIVE_TICKS = 8 * 20;
    private static final int COOLDOWN_TICKS = 90 * 20;
    private static final double RADIUS = 30.0;
    private static final int SCAN_INTERVAL = 10;
    private static final int HEARTBEAT_INTERVAL = 20;
    private static final int WEAKNESS_TICKS = 5 * 20;
    private static final float MARK_BONUS = 1.25f;
    private static final float WANTED_MARK_BONUS = 1.40f;
    // Lentidão II: -15% por nível, sobre o total
    private static final ResourceLocation SLOW_ID = MeguSMPOrigins.id("merc_focus_slow");
    private static final double SLOW = -0.30;

    // Até quando (gameTime) vai o Foco de cada um
    private static final Map<UUID, Long> ACTIVE_UNTIL = PlayerMemory.untilLogout();
    private static final PrivateGlowTracker GLOW = new PrivateGlowTracker("megusmp_origins_merc_focus", ChatFormatting.RED);

    private Focus() {}

    public static boolean isActive(ServerPlayer player) {
        return ACTIVE_UNTIL.containsKey(player.getUUID());
    }

    // Marcado agora: o Foco dele ligado e o alvo a até RADIUS blocos
    private static boolean isMarked(ServerPlayer mercenary, LivingEntity target) {
        return target != mercenary && isActive(mercenary) && !(target instanceof ArmorStand)
                && target.level() == mercenary.level() && target.distanceToSqr(mercenary) <= RADIUS * RADIUS;
    }

    // O multiplicador do dano do Mercenário neste alvo
    static float bonus(ServerPlayer mercenary, LivingEntity target) {
        if (!isMarked(mercenary, target)) {
            return 1.0f;
        }
        return Ledger.isWanted(mercenary) ? WANTED_MARK_BONUS : MARK_BONUS;
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_merc_focus")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    use(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void use(ServerPlayer player) {
        if (!Mercenary.isMercenary(player) || !SkillClocks.freshPress(player, SkillClock.MERC_FOCUS)
                || player.isSpectator() || player.isDeadOrDying() || isActive(player)) {
            return;
        }
        if (SkillClocks.refuseIfCooling(player, player.getData(MercenarioRegistry.FOCUS_USED),
                ACTIVE_TICKS + COOLDOWN_TICKS, "Foco")) {
            return;
        }
        long now = player.level().getGameTime();
        player.setData(MercenarioRegistry.FOCUS_USED, now);
        ACTIVE_UNTIL.put(player.getUUID(), now + ACTIVE_TICKS);
        Modifiers.set(player, Attributes.MOVEMENT_SPEED, SLOW_ID, SLOW, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        Mercenary.updateQuickDraw(player);
        scan(player);
        heartbeat(player);
        player.displayClientMessage(Component.literal("Foco").withStyle(ChatFormatting.RED), true);
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Long until = ACTIVE_UNTIL.get(player.getUUID());
        if (until == null) {
            return;
        }
        long now = player.level().getGameTime();
        if (now >= until || !player.isAlive() || !Mercenary.isMercenary(player)) {
            stop(player);
            return;
        }
        GLOW.tick(player, now);
        long elapsed = ACTIVE_TICKS - (until - now);
        if (elapsed % SCAN_INTERVAL == 0) {
            scan(player);
        }
        if (elapsed % HEARTBEAT_INTERVAL == 0) {
            heartbeat(player);
        }
    }

    private static void scan(ServerPlayer player) {
        List<LivingEntity> seen = player.serverLevel().getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(RADIUS),
                entity -> entity != player && entity.isAlive() && !entity.isSpectator() && !(entity instanceof ArmorStand)
                        && entity.distanceToSqr(player) <= RADIUS * RADIUS);
        GLOW.show(player, seen);
    }

    // Só ele ouve
    private static void heartbeat(ServerPlayer player) {
        player.playNotifySound(SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 1.0f, 0.8f);
    }

    static void stop(ServerPlayer player) {
        if (ACTIVE_UNTIL.remove(player.getUUID()) == null) {
            return;
        }
        GLOW.clear(player);
        Modifiers.remove(player, Attributes.MOVEMENT_SPEED, SLOW_ID);
        Mercenary.updateQuickDraw(player);
    }

    // A Fraqueza I nos marcados que ele acertou de verdade
    @SubscribeEvent
    public static void onDamaged(LivingDamageEvent.Post event) {
        if (event.getNewDamage() > 0 && event.getSource().getEntity() instanceof ServerPlayer attacker
                && isMarked(attacker, event.getEntity())) {
            event.getEntity().addEffect(new MobEffectInstance(MobEffects.WEAKNESS, WEAKNESS_TICKS, 0), attacker);
        }
    }

    // Ao sair, o modificador (temporário) e o Foco acabam sozinhos; o contorno o cliente esquece
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        GLOW.forget(event.getEntity().getUUID());
    }

    public static void syncClock(ServerPlayer player) {
        Long until = ACTIVE_UNTIL.get(player.getUUID());
        long used = player.getData(MercenarioRegistry.FOCUS_USED);
        SkillClocks.sync(player, SkillClock.MERC_FOCUS, Mercenary.isMercenary(player), until == null ? 0L : until,
                ACTIVE_TICKS, 0L, 0, used == 0L ? 0L : used + ACTIVE_TICKS + COOLDOWN_TICKS, COOLDOWN_TICKS);
    }
}
