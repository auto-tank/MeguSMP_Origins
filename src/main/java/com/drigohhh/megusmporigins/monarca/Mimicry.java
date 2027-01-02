package com.drigohhh.megusmporigins.monarca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.item.monarca.MimicryItem;
import com.drigohhh.megusmporigins.network.MimicrySyncPayload;
import com.drigohhh.megusmporigins.registry.monarca.MonarcaRegistry;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import com.drigohhh.megusmporigins.util.Soulbound;
import com.drigohhh.megusmporigins.util.WeaponStash;
import com.drigohhh.megusmporigins.util.WeaponUpgrades;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DecoratedPotBlock;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.GrindstoneEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingSwapItemsEvent;
import net.neoforged.neoforge.event.entity.player.AnvilRepairEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Mimicry, a espada do Spectral Mist (SpectralMist): só existe enquanto o Monarca Evoluído está na forma, no mesmo
// esquema da Yamato e da Arayashiki:
// - Espaço exclusivo, ao lado da hotbar e na tela do inventário (MimicryClient, só à vista na forma): ela só é um item na
//   mão. Entrar na forma já a saca; o clique no espaço, ou a tecla 4 com ela guardada, saca de novo. Guarda sozinha ao
//   trocar de espaço na hotbar ou abrir um baú ou outro menu, e aparece nas costas (MimicryBackLayer).
// - O item que estava no espaço da hotbar fica num attachment (MIMICRY_STASH) e volta quando ela é guardada.
// - Bigorna e pedra de amolar: encantamentos de espada, salvos com o jogador (MIMICRY_TEMPLATE) para as próximas formas.
// - Não pode ser largada, ir para baú, mochila ou bundle, nem trocar de mão.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Mimicry {
    private static final int SYNC_TICKS = 10;

    // Só no servidor: o espaço da hotbar em que ela foi sacada, quem abriu uma bigorna ou pedra de amolar com ela na mão
    // e a última espada mandada ao cliente
    private static final Map<UUID, Integer> DRAWN = PlayerMemory.untilServerStops();
    private static final Set<UUID> UPGRADING = new HashSet<>();
    private static final Map<UUID, ItemStack> SYNCED = PlayerMemory.untilLogout();

    private Mimicry() {}

    // ===== API =====

    public static boolean isDrawn(Player player) {
        return player.getMainHandItem().getItem() instanceof MimicryItem;
    }

    // Com a bigorna ou a pedra de amolar aberta: o tempo da forma para (SpectralMist)
    static boolean isUpgrading(Player player) {
        return UPGRADING.contains(player.getUUID());
    }

    // Só existe na mão do dono, no espaço em que foi sacada (ou em qualquer lugar com a bigorna ou a pedra de amolar)
    public static boolean isValidHere(ServerPlayer player, ItemStack stack, int slot) {
        if (!SpectralMist.isActive(player)) {
            return false;
        }
        if (isUpgrading(player)) {
            return true;
        }
        Integer drawnSlot = DRAWN.get(player.getUUID());
        Inventory inventory = player.getInventory();
        return drawnSlot != null && drawnSlot == slot && slot < inventory.items.size() && inventory.items.get(slot) == stack;
    }

    public static boolean canMoveWithMouse(Player player) {
        return WeaponUpgrades.isUpgradeMenu(player.containerMenu);
    }

    // A Mimicry do dono como ela está (a da bigorna, ou a nova)
    private static ItemStack createBlade(Player player) {
        ItemStack template = player.getData(MonarcaRegistry.MIMICRY_TEMPLATE);
        return template.isEmpty() ? new ItemStack(MonarcaRegistry.MIMICRY.get()) : template.copyWithCount(1);
    }

    // ===== Sacar e guardar =====

    // O clique no espaço exclusivo na tela do inventário, ou a tecla 4 com ela guardada
    public static void toggle(ServerPlayer player) {
        if (DRAWN.containsKey(player.getUUID())) {
            store(player, true);
        } else {
            draw(player);
        }
    }

    static void draw(ServerPlayer player) {
        if (!SpectralMist.isActive(player) || DRAWN.containsKey(player.getUUID()) || player.isSpectator()
                || player.isDeadOrDying() || player.containerMenu != player.inventoryMenu) {
            return;
        }
        WeaponStash.giveBack(player, MonarcaRegistry.MIMICRY_STASH, -1);
        Inventory inventory = player.getInventory();
        int slot = inventory.selected;
        player.setData(MonarcaRegistry.MIMICRY_STASH, inventory.getItem(slot));
        inventory.setItem(slot, createBlade(player));
        DRAWN.put(player.getUUID(), slot);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ARMOR_EQUIP_NETHERITE.value(), SoundSource.PLAYERS, 1.0f, 0.6f);
    }

    // Tira a espada de onde estiver e devolve o item guardado ao espaço dela
    static void store(ServerPlayer player, boolean withSound) {
        if (UPGRADING.remove(player.getUUID())) {
            adoptFromInventory(player);
        }
        Integer slot = DRAWN.remove(player.getUUID());
        removeCopies(player);
        WeaponStash.giveBack(player, MonarcaRegistry.MIMICRY_STASH, slot == null ? -1 : slot);
        if (withSound) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ARMOR_EQUIP_GENERIC.value(), SoundSource.PLAYERS, 0.8f, 0.7f);
        }
    }

    private static void removeCopies(ServerPlayer player) {
        Soulbound.removeAll(player, stack -> stack.getItem() instanceof MimicryItem);
    }

    // O cliente tira o item da mão sozinho ao apertar Q: o espaço é marcado como diferente para ser reenviado
    public static void resyncSelected(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        player.containerMenu.findSlot(inventory, inventory.selected)
                .ifPresent(index -> player.containerMenu.setRemoteSlot(index, ItemStack.EMPTY));
    }

    // ===== A cada tick =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        UUID id = player.getUUID();
        boolean active = SpectralMist.isActive(player);
        if (active) {
            sync(player);
        } else if (SYNCED.remove(id) != null) {
            MimicrySyncPayload.send(player, ItemStack.EMPTY);
        }
        Integer slot = DRAWN.get(id);
        if (slot == null) {
            return;
        }
        if (!active) {
            store(player, false);
        } else if (UPGRADING.contains(id)) {
            if (WeaponUpgrades.isUpgradeMenu(player.containerMenu)) {
                adoptFromInventory(player);
            } else {
                store(player, false);
            }
        } else if (player.getInventory().selected != slot || !isDrawn(player)) {
            // Trocou de espaço na hotbar ou a espada saiu da mão
            store(player, true);
        }
    }

    // O espaço exclusivo do cliente: a espada como ela está (encantamentos, nome), conferida de tempos em tempos
    private static void sync(ServerPlayer player) {
        ItemStack last = SYNCED.get(player.getUUID());
        if (last != null && player.tickCount % SYNC_TICKS != 0) {
            return;
        }
        ItemStack now = createBlade(player);
        if (last == null || !ItemStack.matches(now, last)) {
            SYNCED.put(player.getUUID(), now);
            MimicrySyncPayload.send(player, now);
        }
    }

    // ===== Bigorna e pedra de amolar (como a Yamato) =====

    @SubscribeEvent
    public static void onContainerOpen(PlayerContainerEvent.Open event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !DRAWN.containsKey(player.getUUID())) {
            return;
        }
        if (WeaponUpgrades.isUpgradeMenu(event.getContainer())) {
            UPGRADING.add(player.getUUID());
        } else if (!(event.getContainer() instanceof InventoryMenu)) {
            store(player, true);
        }
    }

    @SubscribeEvent
    public static void onContainerClose(PlayerContainerEvent.Close event) {
        if (event.getEntity() instanceof ServerPlayer player && isUpgrading(player)) {
            store(player, true);
        }
    }

    @SubscribeEvent
    public static void onAnvilRepair(AnvilRepairEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getLeft().getItem() instanceof MimicryItem
                && event.getOutput().getItem() instanceof MimicryItem && SpectralMist.isActive(player)) {
            saveTemplate(player, event.getOutput());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onGrindstoneTake(GrindstoneEvent.OnTakeItem event) {
        if (!(event.getPlayer() instanceof ServerPlayer player) || !SpectralMist.isActive(player)) {
            return;
        }
        ItemStack input = event.getTopItem().getItem() instanceof MimicryItem ? event.getTopItem() : event.getBottomItem();
        if (input.getItem() instanceof MimicryItem) {
            saveTemplate(player, WeaponUpgrades.disenchanted(input));
        }
    }

    private static void adoptFromInventory(ServerPlayer player) {
        ItemStack blade = WeaponUpgrades.findInInventory(player, stack -> stack.getItem() instanceof MimicryItem);
        if (!blade.isEmpty()) {
            saveTemplate(player, blade);
        }
    }

    private static void saveTemplate(ServerPlayer player, ItemStack blade) {
        if (!ItemStack.matches(blade, player.getData(MonarcaRegistry.MIMICRY_TEMPLATE))) {
            player.setData(MonarcaRegistry.MIMICRY_TEMPLATE, blade.copyWithCount(1));
        }
    }

    // ===== O que mexeria nela =====

    @SubscribeEvent
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (event.getItemStack().getItem() instanceof MimicryItem) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getItemStack().getItem() instanceof MimicryItem) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getItemStack().getItem() instanceof MimicryItem
                && event.getLevel().getBlockState(event.getPos()).getBlock() instanceof DecoratedPotBlock) {
            event.setUseBlock(TriState.FALSE);
        }
    }

    @SubscribeEvent
    public static void onSwapHands(LivingSwapItemsEvent.Hands event) {
        if (event.getEntity() instanceof ServerPlayer player && DRAWN.containsKey(player.getUUID())) {
            event.setCanceled(true);
        }
    }

    // A forma já a guardou na morte (SpectralMist.onDeath): isto é só a garantia
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDrops(LivingDropsEvent event) {
        event.getDrops().removeIf(drop -> drop.getItem().getItem() instanceof MimicryItem);
    }

    // ===== Entrada e saída =====

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && DRAWN.containsKey(player.getUUID())) {
            store(player, false);
        }
    }

    // O servidor pode ter caído com ela na mão
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            removeCopies(player);
            WeaponStash.giveBack(player, MonarcaRegistry.MIMICRY_STASH, -1);
        }
    }
}
