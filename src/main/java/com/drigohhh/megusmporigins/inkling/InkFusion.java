package com.drigohhh.megusmporigins.inkling;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.abysswalker.AbyssVeil;
import com.drigohhh.megusmporigins.compat.PlayerReviveCompat;
import com.drigohhh.megusmporigins.darkslayer.YamatoPortal;
import com.drigohhh.megusmporigins.inacabado.OutOfDraft;
import com.drigohhh.megusmporigins.network.InkFusionInvitePayload;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.pinoquio.ClockworkBody;
import com.drigohhh.megusmporigins.registry.inkling.InklingRegistry;
import com.drigohhh.megusmporigins.skillclock.KeyPress;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.tochaescura.ShadowCommand;
import com.drigohhh.megusmporigins.util.Aim;
import com.drigohhh.megusmporigins.util.Modifiers;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.CommandEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Fusão à Tinta (a tecla 2 dos Inklings; /megusmp_origins_ink_fusion): os Brincos de Tinta.
// - Mirando um jogador a até RANGE blocos, ele recebe a tela dos brincos (client/InkFusionScreen) e tem INVITE_TICKS para
//   aceitar. Só com o sim dele os dois se fundem.
// - Fundidos, por até DURATION_TICKS (5min), o Inkling manda no corpo e o outro fica dentro da sombra dele, só olhando:
//   montado nele, invisível, sem levar dano (o que o acertar vai para o Inkling), sem agir e sem usar habilidades.
//   Segurar a tecla por 1s desfaz antes da hora; o outro sair do jogo também.
// - Em cima da própria tinta, o Inkling fundido recupera 1 coração e meia coxinha (com saturação) por segundo.
// - O golpe que o mataria desfaz a fusão em vez de matar: ele fica com BROKEN_HEALTH de vida e, por WEAK_TICKS (5min, que
//   continuam valendo depois de morrer ou sair), leva 5x o dano de tudo (InkBody). O vazio e o /kill matam mesmo assim, e
//   também o deixam fraco.
// - Recarga de COOLDOWN_TICKS quando a fusão acaba.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class InkFusion {
    public static final int HOST = 1;
    public static final int INSIDE = 2;

    private static final double RANGE = 6.0;
    private static final double ANSWER_RANGE = 16.0;
    private static final int INVITE_TICKS = 20 * 20;
    private static final int REFUSED_TICKS = 10 * 20;
    public static final int DURATION_TICKS = 5 * 60 * 20;
    public static final int COOLDOWN_TICKS = 5 * 60 * 20;
    public static final int WEAK_TICKS = 5 * 60 * 20;
    private static final int SPLIT_HOLD_TICKS = 20;
    private static final int HEAL_TICKS = 10;
    private static final int FEED_TICKS = 20;
    private static final float BROKEN_HEALTH = 8.0f;
    private static final int GRACE_TICKS = 40;
    private static final int LOST_TICKS = 60;
    private static final int GREET_TICKS = 4;
    private static final String COMMAND_PREFIX = MeguSMPOrigins.MODID + "_";
    private static final ResourceLocation STATE_ID = MeguSMPOrigins.id("ink_fusion_state");

    private static final class Fusion {
        final UUID host;
        final UUID partner;
        final long endsAt;
        // Há quantos ticks o outro não consegue voltar para a sombra
        int lost;
        // Quando contar ao outro onde ele está (0 = já contou): ao montar, o jogo escreve "aperte Shift para desmontar", o que
        // aqui não vale, e o nosso aviso tem de chegar depois
        long greetAt;

        Fusion(UUID host, UUID partner, long endsAt) {
            this.host = host;
            this.partner = partner;
            this.endsAt = endsAt;
        }
    }

    private record Invite(UUID id, UUID host, UUID target, long endsAt) {}

    // Só no servidor: as fusões por quem manda no corpo, os pedidos por quem pediu, quem está segurando a tecla para
    // desfazer, as descidas que nós mesmos fazemos e o respiro de quem acabou de cair fundido
    private static final Map<UUID, Fusion> FUSIONS = PlayerMemory.untilServerStops();
    private static final Map<UUID, Invite> INVITES = PlayerMemory.untilLogout();
    private static final Map<UUID, Long> HOLDING = PlayerMemory.untilLogout();
    private static final Map<UUID, Long> GRACE = PlayerMemory.untilLogout();
    // Quem recusou, e até quando não recebe outro pedido
    private static final Map<UUID, Long> REFUSED = PlayerMemory.untilLogout();
    private static final Set<UUID> LEAVING = new HashSet<>();
    private static final KeyPress PRESS = new KeyPress();

    private InkFusion() {}

    // ===== Consultas (valem nos dois lados: o atributo é sincronizado) =====

    public static int state(Player player) {
        return (int) Math.round(player.getAttributeValue(InklingRegistry.INK_FUSION));
    }

    public static boolean isHost(Player player) {
        return state(player) == HOST;
    }

    // Dentro da sombra de um Inkling
    public static boolean isInside(Player player) {
        return state(player) == INSIDE;
    }

    static boolean isWeak(ServerPlayer player) {
        return player.hasData(InklingRegistry.WEAK_END)
                && player.getData(InklingRegistry.WEAK_END) > player.level().getGameTime();
    }

    @Nullable
    private static Fusion around(ServerPlayer partner) {
        for (Fusion fusion : FUSIONS.values()) {
            if (fusion.partner.equals(partner.getUUID())) {
                return fusion;
            }
        }
        return null;
    }

    private static void notice(ServerPlayer player, String key, Object... args) {
        Inkling.notice(player, "fusion." + key, args);
    }

    // ===== A tecla =====

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_ink_fusion")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    press(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void press(ServerPlayer player) {
        if (!PRESS.isFresh(player) || !Inkling.isInkling(player) || !player.isAlive()) {
            return;
        }
        long now = player.level().getGameTime();
        Fusion fusion = FUSIONS.get(player.getUUID());
        if (fusion != null) {
            notice(player, "left", Inkling.time(fusion.endsAt - now));
            if (SkillKeyPayload.isHeld(player)) {
                HOLDING.put(player.getUUID(), now);
            }
            return;
        }
        if (!Inkling.canUse(player)) {
            return;
        }
        if (isWeak(player)) {
            notice(player, "weak", Inkling.time(player.getData(InklingRegistry.WEAK_END) - now));
            return;
        }
        long cooldown = player.getData(InklingRegistry.FUSION_COOLDOWN_END) - now;
        if (cooldown > 0) {
            notice(player, "cooldown", Inkling.time(cooldown));
            return;
        }
        Invite sent = INVITES.get(player.getUUID());
        if (sent != null && sent.endsAt > now) {
            notice(player, "pending");
            return;
        }
        ServerPlayer target = Aim.player(player, RANGE, other -> true);
        if (target == null) {
            notice(player, "no_target");
            return;
        }
        if (!isFree(player) || !isFree(target) || REFUSED.getOrDefault(target.getUUID(), 0L) > now) {
            notice(player, "not_now", target.getDisplayName());
            return;
        }
        Invite invite = new Invite(UUID.randomUUID(), player.getUUID(), target.getUUID(), now + INVITE_TICKS);
        INVITES.put(player.getUUID(), invite);
        PacketDistributor.sendToPlayer(target, new InkFusionInvitePayload(invite.id, player.getUUID(),
                player.getGameProfile().getName(), INVITE_TICKS));
        notice(player, "sent", target.getDisplayName());
        target.playNotifySound(SoundEvents.GLOW_SQUID_AMBIENT, SoundSource.PLAYERS, 1.0f, 0.5f);
        player.playNotifySound(SoundEvents.INK_SAC_USE, SoundSource.PLAYERS, 1.0f, 0.6f);
    }

    // Nenhuma outra skill está com ele (uma viagem com volta, o véu, a estátua, outra sombra)
    private static boolean isFree(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && state(player) == 0 && !player.isSleeping()
                && !YamatoPortal.sealed(player) && !ClockworkBody.isPetrified(player) && !AbyssVeil.isActive(player)
                && !OutOfDraft.isActive(player) && !ShadowCommand.isHidden(player) && !PlayerReviveCompat.isDowned(player);
    }

    // A resposta da tela (InkFusionAnswerPayload)
    public static void answer(ServerPlayer target, UUID inviteId, boolean accept) {
        long now = target.level().getGameTime();
        Invite invite = INVITES.values().stream().filter(sent -> sent.id.equals(inviteId)
                && sent.target.equals(target.getUUID())).findFirst().orElse(null);
        if (invite == null) {
            return;
        }
        INVITES.remove(invite.host);
        ServerPlayer host = target.server.getPlayerList().getPlayer(invite.host);
        if (host == null) {
            return;
        }
        if (!accept) {
            REFUSED.put(target.getUUID(), now + REFUSED_TICKS);
            notice(host, "refused", target.getDisplayName());
            return;
        }
        if (invite.endsAt < now || !isFree(host) || !isFree(target) || !Inkling.isInkling(host) || Inkling.isWet(host)
                || host.level() != target.level() || host.distanceToSqr(target) > ANSWER_RANGE * ANSWER_RANGE) {
            notice(host, "lost_invite");
            notice(target, "lost_invite");
            return;
        }
        start(host, target, now);
    }

    // ===== Fundidos =====

    private static void start(ServerPlayer host, ServerPlayer partner, long now) {
        partner.closeContainer();
        partner.stopUsingItem();
        partner.ejectPassengers();
        leave(partner);
        host.ejectPassengers();
        setState(host, HOST);
        setState(partner, INSIDE);
        Fusion fusion = new Fusion(host.getUUID(), partner.getUUID(), now + DURATION_TICKS);
        fusion.greetAt = now + GREET_TICKS;
        FUSIONS.put(host.getUUID(), fusion);
        hide(host, partner);
        burst(host, 140);
        ServerLevel level = host.serverLevel();
        level.playSound(null, host.getX(), host.getY(), host.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.5f, 0.6f);
        level.playSound(null, host.getX(), host.getY(), host.getZ(), SoundEvents.SQUID_SQUIRT, SoundSource.PLAYERS, 2.0f, 0.5f);
        notice(host, "start", partner.getDisplayName());
    }

    private static void setState(ServerPlayer player, int state) {
        Modifiers.setOrRemove(player, InklingRegistry.INK_FUSION, STATE_ID, state, AttributeModifier.Operation.ADD_VALUE);
    }

    private static boolean hide(ServerPlayer host, ServerPlayer partner) {
        boolean riding = partner.startRiding(host, true);
        partner.setInvisible(true);
        partner.clearFire();
        return riding;
    }

    private static void leave(ServerPlayer partner) {
        LEAVING.add(partner.getUUID());
        try {
            partner.stopRiding();
        } finally {
            LEAVING.remove(partner.getUUID());
        }
        partner.setInvisible(partner.hasEffect(MobEffects.INVISIBILITY));
    }

    private static void burst(ServerPlayer at, int amount) {
        at.serverLevel().sendParticles(ParticleTypes.SQUID_INK, at.getX(), at.getY(0.5), at.getZ(), amount, 0.5, 0.9, 0.5, 0.16);
    }

    // A fusão acaba (o tempo, a tecla, uma morte, alguém saiu): cada um com o seu corpo
    private static void end(MinecraftServer server, Fusion fusion, String why) {
        FUSIONS.remove(fusion.host);
        HOLDING.remove(fusion.host);
        ServerPlayer host = server.getPlayerList().getPlayer(fusion.host);
        ServerPlayer partner = server.getPlayerList().getPlayer(fusion.partner);
        if (partner != null) {
            setState(partner, 0);
            leave(partner);
            if (host != null && host.level() == partner.level()) {
                partner.teleportTo(host.getX(), host.getY(), host.getZ());
            }
            partner.resetFallDistance();
            notice(partner, why);
        }
        if (host != null) {
            setState(host, 0);
            host.setData(InklingRegistry.FUSION_COOLDOWN_END, host.level().getGameTime() + COOLDOWN_TICKS);
            burst(host, 90);
            host.serverLevel().playSound(null, host.getX(), host.getY(), host.getZ(), SoundEvents.SLIME_BLOCK_BREAK,
                    SoundSource.PLAYERS, 1.6f, 0.5f);
            notice(host, why);
        }
    }

    // ===== A cada tick =====

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        long now = server.overworld().getGameTime();
        for (Invite invite : List.copyOf(INVITES.values())) {
            if (invite.endsAt < now) {
                INVITES.remove(invite.host);
                ServerPlayer host = server.getPlayerList().getPlayer(invite.host);
                if (host != null) {
                    notice(host, "expired");
                }
            }
        }
        for (Fusion fusion : List.copyOf(FUSIONS.values())) {
            tick(server, fusion, now);
        }
    }

    private static void tick(MinecraftServer server, Fusion fusion, long now) {
        ServerPlayer host = server.getPlayerList().getPlayer(fusion.host);
        ServerPlayer partner = server.getPlayerList().getPlayer(fusion.partner);
        if (host == null || partner == null || !host.isAlive() || !partner.isAlive() || host.isSpectator()
                || partner.isSpectator() || !Inkling.isInkling(host)) {
            end(server, fusion, "lost");
            return;
        }
        if (now >= fusion.endsAt) {
            end(server, fusion, "end");
            return;
        }
        Long held = HOLDING.get(fusion.host);
        if (held != null) {
            if (!SkillKeyPayload.isHeld(host)) {
                HOLDING.remove(fusion.host);
            } else if (now - held >= SPLIT_HOLD_TICKS) {
                end(server, fusion, "split");
                return;
            }
        }
        keepInside(server, fusion, host, partner, now);
        if (!FUSIONS.containsKey(fusion.host) || !InkZones.isOnOwnInk(host)) {
            return;
        }
        if (now % HEAL_TICKS == 0 && host.getHealth() < host.getMaxHealth()) {
            host.heal(1.0f);
            host.serverLevel().sendParticles(ParticleTypes.SQUID_INK, host.getX(), host.getY() + 0.1, host.getZ(), 2, 0.4, 0.05, 0.4, 0.01);
        }
        if (now % FEED_TICKS == 0) {
            host.getFoodData().eat(1, 0.5f);
        }
    }

    private static void keepInside(MinecraftServer server, Fusion fusion, ServerPlayer host, ServerPlayer partner, long now) {
        if (partner.getVehicle() != host) {
            // Ele atravessou um portal, foi teleportado...: a sombra vai atrás
            if (++fusion.lost > LOST_TICKS) {
                end(server, fusion, "lost");
                return;
            }
            if (partner.level() != host.level() || partner.distanceToSqr(host) > 4.0) {
                leave(partner);
                partner.teleportTo(host.serverLevel(), host.getX(), host.getY(), host.getZ(), partner.getYRot(), partner.getXRot());
            }
            if (hide(host, partner)) {
                fusion.greetAt = now + GREET_TICKS;
            }
        } else {
            fusion.lost = 0;
            if (fusion.greetAt != 0 && now >= fusion.greetAt) {
                fusion.greetAt = 0;
                notice(partner, "start_inside", host.getDisplayName());
            }
        }
        // A invisibilidade some quando os efeitos mudam (o vanilla a recalcula): fica ligada
        partner.setInvisible(true);
        partner.clearFire();
        partner.setAirSupply(partner.getMaxAirSupply());
        partner.resetFallDistance();
        partner.getFoodData().setExhaustion(0.0f);
        // Quem já estava atrás dele perde o alvo
        if (now % 20 == 0) {
            for (Mob mob : host.serverLevel().getEntitiesOfClass(Mob.class, host.getBoundingBox().inflate(32.0),
                    mob -> mob.getTarget() == partner)) {
                mob.setTarget(host);
            }
        }
    }

    // O Shift não tira ninguém da sombra
    @SubscribeEvent
    public static void onMount(EntityMountEvent event) {
        if (event.isDismounting() && event.getEntityMounting() instanceof ServerPlayer partner && isInside(partner)
                && !LEAVING.contains(partner.getUUID()) && partner.isShiftKeyDown()
                && event.getEntityBeingMounted() instanceof ServerPlayer host && host.isAlive() && !host.isRemoved()
                && !host.hasDisconnected()) {
            event.setCanceled(true);
        }
    }

    // ===== Dentro da sombra: só olha =====

    // O que acertaria a sombra acerta o corpo
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        DamageSource source = event.getSource();
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        Long grace = GRACE.get(player.getUUID());
        if (grace != null) {
            if (grace > player.level().getGameTime()) {
                event.setCanceled(true);
                return;
            }
            GRACE.remove(player.getUUID());
        }
        if (!isInside(player)) {
            return;
        }
        event.setCanceled(true);
        Fusion fusion = around(player);
        ServerPlayer host = fusion == null ? null : player.server.getPlayerList().getPlayer(fusion.host);
        if (host != null && source.getEntity() instanceof LivingEntity attacker && attacker != host && attacker != player) {
            host.hurt(source, event.getAmount());
        }
    }

    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        if (event.getNewAboutToBeSetTarget() instanceof ServerPlayer player && isInside(player)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onCommand(CommandEvent event) {
        if (!(event.getParseResults().getContext().getSource().getEntity() instanceof ServerPlayer player) || !isInside(player)) {
            return;
        }
        String command = event.getParseResults().getReader().getString().trim();
        if ((command.startsWith("/") ? command.substring(1) : command).startsWith(COMMAND_PREFIX)) {
            event.setCanceled(true);
            notice(player, "no_skills");
        }
    }

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        cancelIfInside(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        cancelIfInside(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        cancelIfInside(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        cancelIfInside(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        cancelIfInside(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        cancelIfInside(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        cancelIfInside(event.getPlayer(), event);
    }

    private static void cancelIfInside(Player player, ICancellableEvent event) {
        if (isInside(player)) {
            event.setCanceled(true);
        }
    }

    // ===== Cair fundido =====

    // HIGHEST: antes de o PlayerRevive deixá-lo caído
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Fusion fusion = FUSIONS.get(player.getUUID());
        if (fusion == null) {
            Fusion other = around(player);
            if (other != null) {
                end(player.server, other, "lost");
            }
            return;
        }
        boolean certain = event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || event.getSource().is(PlayerReviveCompat.BLED_TO_DEATH);
        if (!certain) {
            event.setCanceled(true);
            player.setHealth(Math.min(BROKEN_HEALTH, player.getMaxHealth()));
            player.clearFire();
            GRACE.put(player.getUUID(), player.level().getGameTime() + GRACE_TICKS);
        }
        end(player.server, fusion, "broken");
        player.setData(InklingRegistry.WEAK_END, player.level().getGameTime() + WEAK_TICKS);
        player.sendSystemMessage(Component.translatable("message.megusmp_origins.inkling.fusion.broken_chat")
                .withStyle(ChatFormatting.LIGHT_PURPLE));
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TOTEM_USE,
                SoundSource.PLAYERS, 0.8f, 0.5f);
    }

    // HIGH: antes de o PlayerMemory esquecer e de o jogador ser salvo
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Fusion fusion = FUSIONS.getOrDefault(player.getUUID(), around(player));
        if (fusion != null) {
            end(player.server, fusion, "lost");
        }
    }

    // ===== O relógio =====

    public static void syncClock(ServerPlayer player) {
        Fusion fusion = FUSIONS.get(player.getUUID());
        SkillClocks.sync(player, SkillClock.INK_FUSION, Inkling.isInkling(player), fusion == null ? 0L : fusion.endsAt,
                DURATION_TICKS, player.getData(InklingRegistry.WEAK_END), WEAK_TICKS,
                player.getData(InklingRegistry.FUSION_COOLDOWN_END), COOLDOWN_TICKS);
    }
}
