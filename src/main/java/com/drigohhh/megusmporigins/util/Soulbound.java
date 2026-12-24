package com.drigohhh.megusmporigins.util;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;

// Itens presos a um jogador (o Caduceus do Oráculo do Indicador, o Raio Encolhedor do Olajones Ratão): o que mantém o
// item com ele. Só no servidor. Quem usa cuida do resto (não largar, sumir do chão, sumir com outro jogador).
public final class Soulbound {
    private Soulbound() {}

    // Quem pega o item da mão de quem clica: suporte de armadura, moldura e allay
    public static boolean takesItems(Entity target) {
        return target instanceof ArmorStand || target instanceof ItemFrame || target instanceof Allay;
    }

    // Colocado num baú (ou em qualquer menu que não seja o inventário dele), volta para o inventário
    public static void pullBackFromMenus(ServerPlayer player, Predicate<ItemStack> bound) {
        AbstractContainerMenu menu = player.containerMenu;
        if (menu == player.inventoryMenu) {
            return;
        }
        for (Slot slot : menu.slots) {
            if (slot.container == player.getInventory() || !bound.test(SafeSlots.item(slot))) {
                continue;
            }
            ItemStack stack = SafeSlots.item(slot);
            slot.set(ItemStack.EMPTY);
            // Sem espaço ele se perde, e keepOne devolve um novo quando der
            player.getInventory().add(stack);
        }
    }

    // Um, e só um: no inventário, no cursor ou na grade de criação do inventário (de onde ele volta ao fechar). Sem
    // nenhum, ganha um novo (fresh); cópias a mais (criativo, um item que estava num suporte...) somem
    public static void keepOne(ServerPlayer player, Predicate<ItemStack> bound, Supplier<ItemStack> fresh) {
        List<ItemStack> found = new ArrayList<>();
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (bound.test(inventory.getItem(i))) {
                found.add(inventory.getItem(i));
            }
        }
        if (bound.test(player.containerMenu.getCarried())) {
            found.add(player.containerMenu.getCarried());
        }
        for (ItemStack stack : player.inventoryMenu.getCraftSlots().getItems()) {
            if (bound.test(stack)) {
                found.add(stack);
            }
        }
        if (found.isEmpty()) {
            if (player.isAlive() && !player.isSpectator()) {
                inventory.add(fresh.get());
            }
            return;
        }
        for (int i = 1; i < found.size(); i++) {
            found.get(i).setCount(0);
        }
    }

    // Tira o item de quem não pode tê-lo (inventário e cursor)
    public static void removeAll(ServerPlayer player, Predicate<ItemStack> bound) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (bound.test(inventory.getItem(i))) {
                inventory.setItem(i, ItemStack.EMPTY);
            }
        }
        if (bound.test(player.containerMenu.getCarried())) {
            player.containerMenu.setCarried(ItemStack.EMPTY);
        }
    }
}
