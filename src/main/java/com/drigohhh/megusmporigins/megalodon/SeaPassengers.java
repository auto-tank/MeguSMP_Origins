package com.drigohhh.megusmporigins.megalodon;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.abysswalker.HeadPerch;
import com.drigohhh.megusmporigins.combat.InCombat;
import com.drigohhh.megusmporigins.compat.FtbTeamsCompat;
import com.drigohhh.megusmporigins.entity.megalodon.SeaSeatEntity;
import com.drigohhh.megusmporigins.registry.megalodon.MegalodonRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// Passageiros do Megalodon: até 3 jogadores sentam nele, um em cada ombro (como os papagaios) e um no alto da cabeça.
// - Subir: agachado, clique direito de mão vazia no Megalodon. A pessoa fica no lugar livre mais perto de onde mirou.
//   Qualquer jogador de até MAX_RIDER_HEIGHT blocos de altura sobe, menos quem está In Combat (o do mesmo time sobe
//   mesmo assim).
// - Descer: agachar (como de qualquer montaria; o Shift de subir não derruba, ver HeadPerch.holdShift). O Megalodon
//   agachando derruba todos de uma vez. Quem desce cai ao lado dele, no chão. Com os olhos debaixo d'água, desce sozinho.
// - O Megalodon não fere quem está sentado nele (golpe, flecha, skill ou bicho dele); os outros acertam normal.
// - Teto baixo: quem ia sufocar desce em vez de tomar o dano.
// Os lugares são entidades (SeaSeatEntity), porque a montaria do vanilla põe todos no mesmo ponto. Só no servidor.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class SeaPassengers {
    private static final double MAX_RIDER_HEIGHT = 2.0;

    // Megalodons que estavam agachados no último tick (para derrubar só ao apertar, não segurando)
    private static final Set<UUID> SNEAKING = new HashSet<>();

    private SeaPassengers() {}

    // ===== Subir =====

    @SubscribeEvent
    public static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer rider) || !(event.getTarget() instanceof ServerPlayer megalodon)
                || event.getHand() != InteractionHand.MAIN_HAND || !rider.isShiftKeyDown()
                || !rider.getMainHandItem().isEmpty() || !Megalodon.isMegalodon(megalodon) || rider == megalodon) {
            return;
        }
        // Clicar agachado no Megalodon nunca faz outra coisa (nem a Carona do Abysswalker direto nele)
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        if (rider.isSpectator() || megalodon.isSpectator() || megalodon.isSleeping() || rider.isPassenger()
                || rider.isVehicle()) {
            return;
        }
        if (rider.getBbHeight() > MAX_RIDER_HEIGHT) {
            deny(rider, "Você é grande demais para sentar no Megalodon");
            return;
        }
        if (InCombat.isInCombat(rider) && !FtbTeamsCompat.sameTeam(rider.getUUID(), megalodon.getUUID())) {
            deny(rider, "Em combate você não consegue subir no Megalodon");
            return;
        }
        Integer slot = nearestFreeSlot(megalodon, aimPoint(rider, megalodon));
        if (slot == null) {
            deny(rider, "Não há mais lugar no Megalodon");
            return;
        }
        SeaSeatEntity seat = SeaSeatEntity.create(MegalodonRegistry.SEA_SEAT.get(), megalodon, slot);
        if (rider.startRiding(seat, true)) {
            rider.fallDistance = 0.0f;
            HeadPerch.holdShift(rider);
        } else {
            seat.discard();
        }
    }

    // Onde a mira de quem sobe encontra o corpo do Megalodon (sem achar, o meio do corpo)
    private static Vec3 aimPoint(ServerPlayer rider, ServerPlayer megalodon) {
        Vec3 eye = rider.getEyePosition();
        Vec3 end = eye.add(rider.getViewVector(1.0f).scale(rider.entityInteractionRange() + megalodon.getBbWidth()));
        return megalodon.getBoundingBox().clip(eye, end).orElse(megalodon.getBoundingBox().getCenter());
    }

    @Nullable
    private static Integer nearestFreeSlot(ServerPlayer megalodon, Vec3 aim) {
        boolean[] taken = new boolean[SeaSeatEntity.SEATS];
        for (SeaSeatEntity seat : seatsOf(megalodon)) {
            taken[seat.slot()] = true;
        }
        Integer best = null;
        double bestDistance = Double.MAX_VALUE;
        for (int slot = 0; slot < SeaSeatEntity.SEATS; slot++) {
            if (taken[slot]) {
                continue;
            }
            double distance = SeaSeatEntity.point(megalodon, slot).distanceToSqr(aim);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = slot;
            }
        }
        return best;
    }

    private static List<SeaSeatEntity> seatsOf(ServerPlayer megalodon) {
        return megalodon.serverLevel().getEntitiesOfClass(SeaSeatEntity.class,
                megalodon.getBoundingBox().inflate(megalodon.getBbHeight()), seat -> seat.belongsTo(megalodon));
    }

    private static void deny(ServerPlayer rider, String message) {
        rider.displayClientMessage(Component.literal(message).withStyle(ChatFormatting.GRAY), true);
    }

    // ===== O Megalodon agachando derruba todos =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean sneaking = player.isShiftKeyDown() && Megalodon.isMegalodon(player);
        if (!sneaking) {
            SNEAKING.remove(player.getUUID());
            return;
        }
        if (SNEAKING.add(player.getUUID())) {
            for (SeaSeatEntity seat : seatsOf(player)) {
                seat.ejectPassengers();
                seat.discard();
            }
        }
    }

    // ===== Dano =====

    @Nullable
    private static Player carrierOf(Entity entity) {
        return entity.getVehicle() instanceof SeaSeatEntity seat ? seat.owner() : null;
    }

    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        Entity rider = event.getEntity();
        if (!(rider.getVehicle() instanceof SeaSeatEntity)) {
            return;
        }
        DamageSource source = event.getSource();
        if (source.is(DamageTypes.IN_WALL)) {
            // Teto baixo: desce em vez de sufocar
            rider.stopRiding();
            event.setCanceled(true);
            return;
        }
        Player megalodon = carrierOf(rider);
        if (megalodon != null && isFrom(source, megalodon)) {
            event.setCanceled(true);
        }
    }

    private static boolean isFrom(DamageSource source, Entity megalodon) {
        Entity attacker = source.getEntity();
        return attacker == megalodon || source.getDirectEntity() == megalodon
                || (attacker instanceof OwnableEntity owned && megalodon.getUUID().equals(owned.getOwnerUUID()));
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        SNEAKING.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        SNEAKING.clear();
    }
}
