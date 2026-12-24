package com.drigohhh.megusmporigins.util;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

// Ler o item de um slot de uma tela qualquer (inclusive de outros mods) sem derrubar o servidor: uma tela quebrada, como
// a do Corpse com a lista de itens vazia (ItemListInventory.getItem lança IndexOutOfBoundsException), conta como vazia.
// Usado por todo código que percorre os slots da tela aberta (menu.slots). Avisa no log uma vez por tipo de container.
public final class SafeSlots {
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    private SafeSlots() {}

    public static ItemStack item(Slot slot) {
        try {
            return slot.getItem();
        } catch (RuntimeException e) {
            warn(slot, e);
            return ItemStack.EMPTY;
        }
    }

    // Se dá para ler o slot (antes de usar o que lê o item por dentro, como o safeInsert)
    public static boolean readable(Slot slot) {
        try {
            slot.getItem();
            return true;
        } catch (RuntimeException e) {
            warn(slot, e);
            return false;
        }
    }

    private static void warn(Slot slot, RuntimeException e) {
        String container = slot.container == null ? slot.getClass().getName() : slot.container.getClass().getName();
        if (WARNED.add(container)) {
            MeguSMPOrigins.LOGGER.warn("[MeguSMP Origins] slot quebrado em {} ignorado (lido como vazio)", container, e);
        }
    }
}
