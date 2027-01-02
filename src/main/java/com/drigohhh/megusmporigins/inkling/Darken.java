package com.drigohhh.megusmporigins.inkling;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.darkslayer.YamatoPortal;
import com.drigohhh.megusmporigins.network.InkMenuPayload;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.registry.inkling.InklingRegistry;
import com.drigohhh.megusmporigins.skillclock.KeyPress;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Escurecer (a tecla 1 dos Inklings; /megusmp_origins_ink_darken). A tecla decide pelo tempo segurada (o pacote
// SkillKeyPayload chega antes da ativação):
// - Um toque: cria uma área de tinta nos pés dele (InkZone), até InkZones.MAX_PER_PLAYER. Se uma área dele estiver queimando
//   e ele estiver nela (ou perto), o toque cobre as chamas em vez disso: o fogo se apaga e a lava vira tinta endurecida
//   (HardInkBlock) enquanto a área existir, por COVER_COST de vida.
// - Segurar: o menu das cinco opções (InkMenuPayload → client/InkWheelScreen) da área em que ele está ou, fora delas, da
//   mais próxima. A escolha volta pelo InkChoicePayload (choose) e é conferida de novo aqui.
// Com água no corpo, nada disso sai. Recolher as áreas é sempre pelo menu.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Darken {
    private static final int HOLD_TICKS = 7;
    private static final double BETWEEN = 20.0;
    private static final int GROUND_BELOW = 5;
    private static final float COVER_COST = 4.0f;
    private static final int COVER_REACH = 10;
    private static final int COVER_MAX = 160;
    private static final double HARD_INK_MARGIN = 6.0;
    private static final int HARD_INK_HEIGHT = 40;

    // As opções do menu, na ordem dele
    public enum Option { CLOSE, TSUNAMI, SOLDIERS, TRAVEL, DISCARD }

    // Por que uma opção não pode agora (a chave do texto no menu); NONE = pode
    public enum Refusal {
        NONE, COOLDOWN, NOT_ON_INK, FAR, SMALL, LOW_HEALTH, BUSY, ONE_ZONE, SEALED;

        public static Refusal byIndex(int index) {
            return values()[Math.floorMod(index, values().length)];
        }
    }

    private static final KeyPress PRESS = new KeyPress();
    // Quem está com a tecla apertada, e desde quando
    private static final Map<UUID, Long> PENDING = PlayerMemory.untilLogout();

    private Darken() {}

    // ===== A tecla =====

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_ink_darken")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    press(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void press(ServerPlayer player) {
        if (!PRESS.isFresh(player) || PENDING.containsKey(player.getUUID()) || !Inkling.canUse(player)) {
            return;
        }
        // Já soltou antes de a ativação chegar: um toque
        if (!SkillKeyPayload.isHeld(player)) {
            tap(player);
        } else {
            PENDING.put(player.getUUID(), player.level().getGameTime());
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (UUID id : List.copyOf(PENDING.keySet())) {
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(id);
            long start = PENDING.get(id);
            if (player == null || !player.isAlive() || !Inkling.isInkling(player)) {
                PENDING.remove(id);
            } else if (!SkillKeyPayload.isHeld(player)) {
                PENDING.remove(id);
                tap(player);
            } else if (player.level().getGameTime() - start >= HOLD_TICKS) {
                PENDING.remove(id);
                openMenu(player);
            }
        }
    }

    // ===== Um toque =====

    private static void tap(ServerPlayer player) {
        List<InkZone> zones = InkZones.of(player);
        for (InkZone zone : zones) {
            if (zone.isBurning() && zone.dimension == player.level().dimension()
                    && (zone.covers(player) || zone.distanceSqr(player.position()) <= Math.pow(zone.radius + 4.0, 2))) {
                cover(player, zone);
                return;
            }
        }
        if (InkZones.under(player) != null) {
            Inkling.notice(player, "already_here");
            return;
        }
        if (zones.size() >= InkZones.MAX_PER_PLAYER) {
            Inkling.notice(player, "two_zones");
            return;
        }
        for (InkZone zone : zones) {
            if (zone.dimension == player.level().dimension()
                    && zone.distanceSqr(player.position()) < BETWEEN * BETWEEN) {
                Inkling.notice(player, "too_close");
                return;
            }
        }
        BlockPos floor = floorBelow(player);
        if (floor == null) {
            Inkling.notice(player, "no_ground");
            return;
        }
        InkZones.create(player, floor);
        ServerLevel level = player.serverLevel();
        level.sendParticles(ParticleTypes.SQUID_INK, player.getX(), player.getY() + 0.3, player.getZ(), 50, 0.6, 0.2, 0.6, 0.12);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SQUID_SQUIRT, SoundSource.PLAYERS, 1.8f, 0.5f);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SLIME_BLOCK_PLACE, SoundSource.PLAYERS, 1.5f, 0.4f);
        Inkling.notice(player, "spread");
    }

    @Nullable
    private static BlockPos floorBelow(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        BlockPos.MutableBlockPos pos = player.blockPosition().mutable();
        for (int i = 0; i <= GROUND_BELOW; i++) {
            BlockState state = level.getBlockState(pos);
            if (InkGround.isFloor(level, pos, state)) {
                return pos.immutable();
            }
            if (!state.getFluidState().isEmpty()) {
                return null;
            }
            pos.move(Direction.DOWN);
        }
        return null;
    }

    // ===== Cobrir o fogo e a lava =====

    private static void cover(ServerPlayer player, InkZone zone) {
        boolean free = player.getAbilities().invulnerable;
        if (!free && player.getHealth() <= COVER_COST) {
            Inkling.notice(player, "cover_no_blood");
            return;
        }
        ServerLevel level = player.serverLevel();
        // Das chamas que estão queimando a área para as que estão ligadas a elas, as mais perto da tinta primeiro
        ArrayDeque<BlockPos> queue = new ArrayDeque<>(zone.heatSources());
        Set<BlockPos> seen = new HashSet<>(queue);
        List<BlockPos> covered = new ArrayList<>();
        double reach = Math.pow(zone.radius + HARD_INK_MARGIN - 1.0, 2);
        int starts = queue.size();
        int popped = 0;
        while (!queue.isEmpty() && covered.size() < COVER_MAX) {
            BlockPos pos = queue.poll();
            popped++;
            if (!level.isLoaded(pos) || !InkGround.isHeat(level.getBlockState(pos))) {
                continue;
            }
            covered.add(pos);
            for (Direction side : Direction.values()) {
                BlockPos next = pos.relative(side);
                // Só a superfície: a lava funda não encosta na tinta
                if (side != Direction.DOWN && zone.distanceSqr(Vec3.atCenterOf(next)) <= reach && near(next, zone, popped, starts)
                        && seen.add(next)) {
                    queue.add(next);
                }
            }
        }
        for (BlockPos pos : covered) {
            BlockState state = level.getBlockState(pos);
            // A lava que só está correndo seca; a fonte endurece (e volta quando a área acabar)
            level.setBlock(pos, state.is(Blocks.LAVA) && state.getFluidState().isSource()
                    ? InklingRegistry.HARD_INK.get().defaultBlockState() : Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            if (level.random.nextInt(3) == 0) {
                level.sendParticles(ParticleTypes.LARGE_SMOKE, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 1, 0.3, 0.1, 0.3, 0.01);
                level.sendParticles(ParticleTypes.SQUID_INK, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 3, 0.4, 0.1, 0.4, 0.02);
            }
        }
        zone.cool();
        if (!free) {
            player.setHealth(player.getHealth() - COVER_COST);
        }
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 1.2f, 0.7f);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SQUID_SQUIRT, SoundSource.PLAYERS, 1.2f, 0.6f);
        Inkling.notice(player, "covered");
    }

    private static boolean near(BlockPos pos, InkZone zone, int popped, int starts) {
        return popped <= starts + COVER_MAX && Math.abs(pos.getY() - zone.center.getY()) <= HARD_INK_HEIGHT - 4
                && zone.nearColumn(pos, COVER_REACH);
    }

    // A tinta endurecida fica enquanto alguma área estiver em volta dela
    public static boolean holdsHardInk(ServerLevel level, BlockPos pos) {
        for (InkZone zone : InkZones.get(level.getServer()).all()) {
            if (zone.dimension == level.dimension() && Math.abs(pos.getY() - zone.center.getY()) <= HARD_INK_HEIGHT
                    && zone.distanceSqr(Vec3.atCenterOf(pos)) <= Math.pow(InkZone.MAX_RADIUS + HARD_INK_MARGIN, 2)) {
                return true;
            }
        }
        return false;
    }

    // ===== O menu =====

    private static void openMenu(ServerPlayer player) {
        InkMenuPayload menu = menu(player);
        if (menu == null) {
            Inkling.notice(player, "no_zone");
            return;
        }
        PacketDistributor.sendToPlayer(player, menu);
        player.playNotifySound(SoundEvents.SLIME_SQUISH_SMALL, SoundSource.PLAYERS, 0.9f, 0.5f);
    }

    // null = ele não tem nenhuma área
    @Nullable
    static InkMenuPayload menu(ServerPlayer player) {
        InkZone under = InkZones.under(player);
        // Primeiro a que ele pisa, depois a mais perto, e por último as de outra dimensão
        List<InkZone> zones = new ArrayList<>(InkZones.of(player));
        zones.sort(Comparator.comparingDouble(zone -> zone == under ? -1.0 : zone.dimension != player.level().dimension()
                ? Double.MAX_VALUE : zone.distanceSqr(player.position())));
        if (zones.isEmpty()) {
            return null;
        }
        List<InkMenuPayload.Zone> shown = new ArrayList<>();
        for (InkZone zone : zones) {
            List<Byte> refusals = new ArrayList<>();
            for (Option option : Option.values()) {
                refusals.add((byte) refusal(player, zone, option).ordinal());
            }
            boolean here = zone.dimension == player.level().dimension();
            shown.add(new InkMenuPayload.Zone(zone.id, InkZones.dimensionName(zone.dimension).getString(),
                    zone == under ? 0 : here ? (int) Math.sqrt(zone.distanceSqr(player.position())) : -1, zone.percent(),
                    zone.shell != null, (byte) zone.mode.ordinal(), refusals));
        }
        return new InkMenuPayload(shown, (int) InkWalls.COOLDOWN.remaining(player), (int) InkTide.remaining(player));
    }

    private static Refusal refusal(ServerPlayer player, InkZone zone, Option option) {
        boolean here = zone.dimension == player.level().dimension();
        boolean eaten = zone.isBeingEaten();
        return switch (option) {
            case CLOSE -> zone.shell != null ? Refusal.NONE
                    : !here || zone.distanceSqr(player.position()) > Math.pow(zone.radius + 24.0, 2) ? Refusal.FAR
                    : InkWalls.COOLDOWN.remaining(player) > 0 ? Refusal.COOLDOWN
                    : zone.radius < InkWalls.MIN_RADIUS ? Refusal.SMALL
                    : player.getHealth() <= InkWalls.LOW_HEALTH + 1.0f ? Refusal.LOW_HEALTH : Refusal.NONE;
            case TSUNAMI -> InkTide.remaining(player) > 0 ? Refusal.COOLDOWN
                    : InkZones.under(player) == null ? Refusal.NOT_ON_INK : eaten ? Refusal.BUSY : Refusal.NONE;
            case SOLDIERS -> zone.mode == InkZone.Mode.SOLDIERS ? Refusal.NONE : !here ? Refusal.FAR
                    : eaten ? Refusal.BUSY : Refusal.NONE;
            case TRAVEL -> zone.mode == InkZone.Mode.TRAVEL ? Refusal.NONE
                    : InkZones.of(player).size() < 2 ? Refusal.ONE_ZONE
                    : zone.mode == InkZone.Mode.DISCARD || other(player, zone).isBeingEaten() ? Refusal.BUSY
                    : InkZones.under(player) != zone ? Refusal.NOT_ON_INK
                    : YamatoPortal.sealed(player) ? Refusal.SEALED : Refusal.NONE;
            case DISCARD -> zone.mode == InkZone.Mode.TRAVEL ? Refusal.BUSY : Refusal.NONE;
        };
    }

    private static InkZone other(ServerPlayer player, InkZone zone) {
        return InkZones.of(player).stream().filter(known -> known != zone).findFirst().orElse(zone);
    }

    // O que ele clicou no menu (InkChoicePayload)
    public static void choose(ServerPlayer player, int zoneId, int choice) {
        InkZone zone = InkZones.byId(player, zoneId);
        if (zone == null || choice < 0 || choice >= Option.values().length || !Inkling.canUse(player)) {
            return;
        }
        Option option = Option.values()[choice];
        Refusal refusal = refusal(player, zone, option);
        if (refusal != Refusal.NONE) {
            Inkling.notice(player, "refusal." + refusal.name().toLowerCase(Locale.ROOT));
            return;
        }
        ServerLevel level = player.server.getLevel(zone.dimension);
        if (level == null) {
            return;
        }
        switch (option) {
            case CLOSE -> {
                if (zone.shell != null) {
                    InkWalls.open(level, zone);
                    Inkling.notice(player, "opened");
                } else {
                    InkWalls.close(level, zone, player);
                    Inkling.notice(player, "closed");
                }
            }
            case TSUNAMI -> {
                // Uma opção por vez (só a zona fechada vai junto): os soldados viram a onda
                for (InkZone own : InkZones.of(player)) {
                    if (own.mode == InkZone.Mode.SOLDIERS) {
                        InkZones.stopMode(own);
                    }
                }
                InkTide.cast(player);
            }
            case SOLDIERS -> {
                if (zone.mode == InkZone.Mode.SOLDIERS) {
                    InkZones.stopMode(zone);
                    Inkling.notice(player, "soldiers_end");
                } else {
                    zone.mode = InkZone.Mode.SOLDIERS;
                    zone.modeTicks = 0;
                    Inkling.notice(player, "soldiers_start");
                }
            }
            case TRAVEL -> {
                if (zone.mode == InkZone.Mode.TRAVEL) {
                    InkTravel.cancel(player, zone, "travel_stop");
                } else {
                    InkZone to = other(player, zone);
                    InkZones.stopMode(zone);
                    InkTravel.travel(player, zone, to);
                }
            }
            case DISCARD -> {
                if (zone.mode == InkZone.Mode.DISCARD) {
                    zone.stopMode();
                    Inkling.notice(player, "discard_stop");
                } else {
                    InkZones.stopMode(zone);
                    InkTravel.discard(player, zone);
                }
            }
        }
    }
}
