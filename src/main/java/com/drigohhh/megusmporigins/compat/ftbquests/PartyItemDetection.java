package com.drigohhh.megusmporigins.compat.ftbquests;

import dev.architectury.event.EventResult;
import dev.ftb.mods.ftbquests.events.ObjectCompletedEvent;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.task.Task;
import dev.ftb.mods.ftbquests.util.PlayerInventorySummary;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.api.Team;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerListener;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// As tarefas de item (ter, craftar, fundir) de quem está numa party: a detecção do FTB Quests (FTBQuestsInventoryListener)
// busca os dados pelo ID da party, que não tem mais progresso, então esta repete a dela com os dados do jogador. Fora de
// uma party, a do FTB Quests já acha os dados certos e esta não faz nada.
public final class PartyItemDetection {
    private static final int MAX_DELAY = 200;

    // Jogador -> tick do servidor em que o inventário dele será conferido
    private static final Map<UUID, Integer> PENDING = new HashMap<>();

    private PartyItemDetection() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.ItemCraftedEvent event) -> onItemMade(event.getEntity(), event.getCrafting()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.ItemSmeltedEvent event) -> onItemMade(event.getEntity(), event.getSmelting()));
        NeoForge.EVENT_BUS.addListener((PlayerContainerEvent.Open event) -> {
            if (event.getEntity() instanceof ServerPlayer player && !(event.getContainer() instanceof InventoryMenu)) {
                listen(player, event.getContainer());
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.Clone event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                listen(player, player.inventoryMenu);
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> PENDING.clear());

        // Uma tarefa concluída pode liberar outra cujo item já está no inventário
        ObjectCompletedEvent.TASK.register(event -> {
            event.getOnlineMembers().forEach(player -> schedule(player, 1));
            return EventResult.pass();
        });
    }

    static void listen(ServerPlayer player, AbstractContainerMenu menu) {
        if (!(player instanceof FakePlayer)) {
            menu.addSlotListener(new Listener(player));
        }
    }

    private static boolean isInParty(ServerPlayer player) {
        return FTBTeamsAPI.api().isManagerLoaded()
                && FTBTeamsAPI.api().getManager().getTeamForPlayer(player).filter(Team::isPartyTeam).isPresent();
    }

    private static void schedule(ServerPlayer player, int delay) {
        if (isInParty(player)) {
            PENDING.putIfAbsent(player.getUUID(), player.server.getTickCount() + delay);
        }
    }

    private static void tick(MinecraftServer server) {
        if (PENDING.isEmpty()) {
            return;
        }
        int now = server.getTickCount();
        List<UUID> due = PENDING.entrySet().stream().filter(entry -> now >= entry.getValue()).map(Map.Entry::getKey).toList();
        for (UUID id : due) {
            // Antes de conferir: uma tarefa concluída agora marca outra conferência
            PENDING.remove(id);
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) {
                detect(player, ItemStack.EMPTY);
            }
        }
    }

    private static void onItemMade(Player entity, ItemStack made) {
        if (entity instanceof ServerPlayer player && !(player instanceof FakePlayer) && !made.isEmpty()) {
            detect(player, made);
        }
    }

    // made: o item que acabou de ser feito (vazio: confere o inventário)
    private static void detect(ServerPlayer player, ItemStack made) {
        if (!(ServerQuestFile.INSTANCE instanceof PersonalQuestFile file) || !isInParty(player)) {
            return;
        }
        List<Task> tasks = made.isEmpty() ? file.getSubmitTasks() : file.getCraftingTasks();
        if (tasks.isEmpty()) {
            return;
        }
        file.getTeamData(player).filter(data -> !data.isLocked()).ifPresent(data -> file.withPlayerContext(player, () -> {
            PlayerInventorySummary.build(player);
            for (Task task : tasks) {
                if (data.canStartTasks(task.getQuest())) {
                    task.submitTask(data, player, made);
                }
            }
        }));
    }

    private record Listener(ServerPlayer player) implements ContainerListener {
        @Override
        public void slotChanged(AbstractContainerMenu menu, int index, ItemStack stack) {
            if (stack.isEmpty() || menu.getSlot(index).container != player.getInventory() || ServerQuestFile.INSTANCE == null) {
                return;
            }
            // Só o inventário principal e a hotbar, como o FTB Quests (o NBT das armaduras muda o tempo todo)
            int slot = menu.getSlot(index).getContainerSlot();
            if (slot >= 0 && slot < player.getInventory().items.size()) {
                schedule(player, Math.clamp(ServerQuestFile.INSTANCE.getDetectionDelay(), 1, MAX_DELAY));
            }
        }

        @Override
        public void dataChanged(AbstractContainerMenu menu, int index, int value) {}
    }
}
