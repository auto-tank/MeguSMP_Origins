package com.drigohhh.megusmporigins.abysswalker;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.abysswalker.AbysswalkerRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundInitializeBorderPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import net.minecraft.world.level.border.BorderChangeListener;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.CommandEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// The Hollow: dimensão vazia do Abysswalker (dimension, dimension_type e biome nos JSONs de data/megusmp_origins). O céu é o
// do End ("effects": "minecraft:the_end" no dimension_type), o que também faz o Iris rodar o shader do End aqui;
// a border invisível fica em abysswalker/client. O espaço usável é o cubo de blocos de -10 a +10 em X, Y e Z:
// - chão de bedrock em y = -10, colocado uma vez na primeira vez que o servidor sobe com a dimensão;
// - world border de 21 blocos em volta (invisível no cliente), e nada fora dela;
// - só dá para colocar blocos dentro do cubo, e o jogador é mantido dentro dele (inclusive no teto, que a border não cobre);
// - a fenda do Riftwalk traz o jogador para cá (bringIn), na frente do Ponto Zero;
// - no Ponto Zero (0, -7, 0), 1 bloco acima do chão, um portal que nunca fecha devolve o jogador à última posição dele no
//   Overworld, no Nether ou no End (por qualquer meio que ele tenha saído de lá: fenda, comando etc.).
//   Outras dimensões no caminho (a Pocket Dimension do Iron's Spells, por exemplo) nunca viram ponto de retorno.
// - de dentro do cubo só se sai para o Overworld ou para a Pocket Dimension (spells, itens, portais e mods para outras
//   dimensões são cancelados);
//   o portal do Ponto Zero ainda devolve a quem veio do Nether ou do End, e comandos de OP continuam livres.
// Bem longe do cubo, na mesma dimensão, ficam as arenas do Hollow Break (HollowArena): as regras do cubo não valem
// nelas, que têm as próprias.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class TheHollow {
    public static final ResourceKey<Level> LEVEL =
            ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "the_hollow"));

    // A sala da magia Pocket Dimension do Iron's Spells, achada pelo ID (sem dependência do mod): a única dimensão além
    // do Overworld liberada de dentro do cubo. O portal de lá devolve ao cubo.
    private static final ResourceKey<Level> POCKET_DIMENSION =
            ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "pocket_dimension"));

    // Limites do cubo, em coordenadas de bloco (inclusivos)
    public static final int MIN = -10;
    public static final int MAX = 10;
    private static final int BORDER_SIZE = MAX - MIN + 1;
    // Folga antes de empurrar o jogador de volta, para não brigar com arredondamentos do cliente encostado na border
    private static final double CLAMP_TOLERANCE = 0.05;
    // Sufocando num bloco por 1s no cubo: volta ao último lugar livre
    private static final int SUFFOCATION_RESCUE_TICKS = 20;

    // Aviso de saída bloqueada no máximo a cada 2s por jogador (um portal tenta de novo a cada tick)
    private static final int DENY_MESSAGE_INTERVAL = 40;

    // Só no servidor: o que o cubo precisa lembrar de quem está nele. Some ao sair do cubo, do jogo ou ao fechar o mundo
    private static final class Visit {
        // O último lugar livre (sem blocos no corpo)
        Vec3 lastSafe;
        // Há quantos ticks ele sufoca num bloco
        int stuckTicks;
        // gameTime do último aviso de saída bloqueada
        long lastDeny = -DENY_MESSAGE_INTERVAL;
    }

    private static final Map<UUID, Visit> VISITS = new HashMap<>();
    // A viagem que o próprio Hollow está fazendo (portal do Ponto Zero, fenda) e o tick em que um comando de OP rodou:
    // essas saídas não são bloqueadas
    private static boolean ownTravel;
    private static int commandFreeUntil = Integer.MIN_VALUE;

    // Portal do Ponto Zero: centro do bloco (0, -7, 0), com a base 1 bloco acima da bedrock (em y = -8): sobra a
    // camada y = -9 livre para o jogador colocar o piso que quiser embaixo dele.
    // virado para o eixo Z (yaw 0, largura ao longo de X)
    private static final Vec3 PORTAL_CENTER = new Vec3(0.5, -6.5, 0.5);
    private static final float PORTAL_YAW = 0;
    private static final AABB PORTAL_AREA = new AABB(
            PORTAL_CENTER.x - RiftParticles.RADIUS_X, PORTAL_CENTER.y - RiftParticles.RADIUS_Y, PORTAL_CENTER.z - 0.25,
            PORTAL_CENTER.x + RiftParticles.RADIUS_X, PORTAL_CENTER.y + RiftParticles.RADIUS_Y, PORTAL_CENTER.z + 0.25);
    // Quem chega pela fenda aparece em pé no chão (topo da bedrock), 2 blocos à frente do portal e olhando para ele
    // (yaw 180 = norte). Só o portal do Ponto Zero fica 1 bloco acima do chão; a chegada continua no chão.
    public static final Vec3 ARRIVAL = new Vec3(0.5, MIN + 1, 2.5);
    public static final float ARRIVAL_YAW = 180;

    private TheHollow() {}

    public static boolean isHollow(Level level) {
        return level.dimension() == LEVEL;
    }

    public static boolean isInside(BlockPos pos) {
        return pos.getX() >= MIN && pos.getX() <= MAX
                && pos.getY() >= MIN && pos.getY() <= MAX
                && pos.getZ() >= MIN && pos.getZ() <= MAX;
    }

    // === Montagem da dimensão ===

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        ServerLevel hollow = server.getLevel(LEVEL);
        if (hollow == null) {
            MeguSMPOrigins.LOGGER.error("[MeguSMP Origins] Dimensão {} não carregou: confira os JSONs de dimension/dimension_type", LEVEL.location());
            return;
        }
        // Troca a border por uma que também aceita as arenas do Hollow Break (ver HollowBorder)
        HollowBorder border = new HollowBorder();
        border.setAbsoluteMaxSize(server.getAbsoluteMaxWorldSize());
        hollow.worldBorder = border;
        applyBorder(hollow);
        // O vanilla repassa toda mudança da border do Overworld (/worldborder) para as outras dimensões; este listener
        // vem depois do repasse e devolve a border do The Hollow ao tamanho dela
        server.overworld().getWorldBorder().addListener(new OverworldBorderListener(server));
        buildFloorOnce(hollow);
    }

    // A border das outras dimensões não é salva pelo vanilla, então é reaplicada a cada vez que o servidor sobe.
    // Sem aviso (vinheta vermelha): o cubo é tão pequeno que o jogador estaria sempre perto dela.
    private static void applyBorder(ServerLevel hollow) {
        WorldBorder border = hollow.getWorldBorder();
        border.setCenter(0.5, 0.5);
        border.setSize(BORDER_SIZE);
        border.setWarningBlocks(0);
        border.setWarningTime(0);
    }

    // O vanilla manda para o cliente sempre a border do Overworld; quem está no The Hollow precisa receber a dele: a do
    // cubo ou, numa arena do Hollow Break, uma em volta dela
    static void sendBorder(ServerPlayer player) {
        WorldBorder border = HollowArena.isIn(player) ? HollowArena.clientBorder(player.getX())
                : player.serverLevel().getWorldBorder();
        player.connection.send(new ClientboundInitializeBorderPacket(border));
    }

    private static void buildFloorOnce(ServerLevel hollow) {
        HollowData data = hollow.getDataStorage().computeIfAbsent(HollowData.FACTORY, HollowData.NAME);
        if (data.floorBuilt) {
            return;
        }
        for (int x = MIN; x <= MAX; x++) {
            for (int z = MIN; z <= MAX; z++) {
                hollow.setBlock(new BlockPos(x, MIN, z), Blocks.BEDROCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        data.floorBuilt = true;
        data.setDirty();
    }

    // === Limites do cubo ===

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel() instanceof Level level && isHollow(level) && !isInside(event.getPos())) {
            event.setCanceled(true);
        }
    }

    // O vanilla só checa a world border na posição atual de cada bloco que o pistão empurra, não no destino, então
    // dá para empurrar blocos para fora do cubo. Aqui o pistão trava (como ao tentar empurrar obsidiana) se algum
    // bloco, ou a própria cabeça do pistão, fosse parar fora.
    @SubscribeEvent
    public static void onPiston(PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof Level level) || !isHollow(level)) {
            return;
        }
        boolean extending = event.getPistonMoveType().isExtend;
        if (extending && !isInside(event.getFaceOffsetPos())) {
            event.setCanceled(true);
            return;
        }
        PistonStructureResolver resolver = event.getStructureHelper();
        // Se o próprio vanilla não conseguir mover, ele já trava sozinho
        if (resolver == null || !resolver.resolve()) {
            return;
        }
        Direction push = resolver.getPushDirection();
        for (BlockPos pos : resolver.getToPush()) {
            if (!isInside(pos.relative(push))) {
                event.setCanceled(true);
                return;
            }
        }
    }

    // A border segura X e Z; aqui o jogador também fica entre o chão (topo da bedrock) e o teto (topo do bloco y = 10),
    // e volta para dentro se escapar por outro meio (pérola, voo no criativo...). A volta nunca o põe dentro de blocos
    // (uma parede construída na beira do cubo): se o ponto na beira estiver ocupado, ele volta ao último lugar livre em
    // que esteve (ver safeSpot). Preso sufocando num bloco por SUFFOCATION_RESCUE_TICKS, também volta para lá: no cubo,
    // com a border atrás, ele não teria para onde sair
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        // Nas arenas quem o segura é o HollowBreak
        if (!(event.getEntity() instanceof ServerPlayer player) || !isHollow(player.level()) || player.isSpectator()
                || HollowArena.isIn(player)) {
            return;
        }
        Visit visit = visit(player);
        Vec3 from = player.position();
        Vec3 inside = clampInside(player, from.x, from.y, from.z);
        if (!inside.equals(from)) {
            Vec3 motion = player.getDeltaMovement();
            Vec3 target = isFree(player, inside) ? inside : safeSpot(player);
            moveTo(player, target);
            player.setDeltaMovement(target.x != from.x ? 0 : motion.x, target.y != from.y ? 0 : motion.y,
                    target.z != from.z ? 0 : motion.z);
            return;
        }
        if (player.isInWall()) {
            if (++visit.stuckTicks >= SUFFOCATION_RESCUE_TICKS) {
                visit.stuckTicks = 0;
                moveTo(player, safeSpot(player));
            }
            return;
        }
        visit.stuckTicks = 0;
        // Parado no mesmo lugar não precisa checar os blocos de novo (safeSpot confere na hora de usar)
        if (!from.equals(visit.lastSafe) && isFree(player, from)) {
            visit.lastSafe = from;
        }
    }

    private static Visit visit(ServerPlayer player) {
        return VISITS.computeIfAbsent(player.getUUID(), id -> new Visit());
    }

    // Teleportes dentro do The Hollow (magias de teleporte, pérola, fruta do coro...) não levam para fora do cubo:
    // o destino é puxado para dentro, e se ali houver blocos o teleporte é cancelado (ele fica onde estava). Os
    // comandos de admin (/tp, /spreadplayers) ficam de fora: podem levar para outra dimensão
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTeleport(EntityTeleportEvent event) {
        if (event.isCanceled() || event instanceof EntityTeleportEvent.TeleportCommand
                || event instanceof EntityTeleportEvent.SpreadPlayersCommand
                || !(event.getEntity() instanceof ServerPlayer player) || !isHollow(player.level())
                || player.isSpectator() || HollowArena.isIn(player)) {
            return;
        }
        Vec3 target = clampInside(player, event.getTargetX(), event.getTargetY(), event.getTargetZ());
        if (!isFree(player, target)) {
            event.setCanceled(true);
            return;
        }
        event.setTargetX(target.x);
        event.setTargetY(target.y);
        event.setTargetZ(target.z);
    }

    // O ponto dentro do cubo mais perto de (x, y, z), para o corpo inteiro do jogador (com a folga de CLAMP_TOLERANCE)
    private static Vec3 clampInside(ServerPlayer player, double x, double y, double z) {
        double halfWidth = player.getBbWidth() / 2;
        return new Vec3(clamp(x, MIN + halfWidth, MAX + 1 - halfWidth),
                clamp(y, MIN + 1, Math.max(MIN + 1, MAX + 1 - player.getBbHeight())),
                clamp(z, MIN + halfWidth, MAX + 1 - halfWidth));
    }

    // O corpo do jogador caberia ali sem encostar em nenhum bloco
    private static boolean isFree(ServerPlayer player, Vec3 pos) {
        AABB box = player.getDimensions(player.getPose()).makeBoundingBox(pos);
        return player.level().noBlockCollision(player, box);
    }

    // O último lugar livre em que ele esteve no cubo, se ainda estiver livre; senão a chegada, na frente do portal
    private static Vec3 safeSpot(ServerPlayer player) {
        Vec3 last = visit(player).lastSafe;
        return last != null && isFree(player, last) ? last : ARRIVAL;
    }

    private static void moveTo(ServerPlayer player, Vec3 target) {
        player.teleportTo(player.serverLevel(), target.x, target.y, target.z, player.getYRot(), player.getXRot());
        player.resetFallDistance();
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        VISITS.remove(event.getEntity().getUUID());
    }

    // Só mexe no valor se ele passou do limite mais que a folga
    private static double clamp(double value, double min, double max) {
        if (value < min - CLAMP_TOLERANCE) {
            return min;
        }
        if (value > max + CLAMP_TOLERANCE) {
            return max;
        }
        return value;
    }

    // === Entrada e saída ===

    // As dimensões para onde o portal do Ponto Zero pode devolver
    private static boolean isReturnDimension(ResourceKey<Level> dimension) {
        return dimension == Level.OVERWORLD || dimension == Level.NETHER || dimension == Level.END;
    }

    // Disparado antes da troca de dimensão, com o jogador ainda no lugar de onde saiu. Saindo do Overworld,
    // do Nether ou do End para uma dimensão que não é uma das três, grava a posição exata da saída. Entre as três não
    // grava nada aqui: a chegada (onChangedDimension) já troca o ponto pelo da nova.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onTravel(EntityTravelToDimensionEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player)
                || !isReturnDimension(player.level().dimension()) || isReturnDimension(event.getDimension())) {
            return;
        }
        player.setData(AbysswalkerRegistry.RETURN_POINT, ReturnPoint.at(player));
    }

    // De dentro do cubo só dá para ir ao Overworld ou à Pocket Dimension: qualquer outra dimensão é cancelada, menos pelo
    // portal do Ponto Zero (que devolve ao ponto de retorno, mesmo no Nether ou no End) e por comandos de OP
    @SubscribeEvent
    public static void onLeave(EntityTravelToDimensionEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player) || isFreeTravel(player.server)
                || !isHollow(player.level()) || event.getDimension() == Level.OVERWORLD || event.getDimension() == LEVEL
                || event.getDimension() == POCKET_DIMENSION) {
            return;
        }
        event.setCanceled(true);
        long now = player.level().getGameTime();
        Visit visit = visit(player);
        if (now - visit.lastDeny >= DENY_MESSAGE_INTERVAL) {
            visit.lastDeny = now;
            player.displayClientMessage(Component.literal("Do The Hollow só se sai para o Overworld.")
                    .withStyle(ChatFormatting.DARK_PURPLE), true);
        }
    }

    // A viagem de agora é do próprio mod (leaveFreely) ou de um comando de OP: nada a prende (nem o Ender Lock)
    static boolean isFreeTravel(MinecraftServer server) {
        return ownTravel || server.getTickCount() <= commandFreeUntil;
    }

    // Viagem que não é bloqueada mesmo saindo do cubo: a do próprio Hollow e as forçadas de outras mecânicas do mod,
    // que levam e depois devolvem o jogador (Psicose, Repatriação, o coração do Pinóquio)
    public static void leaveFreely(Runnable travel) {
        boolean was = ownTravel;
        ownTravel = true;
        try {
            travel.run();
        } finally {
            ownTravel = was;
        }
    }

    // Comando de OP (ou do console): libera as viagens deste tick (o comando roda logo depois do evento). As skills não
    // contam: o NeoOrigins roda os comandos delas com permissão 2 em nome de qualquer jogador
    @SubscribeEvent
    public static void onCommand(CommandEvent event) {
        CommandSourceStack source = event.getParseResults().getContext().getSource();
        if (!source.hasPermission(2) || source.getEntity() instanceof ServerPlayer player && !player.hasPermissions(2)
                || event.getParseResults().getReader().getString().startsWith(MeguSMPOrigins.MODID + "_")) {
            return;
        }
        commandFreeUntil = source.getServer().getTickCount();
    }

    // No singleplayer, o próximo mundo recomeça a contagem de ticks do 0: sem isto o bloqueio ficaria desligado nele
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        commandFreeUntil = Integer.MIN_VALUE;
        VISITS.clear();
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (isReturnDimension(event.getTo())) {
            // Chegou a uma das três: só ela fica guardada, e a lista das outras é apagada
            player.setData(AbysswalkerRegistry.RETURN_POINT, ReturnPoint.at(player));
        } else {
            // Em qualquer outra (o cubo também): entra na lista, e o ponto continua sendo o da última das três
            player.getExistingData(AbysswalkerRegistry.RETURN_POINT).ifPresent(point ->
                    player.setData(AbysswalkerRegistry.RETURN_POINT, point.visiting(event.getTo())));
        }
        if (event.getTo() == LEVEL) {
            sendBorder(player);
        } else if (event.getFrom() == LEVEL) {
            VISITS.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && isHollow(player.level())) {
            sendBorder(player);
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        // Morrer troca de dimensão sem o evento de troca: vale a mesma regra da chegada
        VISITS.remove(event.getEntity().getUUID());
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (isReturnDimension(player.level().dimension())) {
            player.setData(AbysswalkerRegistry.RETURN_POINT, ReturnPoint.at(player));
        } else if (isHollow(player.level())) {
            sendBorder(player);
        }
    }

    // === Portal do Ponto Zero ===

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !isHollow(level) || level.players().isEmpty()) {
            return;
        }
        long tick = level.getGameTime();
        // Sem o zumbido de portal (tocava a cada 2s sem parar): o portal do Ponto Zero é silencioso
        RiftParticles.draw(level, PORTAL_CENTER, PORTAL_YAW, 1, tick, level.getRandom());

        // Cópia: quem atravessa sai da lista de jogadores da dimensão no meio do laço
        for (ServerPlayer player : List.copyOf(level.players())) {
            if (player.isAlive() && !player.isSpectator() && !player.isOnPortalCooldown()
                    && player.getBoundingBox().intersects(PORTAL_AREA)) {
                sendBack(player);
            }
        }
    }

    // De volta ao ponto de retorno ou, se ele não servir (ver canReturnTo), ao spawn do Overworld: sempre há uma saída
    static void sendBack(ServerPlayer player) {
        MinecraftServer server = player.server;
        ReturnPoint point = player.getExistingData(AbysswalkerRegistry.RETURN_POINT)
                .filter(saved -> canReturnTo(server, saved)).orElse(null);
        if (point == null) {
            ServerLevel overworld = server.overworld();
            Vec3 spawn = Vec3.atBottomCenterOf(overworld.getSharedSpawnPos());
            travel(player, overworld, findSafeSpot(overworld, player, spawn), player.getYRot(), player.getXRot());
            return;
        }
        ServerLevel target = server.getLevel(point.dimension());
        travel(player, target, findSafeSpot(target, player, point.position()), point.yRot(), point.xRot());
    }

    // Só o Overworld, o Nether e o End (saves antigos podem ter outra dimensão gravada), dentro da border e com algum
    // bloco naquela coluna: quem saiu caindo ou voando sobre o void voltaria só para morrer nele
    private static boolean canReturnTo(MinecraftServer server, ReturnPoint point) {
        ServerLevel level = isReturnDimension(point.dimension()) ? server.getLevel(point.dimension()) : null;
        return level != null && hasGroundBelow(level, point.position());
    }

    // Dentro do mundo e com algum bloco naquela coluna (carrega o chunk)
    static boolean hasGroundBelow(ServerLevel level, Vec3 position) {
        BlockPos pos = BlockPos.containing(position);
        if (pos.getY() < level.getMinBuildHeight() || !level.getWorldBorder().isWithinBounds(pos)) {
            return false;
        }
        return level.getChunk(pos).getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) >= level.getMinBuildHeight();
    }

    // Onde quem chega aparece (a frente do Ponto Zero, ou o primeiro lugar livre acima dela): também usado pelo Portal
    // da Yamato
    public static Vec3 arrivalFor(ServerLevel hollow, ServerPlayer player) {
        return findSafeSpot(hollow, player, ARRIVAL);
    }

    // Chamado pela fenda do Riftwalk: leva o jogador para a frente do Ponto Zero. O ponto de retorno é gravado
    // pelo onTravel, se ele vem do Overworld, do Nether ou do End.
    public static void bringIn(ServerPlayer player) {
        ServerLevel hollow = player.server.getLevel(LEVEL);
        if (hollow == null || isHollow(player.level())) {
            return;
        }
        travel(player, hollow, arrivalFor(hollow, player), ARRIVAL_YAW, 0);
    }

    // Teleporte com partículas e som nas duas pontas. A recarga de portal do vanilla evita que o jogador
    // seja mandado de volta logo de cara se chegar encostado num portal.
    static void travel(ServerPlayer player, ServerLevel target, Vec3 destination, float yRot, float xRot) {
        ServerLevel from = player.serverLevel();
        Vec3 departure = player.position();
        leaveFreely(() -> player.teleportTo(target, destination.x, destination.y, destination.z, yRot, xRot));
        if (player.level() != target) {
            // Outra coisa cancelou a viagem (por exemplo, o Pinóquio petrificado): o portal tenta de novo
            return;
        }
        player.setDeltaMovement(Vec3.ZERO);
        player.hurtMarked = true;
        player.resetFallDistance();
        player.setPortalCooldown();

        travelEffects(from, departure, 0.6f);
        travelEffects(target, destination, 0.8f);
    }

    static void travelEffects(ServerLevel level, Vec3 pos, float pitch) {
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, pos.x, pos.y + 1.0, pos.z, 30, 0.3, 0.6, 0.3, 0.1);
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8f, pitch);
    }

    // A posição exata, se couber; senão o bloco de cima, e o de cima, até achar onde o jogador (ou o mob, em pé) caiba sem
    // ficar dentro de blocos, de lava ou de fogo. No Nether a busca para no teto de bedrock (a não ser que ele já
    // estivesse em cima dele), para não o deixar preso lá em cima: aí procura para baixo, em cima de algum bloco. Se a
    // coluna inteira estiver tomada, vai para o topo dela.
    static Vec3 findSafeSpot(ServerLevel level, Entity traveler, Vec3 position) {
        AABB body = traveler.getDimensions(Pose.STANDING).makeBoundingBox(position);
        loadChunks(level, body);
        int roof = level.getMinBuildHeight() + level.getLogicalHeight();
        boolean underRoof = level.dimensionType().hasCeiling() && position.y < roof;
        double top = (underRoof ? roof : level.getMaxBuildHeight()) - body.getYsize();
        for (double y = position.y; y <= top; y = Math.floor(y) + 1) {
            if (isSafe(level, traveler, body.move(0, y - position.y, 0))) {
                return new Vec3(position.x, y, position.z);
            }
        }
        if (underRoof) {
            for (double y = Math.floor(position.y) - 1; y > level.getMinBuildHeight(); y--) {
                AABB box = body.move(0, y - position.y, 0);
                if (isSafe(level, traveler, box) && !level.noBlockCollision(traveler, box.move(0, -1, 0))) {
                    return new Vec3(position.x, y, position.z);
                }
            }
        }
        BlockPos surface = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, BlockPos.containing(position));
        return new Vec3(position.x, surface.getY(), position.z);
    }

    private static boolean isSafe(ServerLevel level, Entity traveler, AABB box) {
        return level.noCollision(traveler, box) && level.getBlockStatesIfLoaded(box)
                .noneMatch(state -> state.getFluidState().is(FluidTags.LAVA) || state.is(BlockTags.FIRE));
    }

    // A checagem de colisão trata chunk não carregado como vazio, então carrega antes os chunks que a caixa toca
    private static void loadChunks(ServerLevel level, AABB box) {
        for (int cx = SectionPos.blockToSectionCoord(box.minX); cx <= SectionPos.blockToSectionCoord(box.maxX); cx++) {
            for (int cz = SectionPos.blockToSectionCoord(box.minZ); cz <= SectionPos.blockToSectionCoord(box.maxZ); cz++) {
                level.getChunk(cx, cz);
            }
        }
    }

    // Devolve a border do The Hollow depois que uma mudança na do Overworld foi repassada para ela,
    // e reenvia para quem está lá dentro (o vanilla acabou de mandar a do Overworld para todo mundo)
    private record OverworldBorderListener(MinecraftServer server) implements BorderChangeListener {
        private void restore() {
            ServerLevel hollow = this.server.getLevel(LEVEL);
            if (hollow == null) {
                return;
            }
            applyBorder(hollow);
            for (ServerPlayer player : hollow.players()) {
                sendBorder(player);
            }
        }

        @Override
        public void onBorderSizeSet(WorldBorder border, double size) {
            restore();
        }

        @Override
        public void onBorderSizeLerping(WorldBorder border, double oldSize, double newSize, long time) {
            restore();
        }

        @Override
        public void onBorderCenterSet(WorldBorder border, double x, double z) {
            restore();
        }

        @Override
        public void onBorderSetWarningTime(WorldBorder border, int warningTime) {
            restore();
        }

        @Override
        public void onBorderSetWarningBlocks(WorldBorder border, int warningBlocks) {
            restore();
        }

        @Override
        public void onBorderSetDamagePerBlock(WorldBorder border, double damagePerBlock) {
            restore();
        }

        @Override
        public void onBorderSetDamageSafeZOne(WorldBorder border, double damageSafeZone) {
            restore();
        }
    }

    // Salvo junto com a dimensão: se o chão de bedrock já foi colocado (para não recolocar a cada vez que o servidor sobe)
    private static final class HollowData extends SavedData {
        static final String NAME = MeguSMPOrigins.MODID + "_the_hollow";
        static final SavedData.Factory<HollowData> FACTORY = new SavedData.Factory<>(HollowData::new, HollowData::load, null);

        boolean floorBuilt;

        static HollowData load(CompoundTag tag, HolderLookup.Provider registries) {
            HollowData data = new HollowData();
            data.floorBuilt = tag.getBoolean("floor_built");
            return data;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putBoolean("floor_built", this.floorBuilt);
            return tag;
        }
    }
}
