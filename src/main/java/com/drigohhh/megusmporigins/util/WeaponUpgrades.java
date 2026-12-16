package com.drigohhh.megusmporigins.util;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.ItemAbilities;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;

// As armas das origens (Yamato, Ignidraco, as do Non-ending Arsenal e as do Caduceus) recebem livros na bigorna e perdem
// os encantamentos na pedra de amolar, como uma arma comum. Como elas somem e são refeitas o tempo todo, a versão com
// encantamentos fica salva com o jogador: aqui está o que todas têm em comum. Quem usa salva em três momentos:
// - ao pegar o resultado da bigorna (AnvilRepairEvent) ou da pedra de amolar (GrindstoneEvent.OnTakeItem, com
//   disenchanted). O da pedra não pode ficar para depois: jogar o resultado fora devolveria a encantada, e o XP, de novo;
// - a cada tick com o menu aberto e ao fechá-lo (findInInventory): com shift+clique, o resultado chega vazio ao evento da
//   bigorna, porque já foi para o inventário.
public final class WeaponUpgrades {
    private WeaponUpgrades() {}

    // Os menus em que essas armas entram: a bigorna (encantar) e a pedra de amolar (desencantar)
    public static boolean isUpgradeMenu(AbstractContainerMenu menu) {
        return menu instanceof AnvilMenu || menu instanceof GrindstoneMenu;
    }

    // Os encantamentos que a arma aceita na bigorna: os dos itens vanilla dados (vanillaItems). Elas não quebram, então
    // Inquebrável e Remendo não fariam nada; maldições ficam de fora; e o Alcance da Varredura só vale em quem varre
    public static boolean supportsEnchantment(ItemStack stack, Holder<Enchantment> enchantment, Item... vanillaItems) {
        if (enchantment.is(EnchantmentTags.CURSE) || enchantment.is(Enchantments.UNBREAKING) || enchantment.is(Enchantments.MENDING)) {
            return false;
        }
        if (enchantment.is(Enchantments.SWEEPING_EDGE) && !stack.canPerformAction(ItemAbilities.SWORD_SWEEP)) {
            return false;
        }
        for (Item item : vanillaItems) {
            if (enchantment.value().isSupportedItem(new ItemStack(item))) {
                return true;
            }
        }
        return false;
    }

    // A arma como sai da pedra de amolar: sem os encantamentos (menos maldições, como no vanilla) e com o custo da próxima
    // bigorna de volta ao começo
    public static ItemStack disenchanted(ItemStack weapon) {
        ItemStack clean = weapon.copyWithCount(1);
        ItemEnchantments left = EnchantmentHelper.updateEnchantments(clean,
                enchantments -> enchantments.removeIf(enchantment -> !enchantment.is(EnchantmentTags.CURSE)));
        int repairCost = 0;
        for (int i = 0; i < left.size(); i++) {
            repairCost = AnvilMenu.calculateIncreasedRepairCost(repairCost);
        }
        clean.set(DataComponents.REPAIR_COST, repairCost);
        return clean;
    }

    // A arma que está com ele, no cursor ou no inventário (vazio se nenhuma)
    public static ItemStack findInInventory(ServerPlayer player, Predicate<ItemStack> weapon) {
        ItemStack carried = player.containerMenu.getCarried();
        if (weapon.test(carried)) {
            return carried;
        }
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (weapon.test(inventory.getItem(i))) {
                return inventory.getItem(i);
            }
        }
        return ItemStack.EMPTY;
    }

    // ===== As origens com várias armas: a versão salva de cada uma, pelo id dela =====

    // A arma como ficou na bigorna ou na pedra de amolar (ou nova, se nunca passou por lá)
    public static ItemStack create(Player player, Supplier<AttachmentType<Map<String, ItemStack>>> saved, String id, Item item) {
        ItemStack stack = player.getData(saved).get(id);
        return stack == null || !stack.is(item) ? new ItemStack(item) : stack.copyWithCount(1);
    }

    public static void save(Player player, Supplier<AttachmentType<Map<String, ItemStack>>> saved, String id, ItemStack weapon) {
        if (weapon.isEmpty() || ItemStack.matches(weapon, create(player, saved, id, weapon.getItem()))) {
            return;
        }
        Map<String, ItemStack> all = new HashMap<>(player.getData(saved));
        all.put(id, weapon.copyWithCount(1));
        player.setData(saved, all);
    }
}
