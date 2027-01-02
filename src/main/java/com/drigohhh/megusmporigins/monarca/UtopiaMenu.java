package com.drigohhh.megusmporigins.monarca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.item.monarca.SpectralOrbItem;
import com.drigohhh.megusmporigins.registry.monarca.MonarcaRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.component.DataComponents;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.skillclock.KeyPress;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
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
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Menu da Utopia Assombrada: um baú comum de 4 linhas do Minecraft, com os cliques tratados no servidor. As 3 primeiras
// linhas são os orbes guardados; a última é uma linha de controle com a lixeira. No Evoluído são 6 linhas de orbes mais a
// de controle: 7 linhas, que o Minecraft não tem, num menu próprio (MonarcaRegistry.EVOLVED_UTOPIA, UtopiaScreen).
// - Clique esquerdo num orbe: invoca o espectro da besta.
// - Clique direito num orbe: pega o orbe para mover de lugar ou arrastar até a lixeira.
//   Se a besta estiver em campo, dois cliques direitos seguidos desfazem a invocação (o espectro some).
// - Clique num espaço vazio segurando um orbe, ou Shift+clique no orbe do inventário: guarda o orbe na Utopia.
// - Soltar um orbe na lixeira: apaga o orbe para sempre.
// - Q duas vezes seguidas no mesmo orbe: tira a besta da Utopia (o orbe cai no chão, como o Q normal).
// - O botão ao lado do "Como usar": todas as bestas em campo voltam para a Utopia de uma vez.
// Só orbes entram na Utopia; nada da linha de controle pode ser pego.
// A tecla da skill 2: segurando, abre o baú; um toque convoca de novo as bestas convocadas na última vez que o baú foi
// aberto (a última convocação, guardada na UtopiaStorage ao fechar o baú; aberturas sem convocar nada não a apagam).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public class UtopiaMenu extends ChestMenu {
    private static final Component TITLE = Component.literal("Utopia Assombrada");
    // Os lugares na linha de controle: o "Como usar", o recolher logo à direita dele e a lixeira
    private static final int CONTROL_SIZE = 9;
    private static final int HELP = 0;
    private static final int RECALL = 1;
    private static final int TRASH = 8;
    // Tempo máximo entre os dois toques do Q duplo e do clique direito duplo
    private static final int DOUBLE_PRESS_TICKS = 10;
    // Segurando a skill 2 por isso, abre o baú; soltando antes, é um toque (a última convocação)
    private static final int HOLD_TICKS = 8;

    // Só no servidor: quem apertou e ainda segura a tecla (o tick do servidor no aperto) e a contagem de apertos no
    // último uso (segurar a tecla não repete; ver SkillKeyPayload)
    private static final Map<UUID, Integer> HOLDING = new HashMap<>();
    private static final KeyPress KEY = new KeyPress();

    private final UtopiaStorage storage;
    // Os espaços de orbes deste baú (UtopiaStorage.capacity); a linha de controle vem logo depois
    private final int orbSlots;
    private final int menuSize;
    // As bestas convocadas nesta abertura do baú, na ordem (viram a última convocação ao fechar)
    private final List<UUID> summonedHere = new ArrayList<>();
    private int lastThrowSlot = -1;
    private int lastThrowTick;
    private int lastDismissSlot = -1;
    private int lastDismissTick;

    private UtopiaMenu(int containerId, Inventory inventory, UtopiaStorage storage, int orbSlots) {
        super(orbSlots / 9 + 1 == MonarcaRegistry.EVOLVED_UTOPIA_ROWS ? MonarcaRegistry.EVOLVED_UTOPIA.get() : MenuType.GENERIC_9x4,
                containerId, inventory, new CompoundContainer(new OrbSlots(storage, orbSlots), controlRow()), orbSlots / 9 + 1);
        this.storage = storage;
        this.orbSlots = orbSlots;
        this.menuSize = orbSlots + CONTROL_SIZE;
    }

    // Só os primeiros espaços da Utopia: o CompoundContainer põe a linha de controle logo depois deles
    private record OrbSlots(UtopiaStorage storage, int size) implements Container {
        @Override
        public int getContainerSize() {
            return this.size;
        }

        @Override
        public boolean isEmpty() {
            return this.storage.isEmpty();
        }

        @Override
        public ItemStack getItem(int slot) {
            return this.storage.getItem(slot);
        }

        @Override
        public ItemStack removeItem(int slot, int amount) {
            return this.storage.removeItem(slot, amount);
        }

        @Override
        public ItemStack removeItemNoUpdate(int slot) {
            return this.storage.removeItemNoUpdate(slot);
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            this.storage.setItem(slot, stack);
        }

        @Override
        public void setChanged() {
            this.storage.setChanged();
        }

        @Override
        public boolean stillValid(Player player) {
            return this.storage.stillValid(player);
        }

        @Override
        public void clearContent() {
            for (int i = 0; i < this.size; i++) {
                this.storage.setItem(i, ItemStack.EMPTY);
            }
        }
    }

    // Chamado pelo poder da Utopia Assombrada no NeoOrigins (que roda comandos com permissão 2)
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_utopia")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    press(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    // O comando chega com a tecla ainda segura: soltando antes de HOLD_TICKS é um toque, segurando até lá abre o baú
    private static void press(ServerPlayer player) {
        if (!PossessionCaster.isMonarca(player) || player.isSpectator() || !KEY.isFresh(player)
                || HOLDING.containsKey(player.getUUID())) {
            return;
        }
        if (SkillKeyPayload.isHeld(player)) {
            HOLDING.put(player.getUUID(), player.server.getTickCount());
        } else {
            Spectres.summonLast(player);
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        for (Map.Entry<UUID, Integer> item : List.copyOf(HOLDING.entrySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(item.getKey());
            if (player == null || !player.isAlive()) {
                HOLDING.remove(item.getKey());
            } else if (!SkillKeyPayload.isHeld(player)) {
                HOLDING.remove(item.getKey());
                Spectres.summonLast(player);
            } else if (server.getTickCount() - item.getValue() >= HOLD_TICKS) {
                HOLDING.remove(item.getKey());
                open(player);
            }
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        HOLDING.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        HOLDING.clear();
    }

    public static void open(ServerPlayer player) {
        player.openMenu(new SimpleMenuProvider(
                (id, inventory, p) -> new UtopiaMenu(id, inventory, UtopiaStorage.of(p), UtopiaStorage.capacity(p)), TITLE));
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ENDER_CHEST_OPEN, SoundSource.PLAYERS, 0.8f, 0.6f);
    }

    // Fechou o baú: o que foi convocado nesta abertura vira a última convocação (se nada foi, a anterior fica)
    @Override
    public void removed(Player player) {
        super.removed(player);
        if (!player.level().isClientSide && !this.summonedHere.isEmpty()) {
            this.storage.setLastSummon(this.summonedHere);
        }
    }

    // Itens só de exibição: vidro escuro de fundo, um papel com as instruções e a lixeira
    private static Container controlRow() {
        SimpleContainer row = new SimpleContainer(CONTROL_SIZE);
        for (int i = 0; i < CONTROL_SIZE; i++) {
            row.setItem(i, icon(Items.BLACK_STAINED_GLASS_PANE, Component.literal(" ")));
        }
        row.setItem(HELP, icon(Items.PAPER, Component.literal("Como usar").withStyle(ChatFormatting.AQUA),
                Component.literal("Clique esquerdo: convoca a besta"),
                Component.literal("Clique direito: pega o orbe para mover"),
                Component.literal("Clique direito 2x numa besta em campo: desfaz a invocação"),
                Component.literal("Shift+clique no inventário: guarda o orbe"),
                Component.literal("Q duas vezes: tira o orbe da Utopia"),
                Component.literal("Toque na tecla (sem abrir): convoca de novo"),
                Component.literal("as bestas convocadas da última vez")));
        row.setItem(RECALL, icon(Items.SOUL_LANTERN,
                Component.literal("Recolher todas as bestas").withStyle(ChatFormatting.DARK_AQUA),
                Component.literal("Clique para trazer todas as bestas em campo"),
                Component.literal("de volta para a Utopia de uma vez")));
        row.setItem(TRASH, icon(Items.BARRIER, Component.literal("Descartar orbe").withStyle(ChatFormatting.RED),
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
        if (slotId >= 0 && slotId < this.orbSlots) {
            clickedUtopia(slotId, button, clickType, serverPlayer);
        } else if (slotId >= this.orbSlots && slotId < this.menuSize) {
            int control = slotId - this.orbSlots;
            if (control == TRASH && clickType == ClickType.PICKUP) {
                discardCarried(serverPlayer);
            } else if (control == RECALL && clickType == ClickType.PICKUP) {
                recallAll(serverPlayer);
            }
            // O resto da linha de controle só exibe; nenhum clique pega ou coloca itens ali
        } else if (clickType == ClickType.QUICK_MOVE && slotId >= this.menuSize) {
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
                    UUID beastId = SpectralOrbItem.beastId(orb);
                    if (Spectres.summon(player, orb) && beastId != null && !this.summonedHere.contains(beastId)) {
                        this.summonedHere.add(beastId);
                    }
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

    // O botão ao lado do "Como usar": todas voltam de uma vez. Não mexe na convocação desta abertura: recolher e
    // fechar o baú ainda deixa um toque na tecla trazer as mesmas de volta.
    private void recallAll(ServerPlayer player) {
        int recalled = Spectres.dismissAll(player);
        if (recalled == 0) {
            player.displayClientMessage(Component.literal("Nenhuma besta sua está em campo."), true);
            return;
        }
        player.displayClientMessage(Component.literal(recalled == 1 ? "1 besta voltou para a Utopia."
                : recalled + " bestas voltaram para a Utopia.").withStyle(ChatFormatting.DARK_AQUA), true);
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
        for (int i = 0; i < this.orbSlots; i++) {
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
        for (int i = 0; i < this.orbSlots; i++) {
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
