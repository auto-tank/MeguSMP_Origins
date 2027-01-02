package com.drigohhh.megusmporigins.inkling;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.block.inkling.InkWallBlock;
import com.drigohhh.megusmporigins.block.inkling.InkWallCoverBlockEntity;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.registry.inkling.InklingRegistry;
import com.drigohhh.megusmporigins.skillclock.Cooldowns;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

// Fechar Zona (a 1ª opção do menu, ligada e desligada por ele): uma redoma de blocos de tinta (InkWallBlock) sobe em volta da
// área e prende quem está dentro. É a única opção que funciona junto com as outras.
// - Os blocos só entram no ar, na água e em plantas (que voltam depois), e um túnel cavado por baixo também se fecha. Nada
//   do que já existia é quebrado. O Inkling, os aliados dele e a tinta viva passam pela parede; os outros, não.
// - A parede só quebra a socos, e só por dentro: cada ponto aguenta WALL_HEALTH de dano (o de um golpe normal da mão ou da
//   arma) e, quando cede, abre um buraco de HOLE_RADIUS blocos em volta, que não se fecha mais.
// - Fechada, ela bebe a vida do Inkling: meio coração a cada DRAIN_TICKS, ou no dobro da velocidade com outra opção ligada.
//   Com LOW_HEALTH de vida ela se abre sozinha, e também se ele se afastar demais.
// - Cada bloco confere sozinho, de tempos em tempos, se a zona dele ainda existe (InkWallBlock.tick): se o servidor cair
//   com ela fechada, ou um chunk descarregar, nada fica para trás.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class InkWalls {
    public static final int COOLDOWN_TICKS = 30 * 20;
    static final double MIN_RADIUS = 8.0;
    static final float LOW_HEALTH = 4.0f;
    private static final float DRAIN = 1.0f;
    private static final int DRAIN_TICKS = 40;
    private static final double LEASH = 80.0;
    // A redoma: um cilindro com as quinas arredondadas
    private static final double UP = 17.0;
    private static final double DOWN = 14.0;
    private static final int RISE_PER_TICK = 260;
    private static final int COLLAPSE_PER_TICK = 420;
    private static final int REPAIR_TICKS = 40;
    public static final float WALL_HEALTH = 40.0f;
    private static final double HOLE_RADIUS = 4.0;
    // Socos perto um do outro contam para o mesmo ponto
    private static final double CRACK_REACH = 3.5;
    private static final int CRACK_MEMORY_TICKS = 20 * 20;
    // Sem avisar os vizinhos: nenhuma planta cai, nenhum circuito muda
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    static final Cooldowns COOLDOWN = new Cooldowns();

    private static final class Crack {
        final BlockPos pos;
        float damage;
        long lastHit;

        Crack(BlockPos pos) {
            this.pos = pos;
        }
    }

    // Uma zona fechada
    static final class Shell {
        final InkZone zone;
        final double radius;
        // De baixo para cima
        final long[] blocks;
        int raised;
        int repaired;
        final List<Crack> cracks = new ArrayList<>();
        final List<BlockPos> holes = new ArrayList<>();

        Shell(InkZone zone, double radius, long[] blocks) {
            this.zone = zone;
            this.radius = radius;
            this.blocks = blocks;
        }

        boolean isHole(BlockPos pos) {
            for (BlockPos hole : this.holes) {
                if (hole.distSqr(pos) <= HOLE_RADIUS * HOLE_RADIUS) {
                    return true;
                }
            }
            return false;
        }
    }

    // Uma redoma se desfazendo, de cima para baixo
    private static final class Collapse {
        final ResourceKey<Level> dimension;
        final long[] blocks;
        int left;

        Collapse(ResourceKey<Level> dimension, long[] blocks) {
            this.dimension = dimension;
            this.blocks = blocks;
            this.left = blocks.length;
        }
    }

    // Só no servidor
    private static final List<Shell> CLOSED = new ArrayList<>();
    private static final List<Collapse> COLLAPSING = new ArrayList<>();

    // Só no cliente: as zonas fechadas que ele conhece (client/InkZoneView) e se ele passa pelas paredes delas
    public record View(BlockPos center, double radius, boolean friendly) {}

    private static final Map<Integer, View> CLIENT = new HashMap<>();

    private InkWalls() {}

    // ===== A forma =====

    // Abaixo de 1 = dentro
    private static double shape(BlockPos center, double radius, double x, double y, double z) {
        double dx = x - center.getX();
        double dz = z - center.getZ();
        double dy = y - center.getY();
        double side = (dx * dx + dz * dz) / (radius * radius);
        double height = dy / (dy >= 0 ? UP : DOWN);
        return side * side + height * height * height * height;
    }

    private static boolean isInside(BlockPos center, double radius, BlockPos pos) {
        return shape(center, radius, pos.getX(), pos.getY(), pos.getZ()) <= 1.0;
    }

    // A casca: dentro, com um vizinho fora
    private static boolean isShell(BlockPos center, double radius, int x, int y, int z) {
        if (shape(center, radius, x, y, z) > 1.0) {
            return false;
        }
        for (Direction side : Direction.values()) {
            if (shape(center, radius, x + side.getStepX(), y + side.getStepY(), z + side.getStepZ()) > 1.0) {
                return true;
            }
        }
        return false;
    }

    // A coluna fica do lado de dentro da parede?
    static boolean isBehind(Shell shell, int x, int z) {
        BlockPos center = shell.zone.center;
        return shape(center, shell.radius, x, center.getY(), z) <= 1.0 && !isShell(center, shell.radius, x, center.getY(), z);
    }

    private static boolean isInside(Shell shell, Entity entity) {
        return shape(shell.zone.center, shell.radius, entity.getX() - 0.5, entity.getY(), entity.getZ() - 0.5) < 1.0;
    }

    @Nullable
    private static Shell shellAt(Level level, BlockPos pos) {
        for (Shell shell : CLOSED) {
            if (shell.zone.dimension == level.dimension()
                    && isShell(shell.zone.center, shell.radius, pos.getX(), pos.getY(), pos.getZ())) {
                return shell;
            }
        }
        return null;
    }

    // ===== Quem passa =====

    // A parede em pos é sólida para esta entidade? Nos dois lados
    public static boolean isSolidFor(Entity entity, BlockPos pos) {
        Entity subject = entity instanceof Projectile projectile && projectile.getOwner() != null ? projectile.getOwner() : entity;
        if (subject.getControllingPassenger() instanceof Player rider) {
            subject = rider;
        }
        if (entity.level().isClientSide) {
            // O cliente só move a si mesmo (e quem ele controla)
            if (!(subject instanceof Player player) || !player.isLocalPlayer()) {
                return true;
            }
            for (View view : CLIENT.values()) {
                if (isShell(view.center, view.radius, pos.getX(), pos.getY(), pos.getZ())) {
                    return !view.friendly;
                }
            }
            return false;
        }
        Shell shell = shellAt(entity.level(), pos);
        if (shell == null) {
            // Uma sobra, prestes a sumir
            return false;
        }
        if (subject instanceof InkCreature creature) {
            return !shell.zone.owner.equals(creature.getOwnerUUID());
        }
        return !(subject instanceof Player) || !shell.zone.friends.contains(subject.getUUID());
    }

    public static void setClientView(int zone, @Nullable View view) {
        if (view == null) {
            CLIENT.remove(zone);
        } else {
            CLIENT.put(zone, view);
        }
    }

    public static void forgetClientViews() {
        CLIENT.clear();
    }

    // ===== Fechar e abrir =====

    static void close(ServerLevel level, InkZone zone, ServerPlayer owner) {
        double radius = zone.radius + 1.5;
        BlockPos center = zone.center;
        LongArrayList blocks = new LongArrayList();
        int reach = Mth.ceil(radius);
        int bottom = Math.max(level.getMinBuildHeight(), center.getY() - (int) DOWN);
        int top = Math.min(level.getMaxBuildHeight() - 1, center.getY() + (int) UP);
        for (int y = bottom; y <= top; y++) {
            for (int x = -reach; x <= reach; x++) {
                for (int z = -reach; z <= reach; z++) {
                    if (isShell(center, radius, center.getX() + x, y, center.getZ() + z)) {
                        blocks.add(BlockPos.asLong(center.getX() + x, y, center.getZ() + z));
                    }
                }
            }
        }
        zone.shell = new Shell(zone, radius, blocks.toLongArray());
        zone.settled = false;
        CLOSED.add(zone.shell);
        // Quem está bem na beirada é puxado para dentro
        AABB area = new AABB(center).inflate(radius + 1, UP, radius + 1);
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, area,
                living -> isInside(zone.shell, living) && MediadorAllies.isHarmableFoe(owner, living))) {
            Vec3 in = Vec3.atBottomCenterOf(center).subtract(entity.position()).multiply(1.0, 0.0, 1.0);
            if (in.length() > radius - 3.5) {
                Vec3 pull = in.normalize().scale(0.9);
                entity.setDeltaMovement(pull.x, 0.25, pull.z);
                entity.hurtMarked = true;
            }
        }
        level.playSound(null, center, SoundEvents.SLIME_BLOCK_PLACE, SoundSource.PLAYERS, 4.0f, 0.4f);
        level.playSound(null, center, SoundEvents.WARDEN_DIG, SoundSource.PLAYERS, 2.0f, 0.7f);
    }

    // Aberta por ele, por falta de vida ou porque a área acabou
    static void open(ServerLevel level, InkZone zone) {
        Shell shell = zone.shell;
        if (shell == null) {
            return;
        }
        zone.shell = null;
        CLOSED.remove(shell);
        COLLAPSING.add(new Collapse(zone.dimension, shell.blocks));
        COOLDOWN.start(zone.owner, level.getGameTime(), COOLDOWN_TICKS);
        level.playSound(null, zone.center, SoundEvents.SLIME_BLOCK_BREAK, SoundSource.PLAYERS, 4.0f, 0.5f);
    }

    static void tick(ServerLevel level, InkZone zone, ServerPlayer owner, long now) {
        Shell shell = zone.shell;
        if (shell == null) {
            return;
        }
        if (zone.distanceSqr(owner.position()) > LEASH * LEASH) {
            open(level, zone);
            Inkling.notice(owner, "zone_far");
            return;
        }
        if (shell.raised < shell.blocks.length) {
            int until = Math.min(shell.blocks.length, shell.raised + RISE_PER_TICK);
            for (; shell.raised < until; shell.raised++) {
                place(level, BlockPos.of(shell.blocks[shell.raised]));
            }
        } else if (shell.blocks.length > 0) {
            // O que foi cavado (ou por onde a água voltou) se fecha
            for (int i = shell.blocks.length / REPAIR_TICKS + 1; i > 0; i--) {
                shell.repaired = (shell.repaired + 1) % shell.blocks.length;
                BlockPos pos = BlockPos.of(shell.blocks[shell.repaired]);
                if (!shell.isHole(pos)) {
                    place(level, pos);
                }
            }
        }
        shell.cracks.removeIf(crack -> {
            boolean healed = now - crack.lastHit > CRACK_MEMORY_TICKS;
            if (healed) {
                level.destroyBlockProgress(crackId(crack.pos), crack.pos, -1);
            }
            return healed;
        });
        if (now % (zone.mode == InkZone.Mode.NONE ? DRAIN_TICKS : DRAIN_TICKS / 2) == 0 && !owner.getAbilities().invulnerable) {
            if (owner.getHealth() - DRAIN < LOW_HEALTH) {
                open(level, zone);
                Inkling.notice(owner, "zone_no_blood");
                return;
            }
            // Não é um golpe: não cancela a canalização nem passa pela armadura
            owner.setHealth(owner.getHealth() - DRAIN);
            level.sendParticles(ParticleTypes.SQUID_INK, owner.getX(), owner.getY(0.6), owner.getZ(), 5, 0.2, 0.3, 0.2, 0.02);
            owner.playNotifySound(SoundEvents.SLIME_SQUISH_SMALL, SoundSource.PLAYERS, 0.6f, 0.6f);
        }
    }

    // ===== Os blocos =====

    private static void place(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof InkWallBlock) {
            return;
        }
        if (state.isAir() || state.is(Blocks.WATER)) {
            level.setBlock(pos, InklingRegistry.INK_WALL.get().defaultBlockState()
                    .setValue(InkWallBlock.WATERLOGGED, state.getFluidState().isSourceOfType(Fluids.WATER)), QUIET);
        } else if (isPlant(level, pos, state)) {
            FluidState fluid = state.getFluidState();
            level.setBlock(pos, InklingRegistry.INK_WALL_COVER.get().defaultBlockState()
                    .setValue(InkWallBlock.WATERLOGGED, fluid.isSourceOfType(Fluids.WATER)), QUIET);
            if (level.getBlockEntity(pos) instanceof InkWallCoverBlockEntity cover) {
                cover.remember(state);
            }
        }
    }

    // Plantas, neve fina e o resto que não segura ninguém
    private static boolean isPlant(ServerLevel level, BlockPos pos, BlockState state) {
        return !state.hasBlockEntity() && !InkGround.isHeat(state)
                && (state.canBeReplaced() || state.getBlock() instanceof BushBlock || state.is(Blocks.KELP)
                || state.is(Blocks.KELP_PLANT)) && state.getCollisionShape(level, pos).isEmpty();
    }

    // Devolve o que estava ali antes da parede
    public static void restore(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof InkWallBlock)) {
            return;
        }
        BlockState before = level.getBlockEntity(pos) instanceof InkWallCoverBlockEntity cover ? cover.remembered()
                : state.getValue(InkWallBlock.WATERLOGGED) ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
        level.setBlock(pos, before, QUIET);
        // A água em volta volta a correr
        for (Direction side : Direction.values()) {
            BlockPos next = pos.relative(side);
            FluidState fluid = level.getFluidState(next);
            if (!fluid.isEmpty()) {
                level.scheduleTick(next, fluid.getType(), fluid.getType().getTickDelay(level));
            }
        }
    }

    // A zona deste bloco ainda está fechada (InkWallBlock.tick)
    public static boolean holds(ServerLevel level, BlockPos pos) {
        Shell shell = shellAt(level, pos);
        return shell != null && !shell.isHole(pos);
    }

    static void tickCollapsing(MinecraftServer server) {
        for (Iterator<Collapse> it = COLLAPSING.iterator(); it.hasNext(); ) {
            Collapse collapse = it.next();
            ServerLevel level = server.getLevel(collapse.dimension);
            if (level == null || collapse.left <= 0) {
                it.remove();
                continue;
            }
            int until = Math.max(0, collapse.left - COLLAPSE_PER_TICK);
            while (collapse.left > until) {
                BlockPos pos = BlockPos.of(collapse.blocks[--collapse.left]);
                // Fechada de novo no mesmo lugar: fica
                if (level.isLoaded(pos) && level.getBlockState(pos).getBlock() instanceof InkWallBlock && !holds(level, pos)) {
                    restore(level, pos);
                    if (level.random.nextInt(24) == 0) {
                        level.sendParticles(ParticleTypes.SQUID_INK, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                                2, 0.3, 0.3, 0.3, 0.01);
                    }
                }
            }
        }
    }

    // ===== Os socos =====

    // HIGH: a parede não é um bloco para se quebrar, nem no criativo
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onPunch(PlayerInteractEvent.LeftClickBlock event) {
        if (!(event.getLevel().getBlockState(event.getPos()).getBlock() instanceof InkWallBlock)) {
            return;
        }
        event.setCanceled(true);
        if (!(event.getEntity() instanceof ServerPlayer player)
                || event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START || player.isSpectator()) {
            return;
        }
        Shell shell = shellAt(player.level(), event.getPos());
        if (shell == null || shell.zone.friends.contains(player.getUUID())) {
            return;
        }
        if (!isInside(shell, player)) {
            player.displayClientMessage(Component.translatable("message.megusmp_origins.inkling.wall_outside")
                    .withStyle(ChatFormatting.DARK_GRAY), true);
            return;
        }
        // O dano de um golpe de verdade, com a força do golpe (o braço descansado)
        float strength = player.getAttackStrengthScale(0.5f);
        float damage = Math.max(1.0f, (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE))
                * (0.2f + strength * strength * 0.8f);
        punch(player.serverLevel(), shell, event.getPos().immutable(), player.isCreative() ? WALL_HEALTH : damage, player);
    }

    private static void punch(ServerLevel level, Shell shell, BlockPos pos, float damage, ServerPlayer player) {
        Crack crack = shell.cracks.stream().filter(known -> known.pos.distSqr(pos) <= CRACK_REACH * CRACK_REACH)
                .min(Comparator.comparingDouble(known -> known.pos.distSqr(pos))).orElse(null);
        if (crack == null) {
            crack = new Crack(pos);
            shell.cracks.add(crack);
        }
        crack.damage += damage;
        crack.lastHit = level.getServer().overworld().getGameTime();
        Vec3 at = Vec3.atCenterOf(pos);
        level.sendParticles(ParticleTypes.SQUID_INK, at.x, at.y, at.z, 6, 0.3, 0.3, 0.3, 0.04);
        if (crack.damage < WALL_HEALTH) {
            level.playSound(null, pos, SoundEvents.SLIME_BLOCK_HIT, SoundSource.BLOCKS, 1.4f,
                    0.6f + 0.6f * crack.damage / WALL_HEALTH);
            level.destroyBlockProgress(crackId(crack.pos), crack.pos, Math.min(9, (int) (crack.damage / WALL_HEALTH * 10.0f)));
            player.displayClientMessage(Component.translatable("message.megusmp_origins.inkling.wall_health",
                    Math.max(1, Math.round((1.0f - crack.damage / WALL_HEALTH) * 100.0f))).withStyle(ChatFormatting.LIGHT_PURPLE), true);
            return;
        }
        shell.cracks.remove(crack);
        level.destroyBlockProgress(crackId(crack.pos), crack.pos, -1);
        shell.holes.add(crack.pos);
        int reach = Mth.ceil(HOLE_RADIUS);
        for (BlockPos near : BlockPos.betweenClosed(crack.pos.offset(-reach, -reach, -reach), crack.pos.offset(reach, reach, reach))) {
            if (near.distSqr(crack.pos) <= HOLE_RADIUS * HOLE_RADIUS) {
                restore(level, near);
            }
        }
        level.sendParticles(ParticleTypes.SQUID_INK, at.x, at.y, at.z, 120, 1.8, 1.8, 1.8, 0.12);
        level.playSound(null, pos, SoundEvents.SLIME_BLOCK_BREAK, SoundSource.BLOCKS, 3.0f, 0.5f);
        level.playSound(null, pos, SoundEvents.GENERIC_SPLASH, SoundSource.BLOCKS, 1.5f, 0.6f);
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(shell.zone.owner);
        if (owner != null) {
            Inkling.notice(owner, "wall_broken");
        }
    }

    // Um número só dela: o do vanilla é o id de quem está quebrando
    private static int crackId(BlockPos pos) {
        return -Math.abs(pos.hashCode()) - 2;
    }

    // ===== O relógio =====

    public static void syncClock(ServerPlayer player) {
        SkillClocks.sync(player, SkillClock.INK_WALLS, Inkling.isInkling(player), 0L, 0, 0L, 0, COOLDOWN.end(player),
                COOLDOWN_TICKS);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        CLOSED.clear();
        COLLAPSING.clear();
    }
}
