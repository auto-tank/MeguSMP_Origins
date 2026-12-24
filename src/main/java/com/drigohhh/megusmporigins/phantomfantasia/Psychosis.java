package com.drigohhh.megusmporigins.phantomfantasia;

import com.drigohhh.megusmporigins.ygvar.YgvarRestriction;
import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.abysswalker.TheHollow;
import com.drigohhh.megusmporigins.entity.phantomfantasia.PsychosisBodyEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.BlockGrowFeatureEvent;
import net.neoforged.neoforge.event.level.block.CropGrowEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// A psicose do Mindless Dungeon: a dimensão megusmp_origins:backrooms (dimension, dimension_type, noise_settings e biome nos JSONs
// de data/megusmp_origins: o horário fica parado em 10500, fim de tarde; a ambiência em loop para quem está nela fica em
// MindlessDungeonClient) e
// as idas até ela. O mapa vem do mod e é montado pelo BackroomsMap. A mesma dimensão tem, longe dali, a praia dos mortos
// da Partícula de Deus (TheSeam, Repatriation): as regras de lá dentro (sem dano, sem quebrar nem usar itens) valem lá
// também.
// - O alvo deixa no mundo o corpo (PsychosisBodyEntity: paralisado, com a cara, a vida e o equipamento dele; leva dano
//   até 2 corações e nunca morre) e acorda no 0, 0 da dimensão, em pé no primeiro chão de baixo para cima (dentro do
//   mapa, não em cima do teto), com o inventário vazio (o dele fica guardado nele, salvo com o jogador).
// - Lá, fora do criativo (quem monta os mapas mexe em tudo), ninguém quebra, coloca nem usa blocos (nem portas, botões,
//   alavancas ou baús), não usa itens, não joga nem pega itens do chão e não mexe em entidades; nada machuca (quem cai
//   no vazio volta para a chegada). Nenhuma explosão quebra o mapa.
// - Acabado o tempo, ele volta para onde o corpo estiver, com a vida que o corpo tiver (e o fogo, se ele estiver
//   queimando) e com tudo o que tinha.
// - Saindo do jogo no meio (ou com o servidor desligando), ele volta do mesmo jeito ao entrar de novo.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Psychosis {
    public static final ResourceKey<Level> LEVEL =
            ResourceKey.create(Registries.DIMENSION, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "backrooms"));
    // Salvo no jogador: o inventário guardado, para onde ele volta e com quanta vida
    private static final String DATA_TAG = "megusmp_origins_psychosis";
    public static final int ARRIVAL_X = 0;
    public static final int ARRIVAL_Z = 0;
    // Chão de emergência (só enquanto o mapa não existe no 0, 0), logo abaixo do y 0
    private static final int FALLBACK_FLOOR_Y = -1;
    private static final int TICKET_REFRESH_TICKS = 20;
    private static final double VOID_MARGIN = 8.0;

    private record Trip(UUID caster, UUID body, long endsAt) {}

    // Só no servidor: quem está na psicose agora
    private static final Map<UUID, Trip> TRIPS = new HashMap<>();

    private Psychosis() {}

    // Vale nos dois lados (a dimensão é conhecida pelo cliente)
    public static boolean isBackrooms(Level level) {
        return level.dimension() == LEVEL;
    }

    // Na psicose, ou ainda com o inventário guardado por ela
    public static boolean isInPsychosis(ServerPlayer player) {
        return TRIPS.containsKey(player.getUUID()) || player.getPersistentData().contains(DATA_TAG)
                || isBackrooms(player.level());
    }

    // Numa psicose agora (ou com o inventário ainda guardado por ela): a volta é a dela
    public static boolean hasTrip(ServerPlayer player) {
        return TRIPS.containsKey(player.getUUID()) || player.getPersistentData().contains(DATA_TAG);
    }

    // O corpo some sozinho quando o dono não está mais na psicose (ver PsychosisBodyEntity)
    public static boolean isActiveBody(PsychosisBodyEntity body) {
        UUID owner = body.getOwnerUUID();
        Trip trip = owner == null ? null : TRIPS.get(owner);
        return trip != null && trip.body().equals(body.getUUID());
    }

    // ===== A ida =====

    static boolean send(ServerPlayer target, ServerPlayer caster, int ticks) {
        MinecraftServer server = target.server;
        ServerLevel backrooms = server.getLevel(LEVEL);
        if (backrooms == null) {
            MeguSMPOrigins.LOGGER.error("[MeguSMP Origins] Dimensão {} não carregou: confira os JSONs de dimension/dimension_type", LEVEL.location());
            return false;
        }
        target.closeContainer();
        target.stopRiding();
        target.stopFallFlying();
        if (target.isSleeping()) {
            target.stopSleeping();
        }

        ServerLevel from = target.serverLevel();
        PsychosisBodyEntity body = PsychosisBodyEntity.create(target);
        from.addFreshEntity(body);
        keepLoaded(from, body.blockPosition());

        CompoundTag data = new CompoundTag();
        data.put("Inventory", target.getInventory().save(new ListTag()));
        data.putString("Dimension", from.dimension().location().toString());
        savePlace(data, target.position(), target.getHealth());
        data.putFloat("YRot", target.getYRot());
        data.putFloat("XRot", target.getXRot());
        target.getPersistentData().put(DATA_TAG, data);
        target.getInventory().clearContent();

        TRIPS.put(target.getUUID(), new Trip(caster.getUUID(), body.getUUID(), server.overworld().getGameTime() + ticks));
        teleport(target, backrooms, findArrival(backrooms), target.getYRot(), 0);
        return true;
    }

    private static void savePlace(CompoundTag data, Vec3 pos, float health) {
        data.putDouble("X", pos.x);
        data.putDouble("Y", pos.y);
        data.putDouble("Z", pos.z);
        data.putFloat("Health", health);
    }

    // O chunk do corpo fica carregado enquanto o dono está fora (o mesmo ingresso que o vanilla usa nos portais, que
    // vence sozinho em 15s; renovado a cada segundo)
    private static void keepLoaded(ServerLevel level, BlockPos pos) {
        level.getChunkSource().addRegionTicket(TicketType.PORTAL, new ChunkPos(pos), 1, pos);
    }

    private static Vec3 findArrival(ServerLevel level) {
        return findArrival(level, ARRIVAL_X, ARRIVAL_Z);
    }

    // Em pé no primeiro chão de baixo para cima nessa coluna (o 0, 0 dos backrooms; a Repatriação usa a da praia), com
    // 2 blocos livres em cima (água conta como livre). Sem chão nenhum (o mapa ainda não foi colocado), põe ali um chão de
    // bedrock 3x3 em y = -1, como o do The Hollow
    public static Vec3 findArrival(ServerLevel level, int arrivalX, int arrivalZ) {
        Vec3 floor = findFloor(level, arrivalX, arrivalZ);
        if (floor != null) {
            return floor;
        }
        for (int x = arrivalX - 1; x <= arrivalX + 1; x++) {
            for (int z = arrivalZ - 1; z <= arrivalZ + 1; z++) {
                level.setBlock(new BlockPos(x, FALLBACK_FLOOR_Y, z), Blocks.BEDROCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        return new Vec3(arrivalX + 0.5, FALLBACK_FLOOR_Y + 1, arrivalZ + 0.5);
    }

    // O primeiro chão de baixo para cima nessa coluna com 2 blocos livres em cima, ou null se não houver
    @Nullable
    public static Vec3 findFloor(ServerLevel level, int x, int z) {
        for (int y = level.getMinBuildHeight() + 1; y + 1 < level.getMaxBuildHeight(); y++) {
            BlockPos floor = new BlockPos(x, y - 1, z);
            VoxelShape shape = level.getBlockState(floor).getCollisionShape(level, floor);
            if (!shape.isEmpty() && isFree(level, floor.above()) && isFree(level, floor.above(2))) {
                return new Vec3(x + 0.5, floor.getY() + shape.max(Direction.Axis.Y), z + 0.5);
            }
        }
        return null;
    }

    // Dá para ficar ali: sem colisão (ar, água, plantas...) e sem lava
    public static boolean isFree(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getCollisionShape(level, pos).isEmpty() && !state.getFluidState().is(FluidTags.LAVA);
    }

    private static void teleport(ServerPlayer player, ServerLevel level, Vec3 pos, float yRot, float xRot) {
        // Também de dentro do The Hollow, que só deixa sair para o Overworld
        TheHollow.leaveFreely(() -> player.teleportTo(level, pos.x, pos.y, pos.z, yRot, xRot));
        player.setDeltaMovement(Vec3.ZERO);
        player.hurtMarked = true;
        player.resetFallDistance();
    }

    // ===== O tempo lá =====

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (TRIPS.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        long now = server.overworld().getGameTime();
        for (Map.Entry<UUID, Trip> entry : List.copyOf(TRIPS.entrySet())) {
            ServerPlayer target = server.getPlayerList().getPlayer(entry.getKey());
            Trip trip = entry.getValue();
            if (target == null) {
                TRIPS.remove(entry.getKey());
            } else if (now >= trip.endsAt()) {
                bringBack(target);
            } else if (now % TICKET_REFRESH_TICKS == 0) {
                PsychosisBodyEntity body = body(originLevel(server, target.getPersistentData().getCompound(DATA_TAG)), trip);
                if (body != null) {
                    keepLoaded((ServerLevel) body.level(), body.blockPosition());
                }
            }
        }
    }

    @Nullable
    private static ServerLevel originLevel(MinecraftServer server, CompoundTag data) {
        ResourceLocation id = ResourceLocation.tryParse(data.getString("Dimension"));
        return id == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }

    @Nullable
    private static PsychosisBodyEntity body(@Nullable ServerLevel level, @Nullable Trip trip) {
        if (level == null || trip == null) {
            return null;
        }
        return level.getEntity(trip.body()) instanceof PsychosisBodyEntity body && body.isAlive() ? body : null;
    }

    // ===== A volta =====

    // De volta ao corpo (ou, sem ele, para onde estava ao sair), com a vida do corpo e tudo o que tinha
    static void bringBack(ServerPlayer player) {
        Trip trip = TRIPS.remove(player.getUUID());
        CompoundTag persistent = player.getPersistentData();
        if (!persistent.contains(DATA_TAG)) {
            return;
        }
        CompoundTag data = persistent.getCompound(DATA_TAG);
        MinecraftServer server = player.server;
        ServerLevel level = originLevel(server, data);
        Vec3 pos = new Vec3(data.getDouble("X"), data.getDouble("Y"), data.getDouble("Z"));
        float health = data.getFloat("Health");
        int fire = 0;
        if (level == null) {
            level = server.overworld();
            pos = Vec3.atBottomCenterOf(level.getSharedSpawnPos());
        }
        PsychosisBodyEntity body = body(level, trip);
        if (body != null) {
            pos = body.position();
            health = body.getHealth();
            fire = body.getRemainingFireTicks();
            body.discard();
        }

        // O que ele pegou por lá fica por lá (fora de lá, nada se perde)
        player.closeContainer();
        Inventory inventory = player.getInventory();
        boolean inBackrooms = isBackrooms(player.level());
        List<ItemStack> kept = new ArrayList<>();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.removeItemNoUpdate(slot);
            if (stack.isEmpty()) {
                continue;
            }
            if (inBackrooms) {
                player.drop(stack, false);
            } else {
                kept.add(stack);
            }
        }

        teleport(player, level, pos, data.getFloat("YRot"), data.getFloat("XRot"));
        // O inventário guardado volta: não conta como chegada proibida do Cristal de Ygvar
        YgvarRestriction.allowArrivals(player);
        inventory.load(data.getList("Inventory", Tag.TAG_COMPOUND));
        persistent.remove(DATA_TAG);
        for (ItemStack stack : kept) {
            inventory.placeItemBackInInventory(stack);
        }
        player.setHealth(Math.max(1.0f, Math.min(health, player.getMaxHealth())));
        if (fire > 0) {
            player.setRemainingFireTicks(fire);
        }

        level.sendParticles(ParticleTypes.WITCH, pos.x, pos.y + 1.0, pos.z, 20, 0.3, 0.6, 0.3, 0.05);
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 1.0f, 0.8f);
        player.displayClientMessage(Component.literal("Você recobrou a consciência").withStyle(ChatFormatting.GRAY), true);
        if (trip != null) {
            MindlessDungeon.onPsychosisOver(server, trip.caster());
        }
    }

    // Saindo do jogo (ou com o servidor desligando) na psicose: o lugar e a vida do corpo ficam salvos com ele, o corpo
    // some e, ao entrar de novo, ele volta (onLoggedIn). Desligando, a recarga do Phantom Fantasia não é mexida (as
    // recargas não passam de um mundo para o outro)
    private static void suspend(ServerPlayer player, boolean stopping) {
        Trip trip = TRIPS.remove(player.getUUID());
        if (trip == null) {
            return;
        }
        CompoundTag data = player.getPersistentData().getCompound(DATA_TAG);
        PsychosisBodyEntity body = body(originLevel(player.server, data), trip);
        if (body != null) {
            savePlace(data, body.position(), body.getHealth());
            body.discard();
        }
        if (!stopping) {
            MindlessDungeon.onPsychosisOver(player.server, trip.caster());
        }
    }

    // ===== As regras lá dentro =====

    // Fora do criativo e do espectador (quem monta o mapa pode mexer em tudo)
    private static boolean restricted(Player player) {
        return isBackrooms(player.level()) && !player.isCreative() && !player.isSpectator();
    }

    // Nada machuca lá dentro (o vazio e o /kill ainda passam, e são tratados abaixo)
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof Player player && restricted(player)
                && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setCanceled(true);
        }
    }

    // Nada mata quem está na psicose: o /kill só o traz de volta antes da hora (no próximo tick, fora do dano)
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && TRIPS.containsKey(player.getUUID())) {
            event.setCanceled(true);
            player.setHealth(1.0f);
            Trip trip = TRIPS.get(player.getUUID());
            TRIPS.put(player.getUUID(), new Trip(trip.caster(), trip.body(), 0));
        }
    }

    // Quem cai no vazio volta para a chegada
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player && restricted(player)
                && player.getY() < player.level().getMinBuildHeight() - VOID_MARGIN) {
            ServerLevel level = player.serverLevel();
            teleport(player, level, findArrival(level), player.getYRot(), player.getXRot());
        }
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (restricted(event.getPlayer())) {
            event.setCanceled(true);
        }
    }

    // Nos dois lados: nem começa a quebrar
    @SubscribeEvent
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (restricted(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getEntity() instanceof Player player && restricted(player)) {
            event.setCanceled(true);
        }
    }

    // Nos dois lados: nenhum bloco é usado (nem portas, alçapões, botões, alavancas, baús, placas...) e nenhum item é
    // usado em blocos, para o mapa ficar como foi montado
    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (restricted(event.getEntity())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    // Nada é jogado no mapa: o item volta para o inventário (se não couber, o que sobrar cai)
    @SubscribeEvent
    public static void onItemToss(ItemTossEvent event) {
        if (!restricted(event.getPlayer())) {
            return;
        }
        ItemStack stack = event.getEntity().getItem();
        event.getPlayer().getInventory().add(stack);
        if (stack.isEmpty()) {
            event.setCanceled(true);
        }
    }

    // Nem nada é pego do mapa
    @SubscribeEvent
    public static void onItemPickup(ItemEntityPickupEvent.Pre event) {
        if (restricted(event.getPlayer())) {
            event.setCanPickup(TriState.FALSE);
        }
    }

    // Mobs hostis não nascem sozinhos na dimensão (nem nos backrooms nem na praia dos mortos); os pacíficos continuam, e
    // os spawners que estiverem num mapa também
    @SubscribeEvent
    public static void onSpawnCheck(MobSpawnEvent.PositionCheck event) {
        Mob mob = event.getEntity();
        if (event.getSpawner() == null && isBackrooms(event.getLevel().getLevel())
                && (mob instanceof Enemy || mob.getType().getCategory() == MobCategory.MONSTER)) {
            event.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
        }
    }

    // Nada cresce sozinho na dimensão, para os mapas ficarem como foram montados: tudo que cresce pelo random tick
    // (algas, vinhas de caverna, plantações, cana, bambu, cactos...) passa por aqui. O farelo de osso continua valendo
    @SubscribeEvent
    public static void onCropGrow(CropGrowEvent.Pre event) {
        if (event.getLevel() instanceof Level level && isBackrooms(level)) {
            event.setResult(CropGrowEvent.Pre.Result.DO_NOT_GROW);
        }
    }

    // Nem mudas viram árvores, nem cogumelos e fungos viram gigantes
    @SubscribeEvent
    public static void onGrowFeature(BlockGrowFeatureEvent event) {
        if (event.getLevel() instanceof Level level && isBackrooms(level)) {
            event.setCanceled(true);
        }
    }

    // Nenhuma explosão quebra o mapa
    @SubscribeEvent
    public static void onExplosion(ExplosionEvent.Detonate event) {
        if (isBackrooms(event.getLevel())) {
            event.getAffectedBlocks().clear();
        }
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (restricted(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (restricted(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (restricted(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onAttackEntity(AttackEntityEvent event) {
        if (restricted(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    // ===== Saída, volta e desligamento =====

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            suspend(player, false);
        }
    }

    // Também cobre o servidor que caiu no meio: o inventário guardado continua salvo nele
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !TRIPS.containsKey(player.getUUID())
                && player.getPersistentData().contains(DATA_TAG)) {
            bringBack(player);
        }
    }

    // Os dados da entidade não passam para o corpo novo ao renascer: o inventário guardado passa aqui (por garantia,
    // já que ninguém morre na psicose)
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        CompoundTag old = event.getOriginal().getPersistentData();
        if (old.contains(DATA_TAG)) {
            event.getEntity().getPersistentData().put(DATA_TAG, old.getCompound(DATA_TAG).copy());
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (UUID id : List.copyOf(TRIPS.keySet())) {
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(id);
            if (player != null) {
                suspend(player, true);
            }
        }
        TRIPS.clear();
    }
}
