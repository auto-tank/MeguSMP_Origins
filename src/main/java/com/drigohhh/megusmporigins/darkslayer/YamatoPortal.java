package com.drigohhh.megusmporigins.darkslayer;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.abysswalker.EnderLock;
import com.drigohhh.megusmporigins.abysswalker.TheHollow;
import com.drigohhh.megusmporigins.entity.darkslayer.YamatoPortalEntity;
import com.drigohhh.megusmporigins.network.YamatoPortalMenuPayload;
import com.drigohhh.megusmporigins.particula.Repatriation;
import com.drigohhh.megusmporigins.particula.TheSeam;
import com.drigohhh.megusmporigins.phantomfantasia.Psychosis;
import com.drigohhh.megusmporigins.registry.darkslayer.DarkSlayerRegistry;
import com.drigohhh.megusmporigins.skillclock.SkillClock;
import com.drigohhh.megusmporigins.skillclock.SkillClocks;
import com.drigohhh.megusmporigins.util.ParticleBatch;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.EndPlatformFeature;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Portal da Yamato (o poder do NeoOrigins só roda /megusmp_origins_yamato_portal). Não precisa da Yamato na mão.
// - A tecla abre a escolha de dimensão (YamatoPortalScreen): todas as do servidor (as do vanilla, as do MeguSMP Origins e as de
//   qualquer mod, inclusive as que forem adicionadas depois), menos a atual, e mais a praia dos mortos da Partícula de
//   Deus (TheSeam, um lugar dentro da dimensão dos backrooms, que aparece como um destino à parte: SEAM). Fechar o menu
//   sem escolher não gasta nada.
// - No mesmo menu dá para escolher um jogador (Destination.player: chega a até 5 blocos de onde ele estiver na hora da
//   travessia, em qualquer dimensão) ou uma coordenada da dimensão atual (Destination.exact: chega nela, ou no lugar livre
//   mais perto, a até 5 blocos, se ela estiver dentro de blocos, lava ou fogo). Se não der para chegar (o jogador saiu,
//   a coordenada está soterrada), o portal se fecha e a recarga é devolvida.
// - Escolhido o destino, ele canaliza por 2s (lento, com o brilho azul se juntando na mão); morrer, sair do
//   jogo ou mudar de dimensão no meio cancela sem recarga.
// - No fim, um corte da Yamato abre o portal (YamatoPortalEntity) 2 blocos à frente, aberto por 2s. Quem atravessar
//   (ele ou qualquer jogador com ele) vai para a dimensão escolhida e sai de um corte igual do outro lado.
// - A chegada: nos backrooms, no 0, 0 do mapa (como a psicose); na praia, na chegada da Repatriação; no The Hollow, na
//   frente do Ponto Zero (o portal de lá devolve para onde ele estava); no End, na plataforma de obsidiana do vanilla;
//   nas outras, nas coordenadas equivalentes (÷8 / ×8 entre
//   o Nether e o resto, como os portais), dentro da borda do mundo, em cima do chão (ou numa caverna livre, nas
//   dimensões com teto). Sem lugar nenhum, uma plataforma de obsidiana.
// - Recarga: 2 min a partir da abertura do portal. Não funciona de jeito nenhum para quem está numa psicose do Phantom
//   Fantasia ou na Repatriação (essas viagens têm a volta delas): nem abrir, nem atravessar. Fora isso, também abre de
//   dentro dos backrooms e da praia.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class YamatoPortal {
    public static final int CHANNEL_TICKS = 2 * 20;
    public static final int COOLDOWN_TICKS = 2 * 60 * 20;
    // A praia dos mortos (TheSeam): não é uma dimensão, e sim um lugar dentro dos backrooms, oferecido como destino
    public static final ResourceLocation SEAM = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "the_seam");
    private static final int SURFACE_SEARCH_RADIUS = 16;
    private static final int CAVE_SEARCH_HEIGHT = 48;

    // A chegada perto de um jogador, ou em volta de uma coordenada ocupada: no máximo a esta distância
    private static final double NEAR_RADIUS = 5.0;
    // Perto de um jogador, a distância preferida (nem em cima dele, nem longe)
    private static final double NEAR_PREFERRED = 2.5;

    // O destino escolhido no menu: um lugar (a dimensão, ou SEAM) e, se for o caso, um jogador (o lugar é só onde ele
    // estava na escolha: vale onde ele estiver na travessia) ou uma coordenada exata nessa dimensão
    public record Destination(ResourceLocation place, @Nullable UUID player, @Nullable BlockPos exact) {
        // A dimensão de chegada agora, ou null se não há mais como chegar
        @Nullable
        public ServerLevel level(MinecraftServer server) {
            if (this.player == null) {
                return server.getLevel(levelOf(this.place));
            }
            ServerPlayer target = reachable(server, this.player);
            return target == null ? null : target.serverLevel();
        }
    }

    private static final class Channel {
        final Destination destination;
        // De onde ele partiu (a chegada é calculada a partir daqui) e a coluna de chegada, já carregando (null para um
        // jogador: os chunks em volta dele já estão carregados)
        final Vec3 origin;
        @Nullable
        final BlockPos column;
        int ticks;

        Channel(Destination destination, Vec3 origin, @Nullable BlockPos column) {
            this.destination = destination;
            this.origin = origin;
            this.column = column;
        }
    }

    // Mantém os chunks da chegada carregando (e gerando, fora da thread principal) desde a escolha da dimensão até o
    // portal fechar: quem entra não espera o mundo do outro lado ser gerado na hora (o que travava o servidor)
    private static final TicketType<BlockPos> PRELOAD = TicketType.create("megusmp_origins_yamato_portal", Vec3i::compareTo, 300);
    private static final int PRELOAD_RADIUS = 2;

    private static final Map<UUID, Channel> CHANNELING = new HashMap<>();

    private YamatoPortal() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_yamato_portal")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    press(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    public static void press(ServerPlayer player) {
        if (!DarkSlayer.isDarkSlayer(player) || !SkillClocks.freshPress(player, SkillClock.YAMATO_PORTAL)) {
            return;
        }
        String refusal = refusal(player);
        if (refusal != null) {
            player.displayClientMessage(Component.translatable(refusal).withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (SkillClocks.refuseIfCooling(player, player.getData(DarkSlayerRegistry.PORTAL_USED), COOLDOWN_TICKS,
                "Portal da Yamato")) {
            return;
        }
        List<ResourceLocation> destinations = destinations(player);
        if (destinations.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.megusmp_origins.yamato_portal.no_destination")
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }
        PacketDistributor.sendToPlayer(player, new YamatoPortalMenuPayload(destinations));
    }

    // Por que a skill não pode ser usada agora (a chave da mensagem), ou null
    @Nullable
    private static String refusal(ServerPlayer player) {
        if (player.isSpectator() || !player.isAlive()) {
            return "message.megusmp_origins.yamato_portal.cannot";
        }
        if (CHANNELING.containsKey(player.getUUID())) {
            return "message.megusmp_origins.yamato_portal.channeling";
        }
        if (sealed(player)) {
            return "message.megusmp_origins.yamato_portal.sealed";
        }
        return null;
    }

    // Quem está numa psicose ou na Repatriação não usa nem atravessa o portal, para lugar nenhum: essas viagens têm a
    // volta delas (o corpo, o inventário guardado). Nem quem está numa arena do Hollow Break (EnderLock.isHeld: também o
    // Abysswalker dono dela, que não tem o Ender Lock)
    public static boolean sealed(ServerPlayer player) {
        return Psychosis.hasTrip(player) || Repatriation.isRepatriating(player) || EnderLock.isHeld(player);
    }

    // Ele pode ir para esse destino agora (nunca durante uma psicose ou a Repatriação)
    public static boolean canTravel(ServerPlayer player, ResourceLocation place) {
        return !sealed(player);
    }

    // A dimensão de um destino do menu (a praia fica na dos backrooms)
    public static ResourceKey<Level> levelOf(ResourceLocation place) {
        return place.equals(SEAM) ? Psychosis.LEVEL : ResourceKey.create(Registries.DIMENSION, place);
    }

    // Onde ele está agora, como destino do menu (na praia, a praia; senão, a dimensão)
    private static ResourceLocation currentPlace(ServerPlayer player) {
        return Psychosis.isBackrooms(player.level()) && TheSeam.isIn(player) ? SEAM : player.level().dimension().location();
    }

    // Para onde o portal pode abrir: todas as dimensões do servidor (as de mods novos entram sozinhas) e a praia dos
    // mortos, menos onde ele já está. O Overworld, o Nether e o End primeiro, depois as outras em ordem
    public static List<ResourceLocation> destinations(ServerPlayer player) {
        List<ResourceLocation> list = new ArrayList<>();
        ResourceLocation here = currentPlace(player);
        for (ResourceKey<Level> key : player.server.levelKeys()) {
            ResourceLocation id = key.location();
            if (!id.equals(here) && canTravel(player, id)) {
                list.add(id);
            }
            if (key == Psychosis.LEVEL && !SEAM.equals(here)) {
                list.add(SEAM);
            }
        }
        list.sort(Comparator.comparingInt(YamatoPortal::vanillaOrder).thenComparing(ResourceLocation::toString));
        return list;
    }

    private static int vanillaOrder(ResourceLocation id) {
        if (id.equals(Level.OVERWORLD.location())) {
            return 0;
        }
        if (id.equals(Level.NETHER.location())) {
            return 1;
        }
        if (id.equals(Level.END.location())) {
            return 2;
        }
        return 3;
    }

    // A escolha no menu (YamatoPortalChoicePayload): confere tudo de novo e começa a canalizar
    public static void choose(ServerPlayer player, ResourceLocation dimension) {
        if (!canChoose(player) || !destinations(player).contains(dimension)) {
            return;
        }
        ServerLevel target = player.server.getLevel(levelOf(dimension));
        if (target == null) {
            return;
        }
        Vec3 origin = player.position();
        BlockPos column = arrivalColumn(dimension, player.serverLevel(), target, origin);
        preload(target, column);
        channel(player, new Channel(new Destination(dimension, null, null), origin, column), dimensionName(dimension));
    }

    // A escolha de um jogador (YamatoPortalPlayerPayload)
    public static void choosePlayer(ServerPlayer player, UUID targetId) {
        if (!canChoose(player) || targetId.equals(player.getUUID())) {
            return;
        }
        ServerPlayer target = reachable(player.server, targetId);
        if (target == null) {
            refuse(player, "message.megusmp_origins.yamato_portal.player_unreachable");
            return;
        }
        Destination destination = new Destination(target.level().dimension().location(), targetId, null);
        channel(player, new Channel(destination, player.position(), null), target.getDisplayName());
    }

    // A escolha de uma coordenada da dimensão atual (YamatoPortalCoordsPayload)
    public static void chooseCoords(ServerPlayer player, BlockPos pos) {
        if (!canChoose(player)) {
            return;
        }
        ServerLevel level = player.serverLevel();
        if (level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)
                || TheHollow.isHollow(level) && !TheHollow.isInside(pos)) {
            refuse(player, "message.megusmp_origins.yamato_portal.out_of_bounds");
            return;
        }
        preload(level, pos);
        Destination destination = new Destination(level.dimension().location(), null, pos);
        channel(player, new Channel(destination, player.position(), pos),
                Component.literal(pos.getX() + ", " + pos.getY() + ", " + pos.getZ()));
    }

    private static boolean canChoose(ServerPlayer player) {
        if (!DarkSlayer.isDarkSlayer(player)) {
            return false;
        }
        String refusal = refusal(player);
        if (refusal != null) {
            refuse(player, refusal);
            return false;
        }
        return !SkillClocks.refuseIfCooling(player, player.getData(DarkSlayerRegistry.PORTAL_USED), COOLDOWN_TICKS,
                "Portal da Yamato");
    }

    private static void refuse(ServerPlayer player, String message) {
        player.displayClientMessage(Component.translatable(message).withStyle(ChatFormatting.GRAY), true);
    }

    // O jogador, se o portal pode levar até ele agora (no jogo, vivo, fora do modo espectador e da arena do Hollow Break)
    @Nullable
    private static ServerPlayer reachable(MinecraftServer server, UUID id) {
        ServerPlayer target = server.getPlayerList().getPlayer(id);
        return target == null || !target.isAlive() || target.isSpectator() || EnderLock.isHeld(target) ? null : target;
    }

    private static void channel(ServerPlayer player, Channel channel, Component name) {
        CHANNELING.put(player.getUUID(), channel);
        player.displayClientMessage(Component.translatable("message.megusmp_origins.yamato_portal.channeling_to", name)
                .withStyle(ChatFormatting.AQUA), true);
        DarkSlayer.sound(player.serverLevel(), player.position(), SoundEvents.PORTAL_TRIGGER, 0.35f, 1.6f);
        DarkSlayer.sound(player.serverLevel(), player.position(), SoundEvents.ARMOR_EQUIP_CHAIN.value(), 0.8f, 1.2f);
    }

    // O nome que o menu mostra (a mesma tradução do cliente)
    public static Component dimensionName(ResourceLocation id) {
        return Component.translatableWithFallback("dimension." + id.getNamespace() + "." + id.getPath(), prettify(id));
    }

    // "the_bumblezone" → "The Bumblezone"
    public static String prettify(ResourceLocation id) {
        StringBuilder name = new StringBuilder();
        for (String word : id.getPath().replace('/', '_').split("_")) {
            if (word.isEmpty()) {
                continue;
            }
            if (!name.isEmpty()) {
                name.append(' ');
            }
            name.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return name.toString();
    }

    // ===== A canalização =====

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        for (Iterator<Map.Entry<UUID, Channel>> it = CHANNELING.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Channel> entry = it.next();
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player == null || !player.isAlive() || player.isSpectator() || !DarkSlayer.isDarkSlayer(player)) {
                it.remove();
                continue;
            }
            Channel channel = entry.getValue();
            channel.ticks++;
            if (channel.ticks >= CHANNEL_TICKS) {
                it.remove();
                open(player, channel);
                continue;
            }
            channelEffects(player, channel.ticks);
        }
    }

    // Lento, com o brilho azul girando e se juntando na mão e o som de cristal subindo
    private static void channelEffects(ServerPlayer player, int ticks) {
        player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 5, 2, false, false, true));
        ServerLevel level = player.serverLevel();
        Vec3 hand = Yamato.handPosition(player);
        double progress = ticks / (double) CHANNEL_TICKS;
        double radius = 1.6 * (1.0 - progress) + 0.3;
        ParticleBatch batch = new ParticleBatch(level);
        for (int i = 0; i < 3; i++) {
            double angle = ticks * 0.45 + i * Math.PI * 2 / 3;
            double x = hand.x + Math.cos(angle) * radius;
            double z = hand.z + Math.sin(angle) * radius;
            double y = hand.y + Math.sin(angle * 2) * 0.3;
            batch.add(DarkSlayer.CYAN_DUST, x, y, z, 1, 0.0, 0.0, 0.0, 0.0);
        }
        // Com contagem 0, o "deslocamento" é a velocidade: as faíscas vão para a mão
        Vec3 from = hand.add(new Vec3(player.getRandom().nextGaussian(), player.getRandom().nextGaussian(),
                player.getRandom().nextGaussian()).normalize().scale(1.5));
        Vec3 toHand = hand.subtract(from).scale(0.12);
        batch.add(ParticleTypes.END_ROD, from.x, from.y, from.z, 0, toHand.x, toHand.y, toHand.z, 1.0);
        batch.send();
        if (ticks % 8 == 0) {
            DarkSlayer.sound(level, player.position(), SoundEvents.AMETHYST_BLOCK_RESONATE, 0.7f,
                    (float) (0.8 + progress * 0.9));
        }
    }

    // O corte que abre o portal: a recarga começa aqui
    private static void open(ServerPlayer player, Channel channel) {
        ServerLevel target = channel.destination.level(player.server);
        if (target == null) {
            refuse(player, unreachableMessage(channel.destination));
            return;
        }
        if (!canTravel(player, channel.destination.place())) {
            return;
        }
        player.setData(DarkSlayerRegistry.PORTAL_USED, player.level().getGameTime());
        DarkSlayer.swingYamato(player);
        DarkSlayer.sound(player.serverLevel(), player.position(), SoundEvents.TRIDENT_RETURN, 0.8f, 1.5f);
        DarkSlayer.sound(player.serverLevel(), player.position(), SoundEvents.IRON_TRAPDOOR_CLOSE, 0.4f, 2.0f);
        if (channel.column != null) {
            preload(target, channel.column);
        }
        YamatoPortalEntity.open(player, channel.destination, channel.origin, channel.column);
    }

    private static String unreachableMessage(Destination destination) {
        return destination.player() != null ? "message.megusmp_origins.yamato_portal.player_unreachable"
                : destination.exact() != null ? "message.megusmp_origins.yamato_portal.no_room"
                : "message.megusmp_origins.yamato_portal.no_destination";
    }

    // O portal aberto não tem mais como chegar ao destino: avisa o dono e devolve a recarga
    public static void failed(@Nullable ServerPlayer owner, Destination destination) {
        if (owner != null) {
            owner.setData(DarkSlayerRegistry.PORTAL_USED, 0L);
            refuse(owner, unreachableMessage(destination));
        }
    }

    // ===== A travessia =====

    // A coluna de chegada: na praia, a chegada da Repatriação; nos backrooms, o 0, 0 do mapa; no The Hollow, a frente do
    // Ponto Zero; no End, a plataforma do vanilla; nas outras, as coordenadas equivalentes (÷8 / ×8 entre o Nether e o
    // resto), dentro da borda do mundo
    public static BlockPos arrivalColumn(ResourceLocation place, ServerLevel from, ServerLevel target, Vec3 origin) {
        if (place.equals(SEAM)) {
            return new BlockPos(TheSeam.ARRIVAL_X, 0, TheSeam.ARRIVAL_Z);
        }
        if (target.dimension() == Psychosis.LEVEL) {
            return new BlockPos(Psychosis.ARRIVAL_X, 0, Psychosis.ARRIVAL_Z);
        }
        if (target.dimension() == TheHollow.LEVEL) {
            return BlockPos.containing(TheHollow.ARRIVAL);
        }
        if (target.dimension() == Level.END) {
            return ServerLevel.END_SPAWN_POINT;
        }
        double scale = DimensionType.getTeleportationScale(from.dimensionType(), target.dimensionType());
        WorldBorder border = target.getWorldBorder();
        double margin = Math.min(16.0, border.getSize() / 4);
        double x = Mth.clamp(origin.x * scale, border.getMinX() + margin, border.getMaxX() - margin);
        double z = Mth.clamp(origin.z * scale, border.getMinZ() + margin, border.getMaxZ() - margin);
        return BlockPos.containing(x, origin.y, z);
    }

    // Pede os chunks em volta da chegada: o servidor os carrega (ou gera) aos poucos, sem travar
    public static void preload(@Nullable ServerLevel target, BlockPos column) {
        if (target != null) {
            target.getChunkSource().addRegionTicket(PRELOAD, new ChunkPos(column), PRELOAD_RADIUS, column);
        }
    }

    // Os chunks onde a chegada é procurada já estão prontos (procurar agora não trava o servidor)
    public static boolean arrivalReady(ServerLevel target, BlockPos column) {
        ChunkPos center = new ChunkPos(column);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (target.getChunkSource().getChunkNow(center.x + dx, center.z + dz) == null) {
                    return false;
                }
            }
        }
        return true;
    }

    // A travessia de um jogador, com a chegada já escolhida pelo portal
    public static void travel(ServerPlayer player, ResourceLocation place, Vec3 arrival) {
        ServerLevel target = player.server.getLevel(levelOf(place));
        if (target == null || currentPlace(player).equals(place)) {
            return;
        }
        float yaw = player.getYRot();
        if (target.dimension() == Level.END) {
            yaw = Direction.WEST.toYRot();
        } else if (target.dimension() == TheHollow.LEVEL) {
            yaw = TheHollow.ARRIVAL_YAW;
        }
        if (target.dimension() == TheHollow.LEVEL) {
            // O cubo é pequeno e muda (o dono constrói nele): o lugar livre é conferido na hora
            arrival = TheHollow.arrivalFor(target, player);
        }
        cross(player, target, arrival, yaw);
    }

    // A travessia até um jogador: para perto de onde ele está agora, olhando para ele. false se ele não está mais ao alcance
    public static boolean travelToPlayer(ServerPlayer player, UUID targetId) {
        ServerPlayer target = reachable(player.server, targetId);
        if (target == null) {
            return false;
        }
        Vec3 arrival = findNearPlayer(target);
        Vec3 look = target.position().subtract(arrival);
        float yaw = look.horizontalDistanceSqr() < 1.0E-4 ? player.getYRot()
                : (float) (Mth.atan2(look.z, look.x) * Mth.RAD_TO_DEG) - 90.0f;
        cross(player, target.serverLevel(), arrival, yaw);
        return true;
    }

    // O teleporte, com o corte e os efeitos nas duas pontas (também dentro da mesma dimensão)
    public static void cross(ServerPlayer player, ServerLevel target, Vec3 arrival, float yaw) {
        ServerLevel from = player.serverLevel();
        Vec3 departure = player.position();
        from.sendParticles(DarkSlayer.CYAN_DUST, departure.x, departure.y + 1.0, departure.z, 20, 0.3, 0.6, 0.3, 0.0);
        DarkSlayer.sound(from, departure, SoundEvents.ENDERMAN_TELEPORT, 0.6f, 1.3f);

        player.teleportTo(target, arrival.x, arrival.y, arrival.z, yaw, player.getXRot());
        if (player.level() != target) {
            // Outra coisa cancelou a viagem (por exemplo, o Pinóquio petrificado)
            return;
        }
        player.setDeltaMovement(Vec3.ZERO);
        player.hurtMarked = true;
        player.resetFallDistance();
        player.setPortalCooldown();
        YamatoPortalEntity.exit(target, arrival, yaw);
        target.sendParticles(DarkSlayer.CYAN_DUST, arrival.x, arrival.y + 1.0, arrival.z, 24, 0.4, 0.7, 0.4, 0.0);
        target.sendParticles(ParticleTypes.END_ROD, arrival.x, arrival.y + 1.0, arrival.z, 8, 0.3, 0.6, 0.3, 0.05);
        DarkSlayer.sound(target, arrival, SoundEvents.ENDERMAN_TELEPORT, 0.6f, 1.5f);
        DarkSlayer.sound(target, arrival, SoundEvents.END_PORTAL_SPAWN, 0.3f, 1.8f);
    }

    // Onde o jogador aparece, perto da coluna de chegada (originY: a altura de onde ele partiu, para as dimensões com
    // teto). Chamado pelo portal assim que os chunks estão prontos.
    public static Vec3 findArrival(ResourceLocation place, ServerLevel target, BlockPos column, int originY) {
        if (target.dimension() == Psychosis.LEVEL) {
            // Os backrooms e a praia: em pé no primeiro chão de baixo para cima (dentro do mapa, não em cima do teto)
            return Psychosis.findArrival(target, column.getX(), column.getZ());
        }
        if (target.dimension() == TheHollow.LEVEL) {
            return TheHollow.ARRIVAL;
        }
        if (target.dimension() == Level.END) {
            // A plataforma de obsidiana do vanilla, como no portal do End
            BlockPos spawn = ServerLevel.END_SPAWN_POINT;
            EndPlatformFeature.createEndPlatform(target, spawn.below(), true);
            return Vec3.atBottomCenterOf(spawn.below());
        }
        Vec3 spot = target.dimensionType().hasCeiling()
                ? findInCaves(target, column, originY)
                : findOnSurface(target, column);
        if (spot != null) {
            return spot;
        }
        // Sem lugar: uma plataforma de obsidiana com espaço livre em cima
        int minY = target.getMinBuildHeight() + 2;
        int maxY = target.getMinBuildHeight() + target.dimensionType().logicalHeight() - 4;
        int y = target.dimensionType().hasCeiling() ? Mth.clamp(originY, minY, maxY)
                : Mth.clamp(target.getSeaLevel() + 1, minY, maxY);
        BlockPos platform = new BlockPos(column.getX(), y, column.getZ());
        EndPlatformFeature.createEndPlatform(target, platform, false);
        return Vec3.atBottomCenterOf(platform);
    }

    // A até NEAR_RADIUS blocos do jogador, com chão embaixo: de preferência à vista dele (não do outro lado de uma parede) e
    // a uns 2,5 blocos. As alturas partem da dele, para servir também em lajes e tapetes. Sem lugar (voando, num túnel
    // apertado), onde ele mesmo está, que sempre cabe um jogador.
    public static Vec3 findNearPlayer(ServerPlayer target) {
        ServerLevel level = target.serverLevel();
        Vec3 center = target.position();
        int radius = (int) NEAR_RADIUS;
        Vec3 best = center;
        double bestScore = Double.MAX_VALUE;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dy = -3; dy <= 3; dy++) {
                    Vec3 spot = center.add(dx, dy, dz);
                    double distance = spot.distanceTo(center);
                    if (distance < 1.0 || distance > NEAR_RADIUS) {
                        continue;
                    }
                    double score = Math.abs(distance - NEAR_PREFERRED) + Math.abs(dy);
                    if (score >= bestScore || !level.getWorldBorder().isWithinBounds(BlockPos.containing(spot))
                            || !fits(level, spot) || !hasFloor(level, spot)) {
                        continue;
                    }
                    if (!inSight(target, spot)) {
                        score += 100.0;
                    }
                    if (score < bestScore) {
                        best = spot;
                        bestScore = score;
                    }
                }
            }
        }
        return best;
    }

    // Algum bloco sólido até 1 bloco abaixo dos pés (e não lava nem fogo)
    private static boolean hasFloor(ServerLevel level, Vec3 feet) {
        AABB below = EntityType.PLAYER.getDimensions().makeBoundingBox(feet).move(0.0, -1.0, 0.0);
        return !level.noCollision(below) && isHarmless(level, below);
    }

    private static boolean inSight(ServerPlayer target, Vec3 feet) {
        return target.level().clip(new ClipContext(target.getEyePosition(), feet.add(0.0, target.getEyeHeight(), 0.0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, target)).getType() == HitResult.Type.MISS;
    }

    // A coordenada exata, ou o lugar livre mais perto dela (até NEAR_RADIUS blocos) se ela estiver ocupada. null: soterrada
    @Nullable
    public static Vec3 findExact(ServerLevel level, BlockPos pos) {
        int radius = (int) NEAR_RADIUS;
        Vec3 best = null;
        double bestDistance = NEAR_RADIUS * NEAR_RADIUS + 0.01;
        for (BlockPos near : BlockPos.withinManhattan(pos, radius, radius, radius)) {
            double distance = near.distSqr(pos);
            if (distance < bestDistance && !level.isOutsideBuildHeight(near)
                    && level.getWorldBorder().isWithinBounds(near) && fits(level, near)) {
                best = Vec3.atBottomCenterOf(near);
                bestDistance = distance;
                if (distance == 0.0) {
                    break;
                }
            }
        }
        return best;
    }

    // Em cima do chão, na coluna certa ou na terra firme mais perto (até 16 blocos): água só se não tiver terra
    @Nullable
    private static Vec3 findOnSurface(ServerLevel level, BlockPos column) {
        Vec3 water = null;
        for (int radius = 0; radius <= SURFACE_SEARCH_RADIUS; radius += 4) {
            for (int dx = -radius; dx <= radius; dx += 4) {
                for (int dz = -radius; dz <= radius; dz += 4) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) {
                        continue;
                    }
                    BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.offset(dx, 0, dz));
                    if (top.getY() <= level.getMinBuildHeight()) {
                        continue;
                    }
                    BlockState ground = level.getBlockState(top.below());
                    if (ground.getFluidState().is(FluidTags.LAVA) || ground.is(BlockTags.FIRE)) {
                        continue;
                    }
                    if (!fits(level, top)) {
                        continue;
                    }
                    Vec3 spot = Vec3.atBottomCenterOf(top);
                    if (ground.getFluidState().isEmpty()) {
                        return spot;
                    }
                    if (water == null) {
                        water = spot;
                    }
                }
            }
        }
        return water;
    }

    // Numa dimensão com teto (o Nether): um lugar livre com chão firme, perto da altura de quem chega
    @Nullable
    private static Vec3 findInCaves(ServerLevel level, BlockPos column, int preferredY) {
        int minY = level.getMinBuildHeight() + 1;
        int maxY = level.getMinBuildHeight() + level.dimensionType().logicalHeight() - 3;
        int baseY = Mth.clamp(preferredY, minY, maxY);
        int[][] offsets = {{0, 0}, {4, 0}, {-4, 0}, {0, 4}, {0, -4}, {8, 8}, {-8, 8}, {8, -8}, {-8, -8}};
        for (int[] offset : offsets) {
            BlockPos base = column.offset(offset[0], 0, offset[1]);
            for (int dy = 0; dy <= CAVE_SEARCH_HEIGHT; dy++) {
                for (int sign = 1; sign >= -1; sign -= 2) {
                    int y = baseY + dy * sign;
                    if (y < minY || y > maxY || (dy == 0 && sign < 0)) {
                        continue;
                    }
                    BlockPos pos = new BlockPos(base.getX(), y, base.getZ());
                    BlockState ground = level.getBlockState(pos.below());
                    if (ground.isFaceSturdy(level, pos.below(), Direction.UP) && !ground.is(BlockTags.FIRE)
                            && !ground.getFluidState().is(FluidTags.LAVA) && fits(level, pos)) {
                        return Vec3.atBottomCenterOf(pos);
                    }
                }
            }
        }
        return null;
    }

    // Um jogador em pé cabe ali, sem lava nem fogo
    private static boolean fits(ServerLevel level, BlockPos feet) {
        return fits(level, Vec3.atBottomCenterOf(feet));
    }

    private static boolean fits(ServerLevel level, Vec3 feet) {
        AABB box = EntityType.PLAYER.getDimensions().makeBoundingBox(feet);
        return level.noCollision(box) && isHarmless(level, box);
    }

    private static boolean isHarmless(ServerLevel level, AABB box) {
        return level.getBlockStatesIfLoaded(box)
                .noneMatch(state -> state.getFluidState().is(FluidTags.LAVA) || state.is(BlockTags.FIRE));
    }

    // ===== Cancelamentos =====

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        CHANNELING.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        CHANNELING.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        CHANNELING.clear();
    }

    // O relógio: só a recarga (DarkSlayerClocks)
    public static long cooldownEnd(ServerPlayer player) {
        long used = player.getData(DarkSlayerRegistry.PORTAL_USED);
        return used == 0L ? 0L : used + COOLDOWN_TICKS;
    }
}
