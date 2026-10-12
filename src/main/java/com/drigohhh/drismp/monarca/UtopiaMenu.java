package com.drigohhh.drismp.monarca;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.item.monarca.SpectralOrbItem;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

// Menu da Utopia Assombrada: um baú comum do Minecraft (nenhuma tela nova no cliente), com os cliques tratados no servidor.
// - Clique num orbe: invoca o espectro da besta.
// - Clique num espaço vazio segurando um orbe, ou Shift+clique no orbe do inventário: guarda o orbe na Utopia.
// - Q duas vezes seguidas no mesmo orbe: tira a besta da Utopia (o orbe cai no chão, como o Q normal).
// Só orbes entram na Utopia, e eles só saem pelo Q duplo.
@EventBusSubscriber(modid = DriSMP.MODID)
public class UtopiaMenu extends ChestMenu {
    private static final Component TITLE = Component.literal("Utopia Assombrada");
    private static final int RELEASE_WINDOW_TICKS = 10;

    private final Container storage;
    private int lastThrowSlot = -1;
    private int lastThrowTick;

    private UtopiaMenu(int containerId, Inventory inventory, Container storage) {
        super(MenuType.GENERIC_9x3, containerId, inventory, storage, UtopiaStorage.ROWS);
        this.storage = storage;
    }

    // Chamado pelo poder da Utopia Assombrada no NeoOrigins (que roda comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("drismp_utopia")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    open(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    public static void open(ServerPlayer player) {
        player.openMenu(new SimpleMenuProvider(
                (id, inventory, p) -> new UtopiaMenu(id, inventory, UtopiaStorage.of(p)), TITLE));
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        if (slotId >= 0 && slotId < UtopiaStorage.SIZE) {
            clickedUtopia(slotId, clickType, serverPlayer);
        } else if (clickType == ClickType.QUICK_MOVE && slotId >= UtopiaStorage.SIZE) {
            storeFromInventory(this.slots.get(slotId), serverPlayer);
        } else {
            super.clicked(slotId, button, clickType, player);
        }
    }

    private void clickedUtopia(int slotId, ClickType clickType, ServerPlayer player) {
        ItemStack orb = this.storage.getItem(slotId);
        ItemStack carried = this.getCarried();

        if (clickType == ClickType.PICKUP) {
            if (orb.isEmpty() && SpectralOrbItem.isOrb(carried)) {
                this.storage.setItem(slotId, carried);
                this.setCarried(ItemStack.EMPTY);
                playStoreSound(player);
            } else if (!orb.isEmpty() && carried.isEmpty()) {
                Spectres.summon(player, orb);
            }
        } else if (clickType == ClickType.THROW && !orb.isEmpty()) {
            if (slotId == this.lastThrowSlot && player.tickCount - this.lastThrowTick <= RELEASE_WINDOW_TICKS) {
                this.lastThrowSlot = -1;
                this.storage.setItem(slotId, ItemStack.EMPTY);
                Spectres.dismiss(SpectralOrbItem.beastId(orb));
                player.drop(orb, true);
                player.displayClientMessage(orb.getHoverName().copy().append(" saiu da sua Utopia Assombrada."), true);
            } else {
                this.lastThrowSlot = slotId;
                this.lastThrowTick = player.tickCount;
                player.displayClientMessage(Component.literal("Aperte Q de novo para tirar ").append(orb.getHoverName())
                        .append(" da Utopia."), true);
            }
        }
        // Outros cliques (trocar com a hotbar, arrastar, Shift+clique...) não mexem nos orbes da Utopia
    }

    private void storeFromInventory(Slot from, ServerPlayer player) {
        ItemStack stack = from.getItem();
        if (!SpectralOrbItem.isOrb(stack)) {
            return;
        }
        for (int i = 0; i < UtopiaStorage.SIZE; i++) {
            if (this.storage.getItem(i).isEmpty()) {
                this.storage.setItem(i, stack);
                from.set(ItemStack.EMPTY);
                playStoreSound(player);
                return;
            }
        }
        player.displayClientMessage(Component.literal("Sua Utopia Assombrada está cheia."), true);
    }

    private static void playStoreSound(ServerPlayer player) {
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 0.8f, 1.2f);
    }

    // Arrastar o mouse espalhando itens não pode colocar nada na Utopia
    @Override
    public boolean canDragTo(Slot slot) {
        return slot.container != this.storage;
    }

    // Duplo clique juntando itens não pode tirar nada da Utopia
    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return slot.container != this.storage;
    }
}
