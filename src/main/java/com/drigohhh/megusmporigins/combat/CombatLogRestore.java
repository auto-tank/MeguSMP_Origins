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
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// O restore de quem morreu por combat log (InCombat). Na morte, o corpo que o mod Corpse cria é anotado (salvo com o
// mundo). /megusmp_origins_restore <jogador> (admin, com o jogador online) devolve ao inventário dele só o que ainda estiver
// nesses corpos e os apaga, então nada duplica: o que ele já pegou de volta fica com ele, e um corpo já esvaziado (que
// o Corpse some sozinho) não devolve nada. Os itens saem do próprio Corpse, que joga tudo no chão quando o corpo some:
// eles são pegos antes de cair (como os drops na Possessão do Fantasma), sem depender do mod.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class CombatLogRestore {
    // O corpo do mod Corpse (pelo nome da entidade, sem depender do mod)
    private static final ResourceLocation CORPSE = ResourceLocation.fromNamespaceAndPath("corpse", "corpse");
    // Tempo para as entidades do chunk do corpo carregarem antes de desistir
    private static final int FIND_TICKS = 5 * 20;

    private record Corpse(UUID id, ResourceKey<Level> dimension, BlockPos pos) {}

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
        if (corpses.isEmpty()) {
            source.sendFailure(Component.literal(target.getGameProfile().getName() + " não tem mortes por combat log para restaurar"));
            return 0;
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
            source.sendFailure(Component.literal("O corpo de " + name + " já estava vazio"));
            return;
        }
        int total = count;
        source.sendSuccess(() -> Component.literal("Devolvidos " + total + " itens a " + name), true);
        target.displayClientMessage(Component.literal("Seus itens da morte por combat log foram devolvidos")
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
            return tag;
        }
    }
}
