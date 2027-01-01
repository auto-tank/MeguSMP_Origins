package com.drigohhh.megusmporigins.util;

import com.drigohhh.megusmporigins.ygvar.YgvarRestriction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.attachment.AttachmentType;

import java.util.function.Supplier;

// As armas que aparecem na mão no lugar de um item (a Yamato, a Ignidraco, a Arayashiki e a Espada da Inveja): o item que
// estava ali fica guardado com o jogador, num attachment de cada origem, e volta por aqui quando a arma some.
public final class WeaponStash {
    private WeaponStash() {}

    // O item guardado volta para o espaço (se ele estiver vazio) ou para onde couber no inventário
    public static void giveBack(ServerPlayer player, Supplier<AttachmentType<ItemStack>> attachment, int slot) {
        ItemStack stash = player.getData(attachment);
        if (stash.isEmpty()) {
            return;
        }
        player.setData(attachment, ItemStack.EMPTY);
        // Volta o que era dele: não conta como chegada proibida do Cristal de Ygvar
        YgvarRestriction.allowArrivals(player);
        Inventory inventory = player.getInventory();
        if (slot >= 0 && slot < Inventory.getSelectionSize() && inventory.getItem(slot).isEmpty()) {
            inventory.setItem(slot, stash);
        } else {
            inventory.placeItemBackInInventory(stash);
        }
    }
}
