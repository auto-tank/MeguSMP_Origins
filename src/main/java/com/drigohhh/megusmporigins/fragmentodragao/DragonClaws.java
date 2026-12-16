package com.drigohhh.megusmporigins.fragmentodragao;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.fragmentodragao.ClawGripEntity;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.fragmentodragao.FragmentoDragaoRegistry;
import com.drigohhh.megusmporigins.registry.monarca.MonarcaRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Me Dá a Mão? (skill 1 do Fragmento de Dragão; o poder do NeoOrigins só roda /megusmp_origins_dragon_claws): cinco garrinhas
// saem de cada mão, uma por dedo, e ficam para fora por CLAWS_TICKS (apertar de novo recolhe antes).
// Com as garras para fora:
// - o clique de ataque numa criatura ou jogador é uma garrada de STRIKE_DAMAGE (4 corações), com qualquer coisa na mão:
//   um golpe comum, que a armadura e a Proteção reduzem (sem os encantamentos, o crítico nem a varredura do item), no
//   máximo um a cada STRIKE_INTERVAL;
// - o clique de usar mirando uma criatura ou jogador a até GRAB_RANGE blocos o agarra (o cliente acha o alvo e avisa,
//   DragonClawPayload; mirando outra coisa, o clique faz o de sempre). Seguro nas garras (ClawGripEntity), ele fica na
//   frente do Fragmento por até 3s, sem poder ferir ninguém (nem o Fragmento), para ser levado para onde ele quiser:
//   o clique de usar de novo o larga ali, e o de
//   ataque o arremessa até THROW_DISTANCE blocos para onde o Fragmento olha (reto para cima ele sobe 5 blocos). Depois
//   de soltar alguém, as garras levam REGRAB_TICKS para agarrar de novo.
// Ficam de fora do agarrão os chefes (tag megusmp_origins:uncapturable), suportes de armadura, quem está no criativo e os
// jogadores que você não pode ferir (PvP desligado) e que não são aliados (os do time do FTB Teams podem ser agarrados).
// Quando as garras se retraem (o tempo acabou, a tecla de novo, a morte ou deixar de ser a origem) ouve-se o estalo de
// um shulker, e a recarga de COOLDOWN_TICKS começa a contar. O relógio da concha de shulker acima da fome mostra as
// garras para fora e depois a recarga (SkillClock.DRAGON_CLAWS).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class DragonClaws {
    public static final int CLAWS_TICKS = 15 * 20;
    private static final int COOLDOWN_TICKS = 30 * 20;
    private static final float STRIKE_DAMAGE = 8.0f;
    private static final int STRIKE_INTERVAL = 12;
    public static final double GRAB_RANGE = 4.0;
    // Folga para o atraso entre o cliente mirar e o servidor conferir
    private static final double GRAB_SLACK = 1.5;
    private static final int REGRAB_TICKS = 3 * 20;
    public static final double THROW_DISTANCE = 5.0;

    public static final byte ACTION_GRAB = 0;
    public static final byte ACTION_DROP = 1;
    public static final byte ACTION_THROW = 2;

    // Só no servidor: as garras para fora de cada um
    private static final class Claws {
        final long endsAt;
        long nextStrike;
        long nextGrab;
        @Nullable
        ClawGripEntity grip;

        Claws(long endsAt) {
            this.endsAt = endsAt;
        }
    }

    private static final Map<UUID, Claws> CLAWS = new HashMap<>();

    private DragonClaws() {}

    // Só no servidor
    public static boolean isOut(ServerPlayer player) {
        return CLAWS.containsKey(player.getUUID());
    }

    public static boolean isGripping(ServerPlayer player) {
        return grip(player) != null;
    }

    @Nullable
    private static ClawGripEntity grip(ServerPlayer player) {
        Claws claws = CLAWS.get(player.getUUID());
        if (claws == null || claws.grip == null) {
            return null;
        }
        if (claws.grip.isRemoved()) {
            claws.grip = null;
            claws.nextGrab = player.level().getGameTime() + REGRAB_TICKS;
            return null;
        }
        return claws.grip;
    }

    // ===== A tecla =====

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_dragon_claws")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    press(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void press(ServerPlayer player) {
        if (!DragonFragment.isFragment(player) || player.isSpectator() || player.isDeadOrDying()
                || !SkillClocks.freshPress(player, SkillClock.DRAGON_CLAWS)) {
            return;
        }
        if (isOut(player)) {
            retract(player);
            return;
        }
        if (SkillClocks.refuseIfCooling(player, player.getData(FragmentoDragaoRegistry.CLAWS_RETRACTED), COOLDOWN_TICKS,
                "Me Dá a Mão?")) {
            return;
        }
        CLAWS.put(player.getUUID(), new Claws(player.level().getGameTime() + CLAWS_TICKS));
        // As garras rasgando para fora dos dedos
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_NETHERITE.value(),
                SoundSource.PLAYERS, 0.8f, 0.7f);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BONE_BLOCK_BREAK,
                SoundSource.PLAYERS, 0.9f, 1.0f);
    }

    // Recolhe as garras (soltando quem estiver preso) e começa a recarga
    private static void retract(ServerPlayer player) {
        Claws claws = CLAWS.remove(player.getUUID());
        if (claws == null) {
            return;
        }
        if (claws.grip != null && !claws.grip.isRemoved()) {
            claws.grip.release();
        }
        player.setData(FragmentoDragaoRegistry.CLAWS_RETRACTED, player.level().getGameTime());
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SHULKER_CLOSE,
                SoundSource.PLAYERS, 1.0f, 1.0f);
    }

    // ===== A garrada =====

    // Nos dois lados: com as garras para fora o golpe comum numa criatura ou jogador não acontece (nem os sons e
    // partículas dele no cliente); no servidor ele vira a garrada. Barcos, molduras, cristais do End e afins continuam
    // levando o golpe comum. Quem está preso nas garras não golpeia nada.
    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        Player attacker = event.getEntity();
        if (isHeld(attacker)) {
            event.setCanceled(true);
            return;
        }
        if (!(event.getTarget() instanceof LivingEntity target)) {
            return;
        }
        boolean out = attacker instanceof ServerPlayer server ? isOut(server)
                : DragonFragment.hasFlag(attacker, DragonFragment.FLAG_CLAWS);
        if (!out) {
            return;
        }
        event.setCanceled(true);
        if (attacker instanceof ServerPlayer player) {
            strike(player, target);
        }
    }

    private static void strike(ServerPlayer player, LivingEntity target) {
        Claws claws = CLAWS.get(player.getUUID());
        long now = player.level().getGameTime();
        player.resetAttackStrengthTicker();
        if (claws == null || now < claws.nextStrike || !target.isAttackable() || target.skipAttackInteraction(player)) {
            return;
        }
        claws.nextStrike = now + STRIKE_INTERVAL;
        if (target.hurt(player.damageSources().playerAttack(player), STRIKE_DAMAGE)) {
            player.setLastHurtMob(target);
            player.causeFoodExhaustion(0.1f);
            ServerLevel level = player.serverLevel();
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), target.getY(0.6), target.getZ(), 1,
                    0.0, 0.0, 0.0, 0.0);
            level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY(0.6), target.getZ(), 8,
                    0.3, 0.3, 0.3, 0.2);
            level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP,
                    SoundSource.PLAYERS, 1.0f, 1.3f);
            level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.SHULKER_HURT_CLOSED,
                    SoundSource.PLAYERS, 0.6f, 1.5f);
        }
    }

    // ===== Quem está preso não revida =====

    // Nenhum dano causado por quem está nas garras: golpe, flecha, poção, explosão de creeper e afins (em todos esses o
    // causador do dano é ele)
    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (isHeld(event.getSource().getEntity())) {
            event.setCanceled(true);
        }
    }

    private static boolean isHeld(@Nullable Entity entity) {
        return entity != null && entity.getVehicle() instanceof ClawGripEntity;
    }

    // ===== Agarrar, largar e arremessar (DragonClawPayload) =====

    public static void handleAction(ServerPlayer player, byte action, int targetId) {
        Claws claws = CLAWS.get(player.getUUID());
        if (claws == null || player.isSpectator() || !player.isAlive()) {
            return;
        }
        ClawGripEntity grip = grip(player);
        switch (action) {
            case ACTION_GRAB -> {
                if (grip == null) {
                    tryGrab(player, claws, targetId);
                }
            }
            case ACTION_DROP -> {
                if (grip != null) {
                    player.swing(InteractionHand.MAIN_HAND, true);
                    grip.release();
                    player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                            SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 1.0f, 0.8f);
                }
            }
            case ACTION_THROW -> {
                if (grip != null) {
                    player.swing(InteractionHand.MAIN_HAND, true);
                    LivingEntity held = grip.held();
                    grip.throwHeld(player.getLookAngle(), THROW_DISTANCE);
                    if (held != null) {
                        player.level().playSound(null, held.getX(), held.getY(), held.getZ(),
                                SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0f, 0.7f);
                    }
                    player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                            SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 0.6f, 1.6f);
                }
            }
            default -> {
            }
        }
    }

    private static void tryGrab(ServerPlayer player, Claws claws, int targetId) {
        long now = player.level().getGameTime();
        if (now < claws.nextGrab) {
            player.displayClientMessage(Component.literal("As garras ainda estão se fechando")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        Entity entity = player.level().getEntity(targetId);
        if (!(entity instanceof LivingEntity target) || !canGrab(player, target)) {
            return;
        }
        Vec3 eye = player.getEyePosition();
        double reach = GRAB_RANGE + GRAB_SLACK;
        if (target.getBoundingBox().distanceToSqr(eye) > reach * reach || !player.hasLineOfSight(target)) {
            return;
        }
        ClawGripEntity grip = ClawGripEntity.grab(player, target);
        if (grip == null) {
            return;
        }
        claws.grip = grip;
        player.swing(InteractionHand.MAIN_HAND, true);
        player.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.SHULKER_CLOSE,
                SoundSource.PLAYERS, 0.8f, 1.4f);
        player.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ARMOR_EQUIP_NETHERITE.value(),
                SoundSource.PLAYERS, 1.0f, 0.6f);
    }

    // Inimigos que podem levar dano seu e os aliados (para levá-los de um lado a outro); chefes e suportes de armadura
    // nunca
    private static boolean canGrab(ServerPlayer player, LivingEntity target) {
        if (target == player || !target.isAlive() || target.isSpectator() || target instanceof ArmorStand
                || target.getType().is(MonarcaRegistry.UNCAPTURABLE)) {
            return false;
        }
        if (target instanceof Player other && other.getAbilities().invulnerable) {
            return false;
        }
        return MediadorAllies.isAlly(player, target) || MediadorAllies.isHarmableFoe(player, target);
    }

    // Agachar não tira ninguém das garras
    @SubscribeEvent
    public static void onDismount(EntityMountEvent event) {
        if (event.isDismounting() && event.getEntityBeingMounted() instanceof ClawGripEntity grip
                && event.getEntityMounting().isShiftKeyDown() && grip.holds(event.getEntityMounting())) {
            event.setCanceled(true);
        }
    }

    // ===== A cada tick: o fim das garras e o relógio =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        long now = player.level().getGameTime();
        Claws claws = CLAWS.get(player.getUUID());
        if (claws != null && (now >= claws.endsAt || !DragonFragment.isFragment(player) || !player.isAlive())) {
            retract(player);
            claws = null;
        }
        if (claws != null) {
            grip(player);
        }
        long retracted = player.getData(FragmentoDragaoRegistry.CLAWS_RETRACTED);
        SkillClocks.sync(player, SkillClock.DRAGON_CLAWS, DragonFragment.isFragment(player),
                claws == null ? 0L : claws.endsAt, CLAWS_TICKS, 0L, 0,
                claws != null || retracted == 0L ? 0L : retracted + COOLDOWN_TICKS, COOLDOWN_TICKS);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && isOut(player)) {
            retract(player);
        }
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ClawGripEntity grip = grip(player);
            if (grip != null) {
                grip.release();
            }
        }
    }

    // A recarga é salva depois deste evento
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && isOut(player)) {
            retract(player);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        CLAWS.clear();
    }
}
