package com.drigohhh.megusmporigins.abysswalker;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.combat.InCombat;
import com.drigohhh.megusmporigins.darkslayer.YamatoPortal;
import com.drigohhh.megusmporigins.entity.abysswalker.RiftPortalEntity;
import com.drigohhh.megusmporigins.inacabado.OutOfDraft;
import com.drigohhh.megusmporigins.network.AbyssalInvitationMenuPayload;
import com.drigohhh.megusmporigins.pinoquio.ClockworkBody;
import com.drigohhh.megusmporigins.registry.abysswalker.AbysswalkerRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Abyssal Invitation (a 4ª tecla, só no Evoluído; o poder do NeoOrigins só roda /megusmp_origins_abyssal_invitation): um
// pedido de conexão dimensional a qualquer jogador do servidor, onde quer que ele esteja.
// - A tecla abre o menu (AbyssalInvitationScreen): o jogador, "Ir" (o Abysswalker vai até ele) ou "Chamar" (ele vem até o
//   Abysswalker) e o botão que manda o convite. Fechar o menu não gasta nada.
// - O outro recebe o pedido no chat, com os botões de aceitar e recusar (/megusmp_convite, que qualquer um pode usar). O
//   pedido vence em 30s, e cada Abysswalker tem um por vez.
// - Aceito, a conexão é canalizada por 5s em volta de quem vai viajar; aí ele aparece ao lado do outro (como no Portal da
//   Yamato) e, de onde ele saiu, fica uma fenda aberta por 5s que leva ao mesmo lugar.
// - Não funciona com nenhum dos dois em combate, numa viagem que tem a volta dela (a psicose, a Repatriação), preso pelo
//   Ender Lock, petrificado ou fora de alcance (o Abyss Veil, o Fora do Rascunho). Se isso acontecer no meio, ou se um
//   deles morrer ou sair do jogo, a conexão se perde sem recarga.
// - Recarga: 5 min, só depois de um transporte que deu certo. Recusar ou deixar vencer não gasta nada.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class AbyssalInvitation {
    public static final int EXPIRE_TICKS = 30 * 20;
    public static final int CHANNEL_TICKS = 5 * 20;
    public static final int PORTAL_TICKS = 5 * 20;
    public static final int COOLDOWN_TICKS = 5 * 60 * 20;
    private static final String NAME = "Abyssal Invitation";
    // Fora do prefixo das skills (megusmp_origins_): responder a um convite não é usar uma habilidade
    private static final String ANSWER_COMMAND = "megusmp_convite";

    private static final class Invite {
        final UUID id = UUID.randomUUID();
        final UUID caster;
        final UUID target;
        // true: o convidado vem até o Abysswalker; false: o Abysswalker vai até ele
        final boolean call;
        boolean accepted;
        int ticks;

        Invite(UUID caster, UUID target, boolean call) {
            this.caster = caster;
            this.target = target;
            this.call = call;
        }

        boolean involves(ServerPlayer player) {
            return this.caster.equals(player.getUUID()) || this.target.equals(player.getUUID());
        }
    }

    // Abysswalker → o convite dele (só no servidor)
    private static final Map<UUID, Invite> INVITES = new HashMap<>();

    private AbyssalInvitation() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_abyssal_invitation")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    press(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
        event.getDispatcher().register(Commands.literal(ANSWER_COMMAND)
                .then(Commands.literal("aceitar").then(Commands.argument("convite", UuidArgument.uuid())
                        .executes(ctx -> answer(ctx.getSource().getPlayerOrException(), UuidArgument.getUuid(ctx, "convite"), true))))
                .then(Commands.literal("recusar").then(Commands.argument("convite", UuidArgument.uuid())
                        .executes(ctx -> answer(ctx.getSource().getPlayerOrException(), UuidArgument.getUuid(ctx, "convite"), false)))));
    }

    // ===== O convite =====

    private static void press(ServerPlayer player) {
        if (SkillClocks.freshPress(player, SkillClock.ABYSSAL_INVITATION) && canInvite(player)) {
            PacketDistributor.sendToPlayer(player, new AbyssalInvitationMenuPayload());
        }
    }

    // Ele pode mandar um convite agora? Se não, avisa por quê
    private static boolean canInvite(ServerPlayer player) {
        if (!VoidKeyCrafting.isEvolved(player)) {
            return false;
        }
        if (INVITES.containsKey(player.getUUID())) {
            notice(player, text("pending"));
            return false;
        }
        SkillClocks.clampStoredTime(player, AbysswalkerRegistry.ABYSSAL_INVITATION_USED, 0L);
        if (SkillClocks.refuseIfCooling(player, player.getData(AbysswalkerRegistry.ABYSSAL_INVITATION_USED), COOLDOWN_TICKS, NAME)) {
            return false;
        }
        String problem = problem(player);
        if (problem != null) {
            notice(player, text(problem));
            return false;
        }
        return true;
    }

    // Por que a conexão não pode passar por ele agora (a chave da mensagem para ele mesmo), ou null
    @Nullable
    private static String problem(ServerPlayer player) {
        if (InCombat.isInCombat(player)) {
            return "in_combat";
        }
        // sealed: a psicose, a Repatriação e o Ender Lock
        if (!player.isAlive() || player.isSpectator() || YamatoPortal.sealed(player) || ClockworkBody.isPetrified(player)
                || AbyssVeil.isActive(player) || OutOfDraft.isActive(player)) {
            return "cannot";
        }
        return null;
    }

    // O botão do menu (AbyssalInvitationPayload): confere tudo de novo e manda o pedido
    public static void send(ServerPlayer caster, UUID targetId, boolean call) {
        if (targetId.equals(caster.getUUID()) || !canInvite(caster)) {
            return;
        }
        ServerPlayer target = caster.server.getPlayerList().getPlayer(targetId);
        if (target == null) {
            notice(caster, text("gone"));
            return;
        }
        String problem = problem(target);
        if (problem != null) {
            notice(caster, text("target_" + problem, target.getDisplayName()));
            return;
        }
        Invite invite = new Invite(caster.getUUID(), targetId, call);
        INVITES.put(caster.getUUID(), invite);
        target.sendSystemMessage(text(call ? "request_call" : "request_go", caster.getDisplayName())
                .withStyle(ChatFormatting.LIGHT_PURPLE));
        target.sendSystemMessage(Component.literal("  ")
                .append(button("accept", ChatFormatting.GREEN, "aceitar", invite))
                .append("  ")
                .append(button("refuse", ChatFormatting.RED, "recusar", invite))
                .append("  ")
                .append(text("expires_in", EXPIRE_TICKS / 20).withStyle(ChatFormatting.GRAY)));
        sound(target.serverLevel(), target.position(), SoundEvents.AMETHYST_BLOCK_RESONATE, 1.0f, 0.6f);
        sound(target.serverLevel(), target.position(), SoundEvents.PORTAL_TRIGGER, 0.25f, 1.6f);
        caster.sendSystemMessage(text("sent", target.getDisplayName()).withStyle(ChatFormatting.LIGHT_PURPLE));
    }

    private static MutableComponent button(String key, ChatFormatting color, String answer, Invite invite) {
        return Component.literal("[").append(text(key)).append("]").withStyle(style -> style
                .withColor(color).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/" + ANSWER_COMMAND + " " + answer + " " + invite.id))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, text(key + "_hint"))));
    }

    private static int answer(ServerPlayer player, UUID inviteId, boolean accept) {
        Invite invite = null;
        for (Invite candidate : INVITES.values()) {
            if (candidate.id.equals(inviteId) && candidate.target.equals(player.getUUID()) && !candidate.accepted) {
                invite = candidate;
            }
        }
        if (invite == null) {
            player.sendSystemMessage(text("not_found").withStyle(ChatFormatting.GRAY));
            return 0;
        }
        ServerPlayer caster = player.server.getPlayerList().getPlayer(invite.caster);
        if (caster == null) {
            INVITES.remove(invite.caster);
            player.sendSystemMessage(text("not_found").withStyle(ChatFormatting.GRAY));
            return 0;
        }
        if (!accept) {
            INVITES.remove(invite.caster);
            player.sendSystemMessage(text("refused").withStyle(ChatFormatting.GRAY));
            caster.sendSystemMessage(text("refused_by", player.getDisplayName()).withStyle(ChatFormatting.GRAY));
            return 1;
        }
        // Um impedimento agora não perde o convite: ele ainda pode aceitar até vencer
        String own = problem(player);
        if (own != null) {
            player.sendSystemMessage(text(own).withStyle(ChatFormatting.GRAY));
            return 0;
        }
        String other = problem(caster);
        if (other != null || isConnecting(caster) || isConnecting(player)) {
            player.sendSystemMessage(text("target_" + (other == null ? "cannot" : other), caster.getDisplayName())
                    .withStyle(ChatFormatting.GRAY));
            return 0;
        }
        invite.accepted = true;
        invite.ticks = 0;
        caster.sendSystemMessage(text("accepted_by", player.getDisplayName()).withStyle(ChatFormatting.LIGHT_PURPLE));
        return 1;
    }

    // Já no meio de outra conexão
    private static boolean isConnecting(ServerPlayer player) {
        for (Invite invite : INVITES.values()) {
            if (invite.accepted && invite.involves(player)) {
                return true;
            }
        }
        return false;
    }

    private static MutableComponent text(String key, Object... args) {
        return Component.translatable("message.megusmp_origins.abyssal_invitation." + key, args);
    }

    private static void notice(ServerPlayer player, MutableComponent text) {
        player.displayClientMessage(text.withStyle(ChatFormatting.GRAY), true);
    }

    private static void sound(ServerLevel level, Vec3 pos, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, pos.x, pos.y, pos.z, sound, SoundSource.PLAYERS, volume, pitch);
    }

    // ===== A conexão =====

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (INVITES.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        for (Invite invite : List.copyOf(INVITES.values())) {
            ServerPlayer caster = server.getPlayerList().getPlayer(invite.caster);
            ServerPlayer target = server.getPlayerList().getPlayer(invite.target);
            if (caster == null || target == null) {
                INVITES.remove(invite.caster);
                ServerPlayer left = caster == null ? target : caster;
                if (left != null) {
                    left.sendSystemMessage(text("gone").withStyle(ChatFormatting.GRAY));
                }
                continue;
            }
            invite.ticks++;
            if (!invite.accepted) {
                if (invite.ticks >= EXPIRE_TICKS) {
                    INVITES.remove(invite.caster);
                    caster.sendSystemMessage(text("expired_for", target.getDisplayName()).withStyle(ChatFormatting.GRAY));
                    target.sendSystemMessage(text("expired", caster.getDisplayName()).withStyle(ChatFormatting.GRAY));
                }
                continue;
            }
            if (problem(caster) != null || problem(target) != null) {
                INVITES.remove(invite.caster);
                lost(caster);
                lost(target);
                continue;
            }
            ServerPlayer traveler = invite.call ? target : caster;
            ServerPlayer host = invite.call ? caster : target;
            if (invite.ticks >= CHANNEL_TICKS) {
                INVITES.remove(invite.caster);
                connect(caster, traveler, host);
            } else {
                channel(traveler, host, invite.ticks);
            }
        }
    }

    private static void lost(ServerPlayer player) {
        player.sendSystemMessage(text("lost").withStyle(ChatFormatting.GRAY));
        sound(player.serverLevel(), player.position(), SoundEvents.BEACON_DEACTIVATE, 0.6f, 1.2f);
    }

    // O vazio se junta em volta de quem vai; do outro lado, só um sinal de onde ele vai aparecer
    private static void channel(ServerPlayer traveler, ServerPlayer host, int ticks) {
        Riftwalk.spawnChannelParticles(traveler, ticks);
        host.serverLevel().sendParticles(ParticleTypes.REVERSE_PORTAL, host.getX(), host.getY() + 0.2, host.getZ(),
                1, 1.2, 0.1, 1.2, 0.02);
        if (ticks % 20 == 1) {
            int left = (CHANNEL_TICKS - ticks + 19) / 20;
            traveler.displayClientMessage(text("connecting_to", host.getDisplayName(), left).withStyle(ChatFormatting.LIGHT_PURPLE), true);
            host.displayClientMessage(text("connecting_from", traveler.getDisplayName(), left).withStyle(ChatFormatting.LIGHT_PURPLE), true);
            sound(traveler.serverLevel(), traveler.position(), SoundEvents.RESPAWN_ANCHOR_CHARGE, 0.7f, 1.0f - left * 0.1f);
        }
    }

    private static void connect(ServerPlayer caster, ServerPlayer traveler, ServerPlayer host) {
        ServerLevel from = traveler.serverLevel();
        Vec3 departure = traveler.position();
        float departureYaw = traveler.getYRot();
        Vec3 arrival = YamatoPortal.findNearPlayer(host);
        Vec3 look = host.position().subtract(arrival);
        float yaw = look.horizontalDistanceSqr() < 1.0E-4 ? departureYaw
                : (float) (Mth.atan2(look.z, look.x) * Mth.RAD_TO_DEG) - 90.0f;
        RiftPortalEntity.Exit exit = new RiftPortalEntity.Exit(host.serverLevel().dimension(), arrival, yaw);
        if (!cross(traveler, exit)) {
            lost(caster);
            lost(caster == traveler ? host : traveler);
            return;
        }
        RiftPortalEntity.openBehind(from, departure, departureYaw, caster, traveler, exit, PORTAL_TICKS);
        caster.setData(AbysswalkerRegistry.ABYSSAL_INVITATION_USED, caster.level().getGameTime());
    }

    // Leva alguém para o outro lado: quem viaja e quem passar pela fenda que ficou (RiftPortalEntity). false se não deu
    public static boolean cross(ServerPlayer player, RiftPortalEntity.Exit exit) {
        ServerLevel target = player.server.getLevel(exit.dimension());
        if (target == null || problem(player) != null) {
            return false;
        }
        player.unRide();
        TheHollow.travel(player, target, exit.pos(), exit.yaw(), 0.0f);
        return player.level() == target;
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            long used = player.getData(AbysswalkerRegistry.ABYSSAL_INVITATION_USED);
            SkillClocks.sync(player, SkillClock.ABYSSAL_INVITATION, VoidKeyCrafting.isEvolved(player), 0L, 0, 0L, 0,
                    used == 0L ? 0L : used + COOLDOWN_TICKS, COOLDOWN_TICKS);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        INVITES.clear();
    }
}
