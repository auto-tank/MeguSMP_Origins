package com.drigohhh.megusmporigins.abysswalker;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.compat.FtbTeamsCompat;
import com.drigohhh.megusmporigins.megalodon.Megalodon;
import com.drigohhh.megusmporigins.registry.abysswalker.AbysswalkerRegistry;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Sentar na cabeça dos outros (power abysswalker/carona, atributo head_perch; hoje só o Abysswalker): agachado, clique direito de mão vazia num jogador do mesmo time (FTB Teams,
// ver FtbTeamsCompat) e ele sobe na cabeça dele. Desce agachando (como de qualquer montaria).
// - Quem carrega não fere o Abysswalker montado: golpe, flecha, skill ou bicho dele. Os outros acertam normal.
// - Desce sozinho se sair do time de quem carrega ou se for sufocar (teto baixo: em cima de alguém ele passa de 2 blocos).
// - O vanilla só avisa os outros clientes de que alguém montou num jogador, não o próprio jogador de baixo; sem o aviso
//   ele veria o Abysswalker parado no ar. syncCarrier manda o pacote para ele.
// - O Shift de subir é o mesmo que desmonta: até soltar o Shift (no máximo GRACE_TICKS) ele não desce por ele. O
//   servidor não sabe direto quando o Shift foi solto: ao barrar a descida, o próprio vanilla (Player.rideTick) desliga
//   o Shift do jogador no servidor, e o cliente o liga de novo no pacote seguinte. Por isso a proteção acaba quando
//   passam RELEASE_TICKS sem nenhuma tentativa de descida (antes ela acabava no primeiro tick com o Shift desligado,
//   que era o desligado pelo vanilla, e o tick seguinte derrubava).
// Só no servidor.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class HeadPerch {
    private static final int GRACE_TICKS = 200;
    // Sem tentar descer por esse tempo = soltou o Shift (folga para o ping: os pacotes do cliente podem atrasar)
    private static final int RELEASE_TICKS = 10;
    private static final int TEAM_CHECK_INTERVAL = 20;

    // Quem acabou de subir e ainda segura o Shift: até que tick a descida pelo Shift fica segurada e o tick da última
    // descida barrada
    private static final class Grace {
        final int until;
        int lastBlocked;

        Grace(int until, int lastBlocked) {
            this.until = until;
            this.lastBlocked = lastBlocked;
        }
    }

    private static final Map<UUID, Grace> GRACE = new HashMap<>();
    // Os passageiros que cada jogador de baixo já sabe que tem
    private static final Map<UUID, List<Integer>> SENT = new HashMap<>();

    private HeadPerch() {}

    public static boolean canRideHeads(Player player) {
        return player.getAttributeValue(AbysswalkerRegistry.HEAD_PERCH) > 0.5;
    }

    @SubscribeEvent
    public static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer rider) || !(event.getTarget() instanceof ServerPlayer carrier)
                || event.getHand() != InteractionHand.MAIN_HAND || !rider.isShiftKeyDown()
                || !rider.getMainHandItem().isEmpty() || !canPerch(rider, carrier)) {
            return;
        }
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        if (rider.startRiding(carrier, true)) {
            holdShift(rider);
            syncCarrier(carrier);
        }
    }

    // Quem acabou de subir agachado (aqui ou nos lugares do Megalodon, SeaPassengers) não desce pelo mesmo Shift: a
    // descida pelo Shift fica segurada até ele soltar (no máximo GRACE_TICKS)
    public static void holdShift(ServerPlayer rider) {
        GRACE.put(rider.getUUID(), new Grace(rider.tickCount + GRACE_TICKS, rider.tickCount));
    }

    private static boolean canPerch(ServerPlayer rider, ServerPlayer carrier) {
        return rider != carrier && canRideHeads(rider)
                && !rider.isSpectator() && !carrier.isSpectator() && !carrier.isSleeping()
                && !rider.isPassenger() && carrier.getPassengers().isEmpty() && !Megalodon.isMegalodon(carrier)
                && FtbTeamsCompat.sameTeam(rider.getUUID(), carrier.getUUID());
    }

    public static boolean isPerched(Entity entity) {
        return entity instanceof ServerPlayer rider && rider.getVehicle() instanceof ServerPlayer
                && canRideHeads(rider);
    }

    // O Shift de subir não derruba; as outras descidas (morte, teleporte, sair do time) passam
    @SubscribeEvent
    public static void onMount(EntityMountEvent event) {
        if (!event.isDismounting() || !(event.getEntityMounting() instanceof ServerPlayer rider)) {
            return;
        }
        Entity vehicle = event.getEntityBeingMounted();
        Grace grace = GRACE.get(rider.getUUID());
        if (grace != null && vehicle != null && rider.tickCount <= grace.until && rider.isShiftKeyDown() && rider.isAlive()
                && vehicle.isAlive() && !vehicle.isRemoved()) {
            grace.lastBlocked = rider.tickCount;
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        UUID id = player.getUUID();
        Grace grace = GRACE.get(id);
        if (grace != null && (player.tickCount > grace.until || player.tickCount - grace.lastBlocked > RELEASE_TICKS
                || !player.isPassenger())) {
            GRACE.remove(id);
        }
        if (player.getVehicle() instanceof ServerPlayer carrier && player.tickCount % TEAM_CHECK_INTERVAL == 0
                && canRideHeads(player)
                && !FtbTeamsCompat.sameTeam(id, carrier.getUUID())) {
            GRACE.remove(id);
            player.stopRiding();
        }
        syncCarrier(player);
    }

    // Manda ao jogador de baixo a lista de passageiros dele quando ela muda (subiu, desceu)
    private static void syncCarrier(ServerPlayer carrier) {
        if (carrier.getPassengers().isEmpty() && !SENT.containsKey(carrier.getUUID())) {
            return;
        }
        List<Integer> now = carrier.getPassengers().stream().map(Entity::getId).toList();
        List<Integer> sent = SENT.get(carrier.getUUID());
        if (sent == null ? now.isEmpty() : sent.equals(now)) {
            return;
        }
        carrier.connection.send(new ClientboundSetPassengersPacket(carrier));
        if (now.isEmpty()) {
            SENT.remove(carrier.getUUID());
        } else {
            SENT.put(carrier.getUUID(), now);
        }
    }

    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!isPerched(event.getEntity())) {
            return;
        }
        ServerPlayer rider = (ServerPlayer) event.getEntity();
        Entity carrier = rider.getVehicle();
        DamageSource source = event.getSource();
        if (source.is(DamageTypes.IN_WALL)) {
            // Teto baixo: desce em vez de sufocar (o vanilla acha um lugar livre para ele)
            GRACE.remove(rider.getUUID());
            rider.stopRiding();
            event.setCanceled(true);
        } else if (carrier != null && isFrom(source, carrier)) {
            event.setCanceled(true);
        }
    }

    private static boolean isFrom(DamageSource source, Entity carrier) {
        Entity attacker = source.getEntity();
        return attacker == carrier || source.getDirectEntity() == carrier
                || (attacker instanceof OwnableEntity owned && carrier.getUUID().equals(owned.getOwnerUUID()));
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        GRACE.remove(event.getEntity().getUUID());
        SENT.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        SENT.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        SENT.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        GRACE.clear();
        SENT.clear();
    }
}
