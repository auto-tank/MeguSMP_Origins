package com.drigohhh.megusmporigins.monarca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.item.monarca.SpectralOrbItem;
import com.drigohhh.megusmporigins.registry.monarca.MonarcaRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Arrays;

// Menu da Utopia Assombrada: um baú comum de 4 linhas do Minecraft (nenhuma tela nova no cliente), com os cliques
// tratados no servidor. As 3 primeiras linhas são os orbes guardados; a última é uma linha de controle com a lixeira.
// - Clique esquerdo num orbe: invoca o espectro da besta.
// - Clique direito num orbe: pega o orbe para mover de lugar ou arrastar até a lixeira.
//   Se a besta estiver em campo, dois cliques direitos seguidos desfazem a invocação (o espectro some).
// - Clique num espaço vazio segurando um orbe, ou Shift+clique no orbe do inventário: guarda o orbe na Utopia.
// - Soltar um orbe na lixeira: apaga o orbe para sempre.
// - Q duas vezes seguidas no mesmo orbe: tira a besta da Utopia (o orbe cai no chão, como o Q normal).
// Só orbes entram na Utopia; nada da linha de controle pode ser pego.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public class UtopiaMenu extends ChestMenu {
    private static final Component TITLE = Component.literal("Utopia Assombrada");
    private static final int ROWS = UtopiaStorage.ROWS + 1;
    private static final int MENU_SIZE = ROWS * 9;
    private static final int HELP_SLOT = UtopiaStorage.SIZE;
    private static final int TRASH_SLOT = MENU_SIZE - 1;
    // Tempo máximo entre os dois toques do Q duplo e do clique direito duplo
    private static final int DOUBLE_PRESS_TICKS = 10;

    private final Container storage;
    private int lastThrowSlot = -1;
    private int lastThrowTick;
    private int lastDismissSlot = -1;
    private int lastDismissTick;

    private UtopiaMenu(int containerId, Inventory inventory, Container storage) {
        super(MenuType.GENERIC_9x4, containerId, inventory, new CompoundContainer(storage, controlRow()), ROWS);
        this.storage = storage;
    }

    // Chamado pelo poder da Utopia Assombrada no NeoOrigins (que roda comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_utopia")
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

    // Itens só de exibição: vidro escuro de fundo, um papel com as instruções e a lixeira
    private static Container controlRow() {
        SimpleContainer row = new SimpleContainer(9);
        for (int i = 0; i < 9; i++) {
            row.setItem(i, icon(Items.BLACK_STAINED_GLASS_PANE, Component.literal(" ")));
        }
        row.setItem(HELP_SLOT - UtopiaStorage.SIZE, icon(Items.PAPER, Component.literal("Como usar").withStyle(ChatFormatting.AQUA),
                Component.literal("Clique esquerdo: convoca a besta"),
                Component.literal("Clique direito: pega o orbe para mover"),
                Component.literal("Clique direito 2x numa besta em campo: desfaz a invocação"),
                Component.literal("Shift+clique no inventário: guarda o orbe"),
                Component.literal("Q duas vezes: tira o orbe da Utopia")));
        row.setItem(TRASH_SLOT - UtopiaStorage.SIZE, icon(Items.BARRIER, Component.literal("Descartar orbe").withStyle(ChatFormatting.RED),
                Component.literal("Solte um orbe aqui para apagá-lo para sempre")));
        return row;
    }

    private static ItemStack icon(Item item, Component name, Component... lore) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.ITEM_NAME, name);
        if (lore.length > 0) {
            stack.set(DataComponents.LORE, new ItemLore(Arrays.stream(lore)
                    .map(line -> (Component) line.copy().withStyle(ChatFormatting.GRAY))
                    .toList()));
        }
        return stack;
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        if (slotId >= 0 && slotId < UtopiaStorage.SIZE) {
            clickedUtopia(slotId, button, clickType, serverPlayer);
        } else if (slotId >= UtopiaStorage.SIZE && slotId < MENU_SIZE) {
            if (slotId == TRASH_SLOT && clickType == ClickType.PICKUP) {
                discardCarried(serverPlayer);
            }
            // O resto da linha de controle só exibe; nenhum clique pega ou coloca itens ali
        } else if (clickType == ClickType.QUICK_MOVE && slotId >= MENU_SIZE) {
            storeFromInventory(this.slots.get(slotId), serverPlayer);
        } else {
            super.clicked(slotId, button, clickType, player);
        }
    }

    private void clickedUtopia(int slotId, int button, ClickType clickType, ServerPlayer player) {
        ItemStack orb = this.storage.getItem(slotId);
        ItemStack carried = this.getCarried();

        if (clickType == ClickType.PICKUP) {
            if (SpectralOrbItem.isOrb(carried)) {
                // Guarda o orbe segurado; se o espaço já tinha um, os dois trocam de lugar
                this.storage.setItem(slotId, carried);
                this.setCarried(unmarked(orb));
                playStoreSound(player);
            } else if (!orb.isEmpty() && carried.isEmpty()) {
                if (button != 1) {
                    Spectres.summon(player, orb);
                } else if (Spectres.isInField(SpectralOrbItem.beastId(orb))) {
                    rightClickInField(slotId, orb, player);
                } else {
                    this.storage.setItem(slotId, ItemStack.EMPTY);
                    this.setCarried(unmarked(orb));
                }
            }
        } else if (clickType == ClickType.THROW && !orb.isEmpty()) {
            if (slotId == this.lastThrowSlot && player.tickCount - this.lastThrowTick <= DOUBLE_PRESS_TICKS) {
                this.lastThrowSlot = -1;
                this.storage.setItem(slotId, ItemStack.EMPTY);
                Spectres.dismiss(SpectralOrbItem.beastId(orb));
                player.drop(unmarked(orb), true);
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

    // Besta em campo: o orbe fica no lugar e o clique direito duplo desfaz a invocação
    private void rightClickInField(int slotId, ItemStack orb, ServerPlayer player) {
        if (slotId == this.lastDismissSlot && player.tickCount - this.lastDismissTick <= DOUBLE_PRESS_TICKS) {
            this.lastDismissSlot = -1;
            Spectres.dismiss(SpectralOrbItem.beastId(orb));
            player.displayClientMessage(orb.getHoverName().copy().append(" voltou para a Utopia."), true);
        } else {
            this.lastDismissSlot = slotId;
            this.lastDismissTick = player.tickCount;
            player.displayClientMessage(Component.literal("Clique direito de novo para desfazer a invocação de ")
                    .append(orb.getHoverName()).append("."), true);
        }
    }

    // Lixeira: o orbe segurado some para sempre, junto com o espectro dele se estiver em campo
    private void discardCarried(ServerPlayer player) {
        ItemStack carried = this.getCarried();
        if (!SpectralOrbItem.isOrb(carried)) {
            return;
        }
        this.setCarried(ItemStack.EMPTY);
        Spectres.dismiss(SpectralOrbItem.beastId(carried));
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.8f, 0.6f);
        player.displayClientMessage(carried.getHoverName().copy().append(" foi apagado para sempre."), true);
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

    // Chamado todo tick enquanto o baú está aberto: marca os orbes cujas bestas estão em campo (o cliente desenha um
    // contorno branco neles) e desmarca os outros. O vanilla compara os itens e manda só os slots que mudaram.
    @Override
    public void broadcastChanges() {
        for (int i = 0; i < UtopiaStorage.SIZE; i++) {
            ItemStack orb = this.storage.getItem(i);
            if (!SpectralOrbItem.isOrb(orb)) {
                continue;
            }
            boolean inField = Spectres.isInField(SpectralOrbItem.beastId(orb));
            if (inField != orb.has(MonarcaRegistry.IN_FIELD.get())) {
                if (inField) {
                    orb.set(MonarcaRegistry.IN_FIELD.get(), true);
                } else {
                    unmarked(orb);
                }
            }
        }
        super.broadcastChanges();
    }

    // Orbe saindo da Utopia não leva a marca de "em campo"
    private static ItemStack unmarked(ItemStack orb) {
        orb.remove(MonarcaRegistry.IN_FIELD.get());
        return orb;
    }

    // Arrastar o mouse espalhando itens não pode colocar nada no baú da Utopia
    @Override
    public boolean canDragTo(Slot slot) {
        return slot.container != this.getContainer();
    }

    // Duplo clique juntando itens não pode tirar nada do baú da Utopia
    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return slot.container != this.getContainer();
    }
}
