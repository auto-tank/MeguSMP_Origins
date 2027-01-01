package com.drigohhh.megusmporigins.combat;

import com.drigohhh.megusmporigins.ygvar.YgvarRestriction;
import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// O restore de quem morreu por combat log (InCombat). Na morte, o corpo que o mod Corpse cria é anotado (salvo com o
// mundo). /megusmp_origins_restore <jogador> (admin, com o jogador online) devolve ao inventário dele só o que ainda estiver
// nesses corpos e os apaga, então nada duplica: o que ele já pegou de volta fica com ele, e um corpo já esvaziado (que
// o Corpse some sozinho) não devolve nada. Os itens saem do próprio Corpse, que joga tudo no chão quando o corpo some:
// eles são pegos antes de cair (como os drops na Possessão do Fantasma), sem depender do mod.
// Mortes por cair no void também são restauradas: ali o corpo some (nasce abaixo do fundo do mundo e o vanilla o apaga
// no primeiro tick), mas o Corpse guarda a morte no histórico dele (world/deaths/<jogador>/<morte>.dat, NBT vanilla).
// Na morte só a hora é anotada; o restore acha no histórico a morte com a hora mais perto (até MATCH_MILLIS de
// diferença) e devolve os itens dela (inventário, armadura, segunda mão e os itens extras), uma vez só.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class CombatLogRestore {
    // O corpo do mod Corpse (pelo nome da entidade, sem depender do mod)
    public static final ResourceLocation CORPSE = ResourceLocation.fromNamespaceAndPath("corpse", "corpse");
    // Tempo para as entidades do chunk do corpo carregarem antes de desistir
    private static final int FIND_TICKS = 5 * 20;
    // Diferença máxima entre a hora anotada na morte no void e a do histórico do Corpse (ele anota logo depois)
    private static final long MATCH_MILLIS = 10_000L;

    private record Corpse(UUID id, ResourceKey<Level> dimension, BlockPos pos) {}

    // Uma morte por cair no void: a hora (System.currentTimeMillis, como o Corpse anota) e onde
    private record VoidDeath(long time, ResourceKey<Level> dimension, BlockPos pos) {}

    private static final class Pending {
        final UUID target;
        final Corpse corpse;
        final CommandSourceStack source;
        int ticksLeft = FIND_TICKS;

        Pending(UUID target, Corpse corpse, CommandSourceStack source) {
            this.target = target;
            this.corpse = corpse;
            this.source = source;
        }
    }

    // Durante a morte por combat log: de quem é o corpo que aparecer, e o corpo
    @Nullable
    private static ServerPlayer dying;
    @Nullable
    private static Corpse dyingCorpse;
    // Durante o restore: os itens que o corpo solta ao sumir
    @Nullable
    private static List<ItemStack> capturing;
    private static final List<Pending> PENDING = new ArrayList<>();

    private CombatLogRestore() {}

    // A morte por combat log (death) acontece aqui dentro, para o corpo que ela criar ficar anotado
    static void recordCorpse(ServerPlayer player, Runnable death) {
        dying = player;
        dyingCorpse = null;
        try {
            death.run();
        } finally {
            dying = null;
        }
        if (dyingCorpse != null) {
            records(player.server).add(player.getUUID(), dyingCorpse);
            dyingCorpse = null;
        }
    }

    // Um corpo foi levado para outro lugar (o fim do Hollow Break o devolve com o dono): se era de um combat log, anota
    // onde ele está agora, para o restore ainda o achar
    public static void onCorpseMoved(MinecraftServer server, Entity entity) {
        Records records = records(server);
        for (List<Corpse> corpses : records.byPlayer.values()) {
            for (int i = 0; i < corpses.size(); i++) {
                if (corpses.get(i).id().equals(entity.getUUID())) {
                    corpses.set(i, new Corpse(entity.getUUID(), entity.level().dimension(), entity.blockPosition()));
                    records.setDirty();
                }
            }
        }
    }

    // Itens que viram outra entidade ao cair (SpectralOrbItem) precisam continuar itens vanilla para serem pegos aqui
    public static boolean isCapturing() {
        return capturing != null;
    }

    // HIGHEST: os itens do corpo são pegos antes de qualquer outro mod mexer neles
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onItemDropped(EntityJoinLevelEvent event) {
        if (capturing != null && event.getEntity() instanceof ItemEntity item) {
            capturing.add(item.getItem().copy());
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onCorpseCreated(EntityJoinLevelEvent event) {
        Entity entity = event.getEntity();
        if (dying != null && !event.loadedFromDisk() && CORPSE.equals(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()))) {
            dyingCorpse = new Corpse(entity.getUUID(), event.getLevel().dimension(), entity.blockPosition());
        }
    }

    // LOWEST: só a morte de verdade (um totem, o PlayerRevive ou outro mod que a cancelou antes não conta)
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onVoidDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getSource().is(DamageTypes.FELL_OUT_OF_WORLD)) {
            records(player.server).addVoid(player.getUUID(),
                    new VoidDeath(System.currentTimeMillis(), player.level().dimension(), player.blockPosition()));
        }
    }

    // ===== /megusmp_origins_restore =====

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_restore")
                .requires(source -> source.hasPermission(2))
                .then(Commands.argument("player", EntityArgument.player())
                        .executes(ctx -> restore(ctx.getSource(), EntityArgument.getPlayer(ctx, "player")))));
    }

    private static int restore(CommandSourceStack source, ServerPlayer target) {
        List<Corpse> corpses = records(source.getServer()).take(target.getUUID());
        List<VoidDeath> voidDeaths = records(source.getServer()).takeVoid(target.getUUID());
        if (corpses.isEmpty() && voidDeaths.isEmpty()) {
            source.sendFailure(Component.literal(target.getGameProfile().getName()
                    + " não tem mortes por combat log nem no void para restaurar"));
            return 0;
        }
        if (!voidDeaths.isEmpty()) {
            restoreVoidDeaths(source, target, voidDeaths);
        }
        if (corpses.isEmpty()) {
            return 1;
        }
        for (Corpse corpse : corpses) {
            ServerLevel level = source.getServer().getLevel(corpse.dimension());
            if (level == null) {
                continue;
            }
            // Carrega o chunk do corpo (o ticket some sozinho depois de 15s)
            level.getChunkSource().addRegionTicket(TicketType.PORTAL, new ChunkPos(corpse.pos()), 1, corpse.pos());
            PENDING.add(new Pending(target.getUUID(), corpse, source));
        }
        source.sendSuccess(() -> Component.literal("Procurando " + corpses.size() + " corpo(s) de "
                + target.getGameProfile().getName() + "..."), true);
        return 1;
    }

    // As entidades do chunk carregam alguns ticks depois do chunk: cada corpo é procurado por até 5s
    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (PENDING.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        for (Iterator<Pending> it = PENDING.iterator(); it.hasNext(); ) {
            Pending pending = it.next();
            ServerLevel level = server.getLevel(pending.corpse.dimension());
            Entity corpse = level == null ? null : level.getEntity(pending.corpse.id());
            if (corpse == null) {
                if (--pending.ticksLeft <= 0) {
                    it.remove();
                    pending.source.sendFailure(Component.literal("Um corpo em " + pending.corpse.pos().toShortString()
                            + " não existe mais (já foi esvaziado ou sumiu)"));
                }
                continue;
            }
            it.remove();
            ServerPlayer target = server.getPlayerList().getPlayer(pending.target);
            if (target == null) {
                // Ninguém para receber: o corpo fica onde está e volta para a lista
                records(server).add(pending.target, pending.corpse);
                pending.source.sendFailure(Component.literal("O jogador saiu do jogo: o corpo continua guardado para depois"));
                continue;
            }
            give(target, takeItems(corpse), pending.source);
        }
    }

    // ===== Mortes no void: pelo histórico do Corpse =====

    private static void restoreVoidDeaths(CommandSourceStack source, ServerPlayer target, List<VoidDeath> deaths) {
        MinecraftServer server = source.getServer();
        String name = target.getGameProfile().getName();
        List<CompoundTag> history = history(server, target.getUUID());
        Set<CompoundTag> used = new HashSet<>();
        for (VoidDeath death : deaths) {
            CompoundTag match = closest(history, used, death.time());
            if (match == null) {
                source.sendFailure(Component.literal("A morte no void de " + name + " em " + death.pos().toShortString()
                        + " não está no histórico do Corpse"));
                continue;
            }
            used.add(match);
            give(target, items(server, match), source);
        }
    }

    // As mortes do jogador no histórico do Corpse (sem o mod ou sem a pasta, nenhuma)
    private static List<CompoundTag> history(MinecraftServer server, UUID player) {
        Path folder = server.getWorldPath(LevelResource.ROOT).resolve("deaths").resolve(player.toString());
        List<CompoundTag> deaths = new ArrayList<>();
        if (!Files.isDirectory(folder)) {
            return deaths;
        }
        try (var files = Files.list(folder)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                if (!file.getFileName().toString().endsWith(".dat")) {
                    continue;
                }
                try {
                    CompoundTag tag = NbtIo.read(file);
                    if (tag != null) {
                        deaths.add(tag);
                    }
                } catch (IOException e) {
                    MeguSMPOrigins.LOGGER.warn("[MeguSMP Origins] não deu para ler a morte {} do Corpse", file, e);
                }
            }
        } catch (IOException e) {
            MeguSMPOrigins.LOGGER.warn("[MeguSMP Origins] não deu para ler o histórico do Corpse de {}", player, e);
        }
        return deaths;
    }

    @Nullable
    private static CompoundTag closest(List<CompoundTag> history, Set<CompoundTag> used, long time) {
        CompoundTag best = null;
        long bestDiff = MATCH_MILLIS + 1;
        for (CompoundTag death : history) {
            long diff = Math.abs(death.getLong("Timestamp") - time);
            if (diff < bestDiff && !used.contains(death)) {
                bestDiff = diff;
                best = death;
            }
        }
        return best;
    }

    // Os itens de uma morte do histórico, como o corpo do Corpse os teria (a lista "Equipment" é só o desenho do corpo)
    private static List<ItemStack> items(MinecraftServer server, CompoundTag death) {
        List<ItemStack> items = new ArrayList<>();
        for (String list : new String[]{"MainInventory", "ArmorInventory", "OffHandInventory", "Items"}) {
            for (Tag entry : death.getList(list, Tag.TAG_COMPOUND)) {
                ItemStack stack = ItemStack.parseOptional(server.registryAccess(), (CompoundTag) entry);
                if (!stack.isEmpty()) {
                    items.add(stack);
                }
            }
        }
        return items;
    }

    // Apaga o corpo pegando o que ele joga no chão
    private static List<ItemStack> takeItems(Entity corpse) {
        List<ItemStack> items = new ArrayList<>();
        capturing = items;
        try {
            corpse.discard();
        } finally {
            capturing = null;
        }
        return items;
    }

    private static void give(ServerPlayer target, List<ItemStack> items, CommandSourceStack source) {
        // Volta o que era dele: não conta como chegada proibida do Cristal de Ygvar
        YgvarRestriction.allowArrivals(target);
        int count = 0;
        for (ItemStack stack : items) {
            count += stack.getCount();
            // O que não couber cai aos pés dele
            target.getInventory().placeItemBackInInventory(stack);
        }
        String name = target.getGameProfile().getName();
        if (count == 0) {
            source.sendFailure(Component.literal("A morte de " + name + " não tinha itens para devolver"));
            return;
        }
        int total = count;
        source.sendSuccess(() -> Component.literal("Devolvidos " + total + " itens a " + name), true);
        target.displayClientMessage(Component.literal("Os itens da sua morte foram devolvidos")
                .withStyle(ChatFormatting.GREEN), false);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        // Os que ainda estavam sendo procurados voltam para a lista
        for (Pending pending : PENDING) {
            records(event.getServer()).add(pending.target, pending.corpse);
        }
        PENDING.clear();
    }

    // ===== Os corpos anotados (salvos com o mundo) =====

    private static Records records(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(Records.FACTORY, Records.NAME);
    }

    private static final class Records extends SavedData {
        static final String NAME = MeguSMPOrigins.MODID + "_combat_log";
        static final SavedData.Factory<Records> FACTORY = new SavedData.Factory<>(Records::new, Records::load, null);

        private final Map<UUID, List<Corpse>> byPlayer = new HashMap<>();
        private final Map<UUID, List<VoidDeath>> voidByPlayer = new HashMap<>();

        void addVoid(UUID player, VoidDeath death) {
            voidByPlayer.computeIfAbsent(player, id -> new ArrayList<>()).add(death);
            setDirty();
        }

        List<VoidDeath> takeVoid(UUID player) {
            List<VoidDeath> deaths = voidByPlayer.remove(player);
            if (deaths == null) {
                return List.of();
            }
            setDirty();
            return deaths;
        }

        void add(UUID player, Corpse corpse) {
            byPlayer.computeIfAbsent(player, id -> new ArrayList<>()).add(corpse);
            setDirty();
        }

        List<Corpse> take(UUID player) {
            List<Corpse> corpses = byPlayer.remove(player);
            if (corpses == null) {
                return List.of();
            }
            setDirty();
            return corpses;
        }

        static Records load(CompoundTag tag, HolderLookup.Provider registries) {
            Records records = new Records();
            CompoundTag players = tag.getCompound("players");
            for (String key : players.getAllKeys()) {
                List<Corpse> corpses = new ArrayList<>();
                for (Tag entry : players.getList(key, Tag.TAG_COMPOUND)) {
                    CompoundTag corpse = (CompoundTag) entry;
                    ResourceLocation dimension = ResourceLocation.tryParse(corpse.getString("dimension"));
                    if (dimension != null) {
                        corpses.add(new Corpse(corpse.getUUID("id"), ResourceKey.create(Registries.DIMENSION, dimension),
                                BlockPos.of(corpse.getLong("pos"))));
                    }
                }
                records.byPlayer.put(UUID.fromString(key), corpses);
            }
            CompoundTag voidPlayers = tag.getCompound("void");
            for (String key : voidPlayers.getAllKeys()) {
                List<VoidDeath> deaths = new ArrayList<>();
                for (Tag entry : voidPlayers.getList(key, Tag.TAG_COMPOUND)) {
                    CompoundTag death = (CompoundTag) entry;
                    ResourceLocation dimension = ResourceLocation.tryParse(death.getString("dimension"));
                    if (dimension != null) {
                        deaths.add(new VoidDeath(death.getLong("time"), ResourceKey.create(Registries.DIMENSION, dimension),
                                BlockPos.of(death.getLong("pos"))));
                    }
                }
                records.voidByPlayer.put(UUID.fromString(key), deaths);
            }
            return records;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            CompoundTag players = new CompoundTag();
            byPlayer.forEach((player, corpses) -> {
                ListTag list = new ListTag();
                for (Corpse corpse : corpses) {
                    CompoundTag entry = new CompoundTag();
                    entry.putUUID("id", corpse.id());
                    entry.putString("dimension", corpse.dimension().location().toString());
                    entry.putLong("pos", corpse.pos().asLong());
                    list.add(entry);
                }
                players.put(player.toString(), list);
            });
            tag.put("players", players);
            CompoundTag voidPlayers = new CompoundTag();
            voidByPlayer.forEach((player, deaths) -> {
                ListTag list = new ListTag();
                for (VoidDeath death : deaths) {
                    CompoundTag entry = new CompoundTag();
                    entry.putLong("time", death.time());
                    entry.putString("dimension", death.dimension().location().toString());
                    entry.putLong("pos", death.pos().asLong());
                    list.add(entry);
                }
                voidPlayers.put(player.toString(), list);
            });
            tag.put("void", voidPlayers);
            return tag;
        }
    }
}
