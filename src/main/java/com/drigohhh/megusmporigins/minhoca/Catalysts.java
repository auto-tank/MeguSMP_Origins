package com.drigohhh.megusmporigins.minhoca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.block.minhoca.CatalystBlock;
import com.drigohhh.megusmporigins.item.minhoca.CatalystItem;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.network.CatalystSyncPayload;
import com.drigohhh.megusmporigins.registry.minhoca.MinhocaRegistry;
import com.drigohhh.megusmporigins.skillclock.Cooldowns;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Os catalisadores espaciais no mundo: de quem é cada um, onde está e quando estabiliza. Fica salvo com o servidor (no
// Overworld), e não no bloco: assim dá para saber o alcance de todos sem carregar chunk nenhum.
// - Só a Minhoca Cósmica os coloca. Colocado, ele leva 2 min para se estabilizar e então liga.
// - Limite: 1; 2 no nível 10; 3 no nível 20; do nível 40 em diante, o nível dividido por 8, até 10. Passar do limite a faz
//   EXPLODIR (sem quebrar blocos). Se o nível cair depois, os que passam do limite ficam dormindo (os mais antigos valem).
// - Nada além de um jogador o quebra (explosão, fogo, lava, pistão...). Quebrado, o item cai ali. Se quem quebrou não foi a
//   dona, só depois de 1 min dá para colocar um de novo, e ela, se voava por causa dele, cai flutuando (SpatialForm).
// - No chão (quebrado, largado por ela ou caído quando ela morre), só a dona o pega; ele não some, não queima e, se ela não
//   o buscar em 1 min, ou se ele cair no void, volta para o inventário dela, mesmo de um chunk descarregado. Com ela fora
//   do jogo, morta ou sem espaço, ele espera.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Catalysts extends SavedData {
    private static final String NAME = "megusmp_origins_catalysts";
    public static final int STABILIZE_TICKS = 2 * 60 * 20;
    private static final int BROKEN_COOLDOWN_TICKS = 60 * 20;
    private static final int RETURN_TICKS = 60 * 20;
    private static final int HARD_LIMIT = 10;
    // Sem armadura é morte certa; com uma boa, dói muito
    private static final float EXPLOSION_POWER = 3.0f;

    public static final Cooldowns PLACE_COOLDOWN = new Cooldowns();

    public static final class Entry {
        final UUID owner;
        final ResourceKey<Level> dimension;
        final BlockPos pos;
        final CatalystTier tier;
        final long readyAt;
        // Já avisou que estabilizou (e acendeu o bloco)
        boolean announced;

        private Entry(UUID owner, ResourceKey<Level> dimension, BlockPos pos, CatalystTier tier, long readyAt, boolean announced) {
            this.owner = owner;
            this.dimension = dimension;
            this.pos = pos;
            this.tier = tier;
            this.readyAt = readyAt;
            this.announced = announced;
        }
    }

    // Um catalisador no chão, esperando a dona
    private static final class Loose {
        final UUID owner;
        final long returnAt;
        ItemStack stack;
        // Já soube que está sem espaço (não precisa ser salvo)
        boolean warned;

        private Loose(UUID owner, long returnAt, ItemStack stack) {
            this.owner = owner;
            this.returnAt = returnAt;
            this.stack = stack;
        }
    }

    // Na ordem em que foram colocados
    private final List<Entry> entries = new ArrayList<>();
    // Os que estão no chão, pelo id do item no mundo
    private final Map<UUID, Loose> loose = new HashMap<>();
    // Os devolvidos enquanto o chunk estava descarregado: o item ainda está salvo lá, e some quando o chunk carregar
    private final Set<UUID> returned = new HashSet<>();
    // O que cada dona já sabe (para mandar de novo só quando muda)
    private static final Map<UUID, CatalystSyncPayload> SENT = PlayerMemory.untilLogout();

    private Catalysts() {}

    private static Catalysts get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(Catalysts::new, Catalysts::load), NAME);
    }

    private static Catalysts load(CompoundTag tag, HolderLookup.Provider registries) {
        Catalysts data = new Catalysts();
        for (Tag item : tag.getList("catalysts", Tag.TAG_COMPOUND)) {
            CompoundTag saved = (CompoundTag) item;
            ResourceLocation dimension = ResourceLocation.tryParse(saved.getString("dimension"));
            if (dimension != null && saved.hasUUID("owner")) {
                data.entries.add(new Entry(saved.getUUID("owner"), ResourceKey.create(Registries.DIMENSION, dimension),
                        BlockPos.of(saved.getLong("pos")), CatalystTier.byIndex(saved.getInt("tier")),
                        saved.getLong("ready_at"), saved.getBoolean("announced")));
            }
        }
        for (Tag item : tag.getList("loose", Tag.TAG_COMPOUND)) {
            CompoundTag saved = (CompoundTag) item;
            ItemStack stack = ItemStack.parseOptional(registries, saved.getCompound("item"));
            if (!stack.isEmpty() && saved.hasUUID("id") && saved.hasUUID("owner")) {
                data.loose.put(saved.getUUID("id"), new Loose(saved.getUUID("owner"), saved.getLong("return_at"), stack));
            }
        }
        for (Tag id : tag.getList("returned", Tag.TAG_INT_ARRAY)) {
            data.returned.add(NbtUtils.loadUUID(id));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Entry entry : this.entries) {
            CompoundTag saved = new CompoundTag();
            saved.putUUID("owner", entry.owner);
            saved.putString("dimension", entry.dimension.location().toString());
            saved.putLong("pos", entry.pos.asLong());
            saved.putInt("tier", entry.tier.ordinal());
            saved.putLong("ready_at", entry.readyAt);
            saved.putBoolean("announced", entry.announced);
            list.add(saved);
        }
        tag.put("catalysts", list);
        ListTag ground = new ListTag();
        this.loose.forEach((id, item) -> {
            CompoundTag saved = new CompoundTag();
            saved.putUUID("id", id);
            saved.putUUID("owner", item.owner);
            saved.putLong("return_at", item.returnAt);
            saved.put("item", item.stack.save(registries));
            ground.add(saved);
        });
        tag.put("loose", ground);
        ListTag ghosts = new ListTag();
        this.returned.forEach(id -> ghosts.add(NbtUtils.createUUID(id)));
        tag.put("returned", ghosts);
        return tag;
    }

    // ===== Consultas =====

    public static int limit(Player player) {
        int stage = WormStage.of(player);
        if (stage >= WormStage.MAX) {
            return Math.min(HARD_LIMIT, player.experienceLevel / 8);
        }
        return stage >= 4 ? 3 : stage >= 2 ? 2 : 1;
    }

    private static List<Entry> of(MinecraftServer server, UUID owner) {
        return get(server).entries.stream().filter(entry -> entry.owner.equals(owner)).toList();
    }

    // Os que estão valendo agora: estáveis e dentro do limite
    static List<Entry> active(ServerPlayer owner) {
        long now = owner.server.overworld().getGameTime();
        return of(owner.server, owner.getUUID()).stream().limit(limit(owner)).filter(entry -> now >= entry.readyAt).toList();
    }

    static int radius(ServerPlayer owner, Entry entry) {
        return entry.tier.radius(WormStage.of(owner));
    }

    static boolean covers(ServerPlayer owner, Entry entry, Level level, ChunkPos chunk) {
        return entry.dimension == level.dimension()
                && new ChunkPos(entry.pos).getChessboardDistance(chunk) <= radius(owner, entry);
    }

    // A minhoca dentro do alcance de um catalisador dela
    static boolean inOwnRange(ServerPlayer player) {
        for (Entry entry : active(player)) {
            if (covers(player, entry, player.level(), player.chunkPosition())) {
                return true;
            }
        }
        return false;
    }

    // ===== Colocar =====

    // Chamado pelo CatalystItem antes de colocar: devolve se pode, e faz explodir quem passou do limite
    public static boolean mayPlace(ServerPlayer player, CatalystTier tier) {
        if (!CosmicWorm.isWorm(player)) {
            return refuse(player, Component.translatable("message.megusmp_origins.worm.catalyst_not_worm"));
        }
        if (WormStage.of(player) < tier.minStage) {
            return refuse(player, Component.translatable("message.megusmp_origins.worm.catalyst_level",
                    WormStage.level(tier.minStage)));
        }
        long left = PLACE_COOLDOWN.remaining(player);
        if (left > 0) {
            return refuse(player, Component.translatable("message.megusmp_origins.worm.catalyst_cooldown", (left + 19) / 20));
        }
        int limit = limit(player);
        if (of(player.server, player.getUUID()).size() >= limit) {
            player.displayClientMessage(Component.translatable("message.megusmp_origins.worm.catalyst_limit", limit)
                    .withStyle(ChatFormatting.RED), false);
            explode(player);
            return false;
        }
        return true;
    }

    // Sem "origem": o jogo nunca fere a origem de uma explosão, e aqui é ela quem explode. Os aliados saem ilesos
    private static void explode(ServerPlayer player) {
        player.serverLevel().explode(null, player.damageSources().explosion(player, player), new ExplosionDamageCalculator() {
            @Override
            public boolean shouldDamageEntity(Explosion explosion, Entity entity) {
                return entity == player || entity instanceof LivingEntity living && MediadorAllies.isHarmableFoe(player, living);
            }
        }, player.getX(), player.getY() + 0.5, player.getZ(), EXPLOSION_POWER, false, Level.ExplosionInteraction.NONE);
    }

    private static boolean refuse(ServerPlayer player, Component text) {
        player.displayClientMessage(text.copy().withStyle(ChatFormatting.RED), true);
        return false;
    }

    public static void onPlaced(ServerPlayer owner, BlockPos pos, CatalystTier tier) {
        Catalysts data = get(owner.server);
        data.entries.removeIf(entry -> entry.dimension == owner.level().dimension() && entry.pos.equals(pos));
        data.entries.add(new Entry(owner.getUUID(), owner.level().dimension(), pos.immutable(), tier,
                owner.server.overworld().getGameTime() + STABILIZE_TICKS, false));
        data.setDirty();
        owner.level().playSound(null, pos, MinhocaRegistry.CATALYST_PLACE.get(), SoundSource.BLOCKS, 1.0f, 1.0f);
        owner.displayClientMessage(Component.translatable("message.megusmp_origins.worm.catalyst_placed",
                of(owner.server, owner.getUUID()).size(), limit(owner)).withColor(WormForm.SPATIAL.color), true);
    }

    // ===== Sumir =====

    // O bloco saiu do mundo (CatalystBlock.onRemove). breaker = o jogador que o quebrou, se foi um
    public static void onRemoved(ServerLevel level, BlockPos pos, CatalystTier tier, @Nullable UUID owner, @Nullable UUID breaker) {
        Catalysts data = get(level.getServer());
        if (!data.entries.removeIf(entry -> entry.dimension == level.dimension() && entry.pos.equals(pos)) && owner == null) {
            return;
        }
        data.setDirty();
        level.playSound(null, pos, MinhocaRegistry.CATALYST_BREAK.get(), SoundSource.BLOCKS, 1.0f, 1.0f);
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, pos.getX() + 0.5, pos.getY() + 0.7, pos.getZ() + 0.5, 80,
                0.3, 0.5, 0.3, 0.3);
        ItemEntity item = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, new ItemStack(tier.item()));
        item.setDefaultPickUpDelay();
        claim(item, owner);
        level.addFreshEntity(item);
        if (owner == null || owner.equals(breaker)) {
            return;
        }
        PLACE_COOLDOWN.start(owner, level.getGameTime(), BROKEN_COOLDOWN_TICKS);
        ServerPlayer worm = level.getServer().getPlayerList().getPlayer(owner);
        if (worm != null) {
            worm.displayClientMessage(Component.translatable("message.megusmp_origins.worm.catalyst_broken",
                    pos.getX(), pos.getY(), pos.getZ()).withStyle(ChatFormatting.RED), false);
            SpatialForm.onCatalystBroken(worm);
        }
    }

    // Os que não existem mais no mundo (uma região apagada, um editor de mapas): esquecidos quando o chunk carrega, ou na
    // hora pelo comando de admin
    static int forgetMissing(ServerPlayer owner) {
        Catalysts data = get(owner.server);
        int before = data.entries.size();
        data.entries.removeIf(entry -> {
            ServerLevel level = owner.server.getLevel(entry.dimension);
            return entry.owner.equals(owner.getUUID()) && (level == null
                    || !(level.getBlockState(entry.pos).getBlock() instanceof CatalystBlock));
        });
        if (data.entries.size() != before) {
            data.setDirty();
        }
        return before - data.entries.size();
    }

    // ===== No chão =====

    // Só a dona o pega, e ele não some com o tempo
    public static void claim(ItemEntity item, @Nullable UUID owner) {
        item.setTarget(owner);
        item.setUnlimitedLifetime();
    }

    // Todo tick de um catalisador no chão (CatalystItem). Devolve se ele saiu do mundo agora
    public static boolean onGround(ServerLevel level, ItemEntity item, boolean inVoid) {
        UUID owner = item.getTarget();
        if (owner == null) {
            return false;
        }
        MinecraftServer server = level.getServer();
        Catalysts data = get(server);
        if (data.returned.remove(item.getUUID())) {
            data.setDirty();
            item.discard();
            return true;
        }
        Loose entry = data.loose.get(item.getUUID());
        if (entry == null) {
            entry = new Loose(owner, server.overworld().getGameTime() + RETURN_TICKS, item.getItem().copy());
            data.loose.put(item.getUUID(), entry);
            data.setDirty();
        } else if (entry.stack.getCount() != item.getItem().getCount()) {
            entry.stack = item.getItem().copy();
            data.setDirty();
        }
        return inVoid && data.giveBack(server, item.getUUID(), entry, "message.megusmp_origins.worm.catalyst_void");
    }

    // De volta ao inventário da dona. Falso = ela não pode receber agora, e ele continua onde está
    private boolean giveBack(MinecraftServer server, UUID id, Loose entry, String message) {
        ServerPlayer owner = server.getPlayerList().getPlayer(entry.owner);
        if (owner == null || !owner.isAlive()) {
            return false;
        }
        if (!hasRoom(owner.getInventory(), entry.stack)) {
            if (!entry.warned) {
                entry.warned = true;
                owner.displayClientMessage(Component.translatable("message.megusmp_origins.worm.catalyst_full")
                        .withStyle(ChatFormatting.RED), false);
            }
            return false;
        }
        this.loose.remove(id);
        Entity item = find(server, id);
        if (item == null) {
            this.returned.add(id);
        } else {
            ((ServerLevel) item.level()).sendParticles(ParticleTypes.REVERSE_PORTAL, item.getX(), item.getY() + 0.3, item.getZ(),
                    30, 0.15, 0.2, 0.15, 0.1);
            item.discard();
        }
        this.setDirty();
        owner.getInventory().add(entry.stack.copy());
        owner.playNotifySound(SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.4f, 1.0f);
        owner.displayClientMessage(Component.translatable(message).withColor(WormForm.SPATIAL.color), true);
        return true;
    }

    // Cabe inteiro (o que está num chunk descarregado não pode voltar pela metade)
    private static boolean hasRoom(Inventory inventory, ItemStack stack) {
        int slot = inventory.getSlotWithRemainingSpace(stack);
        return inventory.getFreeSlot() >= 0
                || slot >= 0 && inventory.getItem(slot).getCount() + stack.getCount() <= stack.getMaxStackSize();
    }

    @Nullable
    private static Entity find(MinecraftServer server, UUID id) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(id);
            if (entity != null) {
                return entity;
            }
        }
        return null;
    }

    // Morta, o que ela carregava cai como dela (por último: outro mod pode guardar os itens num túmulo)
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeathDrops(LivingDropsEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && CosmicWorm.isWorm(player)) {
            for (ItemEntity item : event.getDrops()) {
                if (item.getItem().getItem() instanceof CatalystItem) {
                    claim(item, player.getUUID());
                }
            }
        }
    }

    // O chunk carregou com um que já foi devolvido
    @SubscribeEvent
    public static void onItemJoin(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof ItemEntity item
                && item.getItem().getItem() instanceof CatalystItem) {
            Catalysts data = get(level.getServer());
            if (data.returned.remove(item.getUUID())) {
                data.setDirty();
                event.setCanceled(true);
            }
        }
    }

    // Pego ou destruído: não há mais o que devolver (um chunk que só descarregou não conta)
    @SubscribeEvent
    public static void onItemLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof ItemEntity item
                && item.getRemovalReason() != null && item.getRemovalReason().shouldDestroy()) {
            Catalysts data = get(level.getServer());
            if (data.loose.remove(item.getUUID()) != null) {
                data.setDirty();
            }
        }
    }

    // ===== A cada segundo =====

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % 20 != 0) {
            return;
        }
        Catalysts data = get(server);
        long now = server.overworld().getGameTime();
        boolean changed = data.entries.removeIf(entry -> {
            ServerLevel level = server.getLevel(entry.dimension);
            return level != null && level.isLoaded(entry.pos)
                    && !(level.getBlockState(entry.pos).getBlock() instanceof CatalystBlock);
        });
        for (Entry entry : data.entries) {
            ServerLevel level = server.getLevel(entry.dimension);
            if (now < entry.readyAt || entry.announced) {
                continue;
            }
            entry.announced = true;
            changed = true;
            ServerPlayer owner = server.getPlayerList().getPlayer(entry.owner);
            if (owner != null) {
                owner.displayClientMessage(Component.translatable("message.megusmp_origins.worm.catalyst_ready",
                        entry.pos.getX(), entry.pos.getY(), entry.pos.getZ()).withColor(WormForm.SPATIAL.color), false);
            }
            if (level != null && level.isLoaded(entry.pos)) {
                light(level, entry.pos);
            }
        }
        if (changed) {
            data.setDirty();
        }
        for (Map.Entry<UUID, Loose> item : List.copyOf(data.loose.entrySet())) {
            if (now >= item.getValue().returnAt) {
                data.giveBack(server, item.getKey(), item.getValue(), "message.megusmp_origins.worm.catalyst_returned");
            }
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            sync(player);
        }
    }

    // Estabilizou: o cristal acende. Se o chunk estava descarregado, quem acende é o próprio bloco (CatalystBlockEntity)
    public static void light(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof CatalystBlock && !state.getValue(CatalystBlock.ACTIVE)) {
            level.setBlock(pos, state.setValue(CatalystBlock.ACTIVE, true), 3);
            level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1.0f, 1.4f);
        }
    }

    public static boolean isReady(ServerLevel level, BlockPos pos) {
        long now = level.getServer().overworld().getGameTime();
        for (Entry entry : get(level.getServer()).entries) {
            if (entry.dimension == level.dimension() && entry.pos.equals(pos)) {
                return now >= entry.readyAt;
            }
        }
        return false;
    }

    // ===== A dona vê o alcance (client/CatalystRange) =====

    private static void sync(ServerPlayer player) {
        CatalystSyncPayload last = SENT.get(player.getUUID());
        if (!CosmicWorm.isWorm(player) && last == null) {
            return;
        }
        List<CatalystSyncPayload.Shown> shown = new ArrayList<>();
        if (CosmicWorm.isWorm(player)) {
            List<Entry> active = active(player);
            for (Entry entry : of(player.server, player.getUUID())) {
                shown.add(new CatalystSyncPayload.Shown(entry.dimension.location(), entry.pos, radius(player, entry),
                        entry.readyAt, active.contains(entry)));
            }
        }
        CatalystSyncPayload payload = new CatalystSyncPayload(shown);
        if (payload.equals(last) || last == null && shown.isEmpty()) {
            return;
        }
        SENT.put(player.getUUID(), payload);
        PacketDistributor.sendToPlayer(player, payload);
    }

    // Ao entrar no jogo o cliente não sabe de nenhum; entre dimensões ele continua sabendo (a lista diz de qual é cada um)
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        SENT.remove(event.getEntity().getUUID());
    }
}
