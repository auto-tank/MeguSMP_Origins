package com.drigohhh.megusmporigins.weaponmaster;

import com.drigohhh.megusmporigins.item.weaponmaster.ArsenalWeaponItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.HopperMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.List;

// O menu do Blade Domain: um funil comum do Minecraft (nenhuma tela nova no cliente), com os cliques tratados no
// servidor, como a Utopia Assombrada do Monarca. Os 5 espaços são as armas, na ordem de Arsenal; o que aparece em cada
// um é só exibição, refeito a cada tick a partir do estado (BladeDomain):
// - disponível: a arma (clique saca para a mão);
// - na mão: a arma brilhando (clique guarda);
// - já usada nesta rodada: vidro cinza com o nome dela;
// - arremessada: vidro preto com o nome dela.
// Levar dano não fecha o menu (como qualquer menu vanilla). As armas não podem ser movidas pelo inventário aqui dentro.
public class BladeDomainMenu extends HopperMenu {
    private static final Component TITLE = Component.literal("Blade Domain");
    private static final int SLOTS = 5;

    private final ServerPlayer owner;
    private final Container display;

    private BladeDomainMenu(int containerId, Inventory inventory, ServerPlayer owner, Container display) {
        super(containerId, inventory, display);
        this.owner = owner;
        this.display = display;
        refresh();
    }

    public static void open(ServerPlayer player) {
        player.openMenu(new SimpleMenuProvider(
                (id, inventory, p) -> new BladeDomainMenu(id, inventory, player, new SimpleContainer(SLOTS)), TITLE));
    }

    private void refresh() {
        for (Arsenal weapon : Arsenal.values()) {
            display.setItem(weapon.ordinal(), icon(weapon, BladeDomain.state(owner, weapon)));
        }
    }

    // As armas aparecem com os encantamentos delas
    private ItemStack icon(Arsenal weapon, BladeDomain.State state) {
        Component name = Component.translatable("item.megusmp_origins." + weapon.id);
        return switch (state) {
            case AVAILABLE -> labeled(BladeDomain.createWeapon(owner, weapon), name, "Clique para sacar");
            case IN_HAND -> {
                ItemStack stack = labeled(BladeDomain.createWeapon(owner, weapon), name, "Na sua mão: clique para guardar");
                stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
                yield stack;
            }
            case USED -> labeled(new ItemStack(Items.LIGHT_GRAY_STAINED_GLASS_PANE), name, "Já usada nesta rodada: saque as outras antes");
            case THROWN -> labeled(new ItemStack(Items.BLACK_STAINED_GLASS_PANE), name, "Arremessada: pegue-a de volta");
        };
    }

    private static ItemStack labeled(ItemStack stack, Component name, String hint) {
        stack.set(DataComponents.ITEM_NAME, name);
        stack.set(DataComponents.LORE, new ItemLore(List.of(Component.literal(hint).withStyle(ChatFormatting.GRAY))));
        return stack;
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        if (slotId >= 0 && slotId < SLOTS) {
            if (clickType == ClickType.PICKUP) {
                BladeDomain.clicked(serverPlayer, Arsenal.byIndex(slotId));
                refresh();
            }
            return;
        }
        // Nada entra no Domain pelo inventário, e a arma da mão não sai do lugar por aqui
        boolean movesWeapon = isWeapon(getCarried())
                || (slotId >= 0 && slotId < this.slots.size() && isWeapon(this.slots.get(slotId).getItem()))
                || (clickType == ClickType.SWAP && isWeapon(player.getInventory().getItem(button)));
        if (clickType == ClickType.QUICK_MOVE || movesWeapon) {
            return;
        }
        super.clicked(slotId, button, clickType, player);
    }

    private static boolean isWeapon(ItemStack stack) {
        return stack.getItem() instanceof ArsenalWeaponItem;
    }

    // Chamado todo tick enquanto o menu está aberto: o vanilla manda para o cliente só os espaços que mudaram
    @Override
    public void broadcastChanges() {
        refresh();
        super.broadcastChanges();
    }

    @Override
    public boolean canDragTo(Slot slot) {
        return slot.container != display;
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return slot.container != display;
    }
}
