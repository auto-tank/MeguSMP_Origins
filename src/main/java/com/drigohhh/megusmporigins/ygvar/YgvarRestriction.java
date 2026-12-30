package com.drigohhh.megusmporigins.ygvar;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.itens.ItensRegistry;
import com.drigohhh.megusmporigins.util.SafeSlots;
import com.mojang.brigadier.ParseResults;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.BeaconMenu;
import net.minecraft.world.inventory.CartographyTableMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.inventory.HorseInventoryMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.LoomMenu;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.inventory.MerchantResultSlot;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.SmithingMenu;
import net.minecraft.world.inventory.StonecutterMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.CommandEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.SlotItemHandler;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import net.neoforged.neoforge.items.wrapper.PlayerArmorInvWrapper;
import net.neoforged.neoforge.items.wrapper.PlayerInvWrapper;
import net.neoforged.neoforge.items.wrapper.PlayerMainInvWrapper;
import net.neoforged.neoforge.items.wrapper.PlayerOffhandInvWrapper;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// O Cristal de Ygvar só pode ficar no inventário do próprio jogador (config em YgvarConfig, registro em YgvarLog).
// Continua caindo no chão ao morrer ou ser jogado, e qualquer um pode pegar; o que não pode é guardar. Tudo no servidor,
// só com eventos (sem mixins).
// - Abertura de tela (o primeiro tick com uma tela nova): os cristais nos slots de armazenamento, e dentro dos itens
//   deles (shulker em item, mochilas, até 3 níveis), são APAGADOS e registrados; o jogador recebe o aviso no chat.
// - Uso da tela (os ticks seguintes): um cristal que aparece num slot de armazenamento (o jogador colocou) volta para o
//   inventário dele (ou cai no chão se não couber), com aviso na actionbar; nada é apagado.
// - Login: apaga os cristais da ender chest e de dentro dos itens de armazenamento (ender chest e inventário). Os soltos
//   no inventário ficam.
// - Regra de chegada: o cristal só ENTRA no que o jogador tem (inventário, cursor e as grades temporárias) pelo chão,
//   pela devolução da checagem de uso, por comando de admin com ygvar_crystal (/give), numa tela de ygvarMenusPermitidos
//   (o corpo do Corpse) ou pelas mecânicas do mod que guardam e devolvem o inventário (allowArrivals). O que entrar de
//   outro jeito (terminal do Tom's Storage, funil, Create, qualquer automação) é apagado e registrado.
// - Item frame, armor stand, allay e decorated pot recusam o cristal.
// - Quem tem origin guarda os cristais no espaço do cristal (YgvarSlot), que entra na contagem da regra de chegada; logo
//   depois dela, os soltos passam para o espaço.
// Não são armazenamento: o inventário do jogador (inclusive embrulhado por outro mod e o Curios), as telas temporárias
// (crafting, bigorna, encantamento, aldeão, as da config ygvarIgnoredMenus...) e as telas permitidas.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class YgvarRestriction {
    private static final int MAX_DEPTH = 3;
    // Até quantos ticks depois de clicar num bloco a tela aberta ainda é dele (para saber de onde saíram os cristais)
    private static final int CLICK_TICKS = 5;
    // Devoluções em tantos ticks seguidos (5s) contam como loop. Um jogador colocando o cristal de novo logo depois da
    // devolução (shift + clique repetido) não chega nisso, e o cristal sempre volta para ele
    private static final int LOOP_TICKS = 100;
    // Telas inteiras temporárias: os itens voltam ao jogador ao fechar
    private static final Set<Class<?>> TEMPORARY_MENUS = Set.of(InventoryMenu.class, CraftingMenu.class, AnvilMenu.class,
            SmithingMenu.class, GrindstoneMenu.class, StonecutterMenu.class, LoomMenu.class, CartographyTableMenu.class,
            EnchantmentMenu.class, BeaconMenu.class, MerchantMenu.class);

    private record Click(ResourceKey<Level> dimension, BlockPos pos, int tick) {}

    // A proteção contra loop na checagem de uso (um mod que monta os slots do jogador de um jeito não reconhecido)
    private static final class Guard {
        int lastReturnTick = Integer.MIN_VALUE;
        // Quantos ticks seguidos houve devolução
        int returnStreak;
        Set<Integer> lastReturnSlots = Set.of();
        final Set<Integer> playerSlots = new HashSet<>();
    }

    // Tudo só no servidor, pelo relógio do servidor (getTickCount)
    // O containerId da tela que cada jogador tem aberta (some ao voltar ao inventário)
    private static final Map<UUID, Integer> LAST_MENU = new HashMap<>();
    private static final Map<UUID, Guard> GUARDS = new HashMap<>();
    private static final Map<UUID, Click> LAST_CLICK = new HashMap<>();
    // Regra de chegada: quantos cristais cada jogador tinha no último tick, quantos entraram de forma legítima desde
    // então, e até que tick tudo que entrar vale (as mecânicas do mod; o comando de admin libera todos)
    private static final Map<UUID, Integer> HELD = new HashMap<>();
    private static final Map<UUID, Integer> CREDIT = new HashMap<>();
    private static final Map<UUID, Integer> FREE_UNTIL = new HashMap<>();
    private static int commandFreeUntil = Integer.MIN_VALUE;

    private static Field combinedHandlers;
    private static boolean combinedHandlersLooked;

    private YgvarRestriction() {}

    private static boolean isCrystal(ItemStack stack) {
        return stack.is(ItensRegistry.YGVAR_CRYSTAL.get());
    }

    // Admin no criativo, com a config permitindo, ou a restrição desligada
    private static boolean exempt(ServerPlayer player) {
        return !YgvarConfig.active()
                || (YgvarConfig.ignoreCreativeOp() && player.isCreative() && player.hasPermissions(2));
    }

    // Para as mecânicas do mod que guardam o inventário do jogador e depois devolvem (a psicose do Phantom Fantasia, a
    // possessão da Disputa Espiritual, o coração do Pinóquio, o item guardado da Yamato e da lança do Ignidraco, o
    // /megusmp_origins_restore): o que voltar para ele neste tick e no seguinte não conta como chegada proibida
    public static void allowArrivals(ServerPlayer player) {
        FREE_UNTIL.put(player.getUUID(), player.server.getTickCount() + 1);
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            menuChecks(player);
            arrivalCheck(player);
            // Os soltos passam para o espaço do cristal: o total não muda (só o que não couber e cair no chão sai)
            YgvarSlot.tick(player);
            HELD.put(player.getUUID(), held(player));
        }
    }

    // ===== A tela aberta =====

    private static void menuChecks(ServerPlayer player) {
        UUID id = player.getUUID();
        AbstractContainerMenu menu = player.containerMenu;
        if (menu == player.inventoryMenu) {
            LAST_MENU.remove(id);
            GUARDS.remove(id);
            return;
        }
        Integer last = LAST_MENU.put(id, menu.containerId);
        boolean opening = last == null || last != menu.containerId;
        if (opening) {
            GUARDS.remove(id);
        }
        if (exempt(player) || isTemporary(menu) || isAllowed(menu)) {
            return;
        }
        if (opening) {
            openingCheck(player, menu);
        } else {
            useCheck(player, menu);
        }
    }

    private static void openingCheck(ServerPlayer player, AbstractContainerMenu menu) {
        Map<String, Integer> removed = new LinkedHashMap<>();
        Set<ItemStack> own = null;
        for (Slot slot : menu.slots) {
            ItemStack stack = SafeSlots.item(slot);
            if (stack.isEmpty()) {
                continue;
            }
            if (own == null) {
                own = ownStacks(player);
            }
            if (!isStorage(slot, own)) {
                continue;
            }
            if (isCrystal(stack)) {
                int count = take(slot).getCount();
                if (count > 0) {
                    removed.merge(originOf(player, menu, slot), count, Integer::sum);
                }
            } else if (canSet(slot) && mayHoldItems(stack)) {
                ItemStack work = stack.copy();
                if (scanInside(work, 1, originOf(player, menu, slot), removed)) {
                    slot.set(work);
                    slot.setChanged();
                }
            }
        }
        if (removed.isEmpty()) {
            return;
        }
        int total = 0;
        for (Map.Entry<String, Integer> entry : removed.entrySet()) {
            YgvarLog.record(player, entry.getValue(), entry.getKey());
            total += entry.getValue();
        }
        menu.broadcastChanges();
        warnRemoved(player, total);
    }

    // Só volta para o jogador o que saiu dele neste tick (budget): um cristal que chegou ao baú aberto por automação
    // (um funil empurrando) não vai para quem está olhando; fica lá e some na próxima abertura. Com dois jogadores no
    // mesmo baú, quem colocou é quem recebe de volta, no tick dele
    private static void useCheck(ServerPlayer player, AbstractContainerMenu menu) {
        Guard guard = GUARDS.computeIfAbsent(player.getUUID(), id -> new Guard());
        int now = player.server.getTickCount();
        Set<ItemStack> own = null;
        Set<Integer> returned = null;
        int budget = -1;
        for (int index = 0; index < menu.slots.size(); index++) {
            Slot slot = menu.slots.get(index);
            if (!isCrystal(SafeSlots.item(slot)) || guard.playerSlots.contains(index)) {
                continue;
            }
            if (own == null) {
                own = ownStacks(player);
            }
            if (!isStorage(slot, own)) {
                continue;
            }
            if (budget < 0) {
                budget = Math.max(0, HELD.getOrDefault(player.getUUID(), 0) - held(player));
            }
            if (budget == 0) {
                continue;
            }
            // Devolveu em todos os ticks dos últimos 5s e já apareceu de novo: são slots do jogador que não foram
            // reconhecidos. Esses slots passam a ser ignorados nesta tela, em vez de tirar e devolver sem parar
            if (guard.lastReturnTick == now - 1 && guard.returnStreak >= LOOP_TICKS) {
                guard.playerSlots.add(index);
                guard.playerSlots.addAll(guard.lastReturnSlots);
                MeguSMPOrigins.LOGGER.warn("[YgvarCrystal] a tela {} parece ter slots do jogador não reconhecidos; "
                        + "slots ignorados nela. Se for uma tela temporária, coloque em ygvarIgnoredMenus",
                        menuName(menu));
                continue;
            }
            ItemStack taken = take(slot, budget);
            if (taken.isEmpty()) {
                continue;
            }
            budget -= taken.getCount();
            give(player, taken);
            if (returned == null) {
                returned = new HashSet<>();
            }
            returned.add(index);
        }
        if (returned != null) {
            guard.returnStreak = guard.lastReturnTick == now - 1 ? guard.returnStreak + 1 : 1;
            guard.lastReturnTick = now;
            guard.lastReturnSlots = returned;
            menu.broadcastChanges();
            player.displayClientMessage(Component.literal(YgvarConfig.returnedMessage()).withStyle(ChatFormatting.RED),
                    true);
        }
    }

    // ===== Regra de chegada =====

    // Se entrou mais cristal do que o crédito (o que entrou de forma legítima desde o último tick), o excesso entrou
    // por um caminho proibido: é apagado (primeiro do cursor, depois do inventário) e registrado
    private static void arrivalCheck(ServerPlayer player) {
        UUID id = player.getUUID();
        int held = held(player);
        Integer before = HELD.put(id, held);
        Integer credit = CREDIT.remove(id);
        if (before == null || held <= before + (credit == null ? 0 : credit) || freeNow(player) || exempt(player)
                || isAllowed(player.containerMenu)) {
            return;
        }
        int excess = held - before - (credit == null ? 0 : credit);
        int deleted = deleteHeld(player, excess);
        if (deleted <= 0) {
            return;
        }
        HELD.put(id, held - deleted);
        AbstractContainerMenu menu = player.containerMenu;
        BlockPos pos = player.blockPosition();
        String origin = menu != player.inventoryMenu ? menuName(menu)
                : "sem tela em " + pos.getX() + " " + pos.getY() + " " + pos.getZ();
        YgvarLog.record(player, deleted, origin);
        menu.broadcastChanges();
        warnRemoved(player, deleted);
    }

    private static boolean freeNow(ServerPlayer player) {
        int now = player.server.getTickCount();
        return now <= commandFreeUntil || now <= FREE_UNTIL.getOrDefault(player.getUUID(), Integer.MIN_VALUE);
    }

    // Os cristais que o jogador tem: o espaço do cristal (YgvarSlot), o inventário (com armadura e mão secundária), o
    // cursor e as grades temporárias (a de crafting do inventário e os slots de uma tela temporária aberta, menos os de
    // resultado, que são só a prévia)
    static int held(ServerPlayer player) {
        int count = YgvarSlot.count(player);
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            count += crystals(inventory.getItem(i));
        }
        AbstractContainerMenu menu = player.containerMenu;
        count += crystals(menu.getCarried());
        CraftingContainer grid = player.inventoryMenu.getCraftSlots();
        for (int i = 0; i < grid.getContainerSize(); i++) {
            count += crystals(grid.getItem(i));
        }
        if (menu != player.inventoryMenu) {
            Set<ItemStack> own = null;
            boolean temporary = isTemporary(menu);
            for (Slot slot : menu.slots) {
                if (!isCrystal(SafeSlots.item(slot)) || isResult(slot)) {
                    continue;
                }
                if (own == null) {
                    own = ownStacks(player);
                }
                if (isHeldTemporary(slot, own, temporary)) {
                    count += SafeSlots.item(slot).getCount();
                }
            }
        }
        return count;
    }

    // Um slot da tela aberta que guarda o item só até ela fechar (e não é do inventário, que já foi contado)
    private static boolean isHeldTemporary(Slot slot, Set<ItemStack> own, boolean temporaryMenu) {
        if (isPlayerSlot(slot, own) || slot.container instanceof BlockEntity) {
            return false;
        }
        return temporaryMenu || slot.container instanceof CraftingContainer;
    }

    private static boolean isResult(Slot slot) {
        return slot instanceof ResultSlot || slot instanceof MerchantResultSlot || slot.container instanceof ResultContainer;
    }

    private static int crystals(ItemStack stack) {
        return isCrystal(stack) ? stack.getCount() : 0;
    }

    // Apaga até amount cristais: o cursor, o inventário e, por último, as grades temporárias (nunca o espaço do cristal).
    // Devolve quantos apagou. Também usado pelo YgvarSlot para passar os soltos para o espaço
    static int deleteHeld(ServerPlayer player, int amount) {
        int left = amount;
        AbstractContainerMenu menu = player.containerMenu;
        ItemStack carried = menu.getCarried();
        if (isCrystal(carried)) {
            int n = Math.min(left, carried.getCount());
            carried.shrink(n);
            left -= n;
            if (carried.isEmpty()) {
                menu.setCarried(ItemStack.EMPTY);
            }
        }
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize() && left > 0; i++) {
            ItemStack stack = inventory.getItem(i);
            if (isCrystal(stack)) {
                int n = Math.min(left, stack.getCount());
                stack.shrink(n);
                left -= n;
                if (stack.isEmpty()) {
                    inventory.setItem(i, ItemStack.EMPTY);
                }
                inventory.setChanged();
            }
        }
        CraftingContainer grid = player.inventoryMenu.getCraftSlots();
        for (int i = 0; i < grid.getContainerSize() && left > 0; i++) {
            ItemStack stack = grid.getItem(i);
            if (isCrystal(stack)) {
                int n = Math.min(left, stack.getCount());
                grid.removeItem(i, n);
                left -= n;
            }
        }
        if (left > 0 && menu != player.inventoryMenu) {
            Set<ItemStack> own = ownStacks(player);
            boolean temporary = isTemporary(menu);
            for (Slot slot : menu.slots) {
                if (left <= 0) {
                    break;
                }
                ItemStack stack = SafeSlots.item(slot);
                if (isCrystal(stack) && !isResult(slot) && isHeldTemporary(slot, own, temporary)) {
                    left -= slot.remove(Math.min(left, stack.getCount())).getCount();
                    slot.setChanged();
                }
            }
        }
        return amount - left;
    }

    // Pegar do chão é legítimo
    @SubscribeEvent
    public static void onPickup(ItemEntityPickupEvent.Post event) {
        if (!(event.getPlayer() instanceof ServerPlayer player) || !isCrystal(event.getOriginalStack())) {
            return;
        }
        ItemStack current = event.getCurrentStack();
        int picked = event.getOriginalStack().getCount() - (isCrystal(current) ? current.getCount() : 0);
        if (picked > 0) {
            addCredit(player, picked);
        }
    }

    // Comando de admin (permissão 2 ou mais) com ygvar_crystal no texto, como o /give: libera todos neste tick e no
    // seguinte
    @SubscribeEvent
    public static void onCommand(CommandEvent event) {
        ParseResults<CommandSourceStack> parse = event.getParseResults();
        CommandSourceStack source = parse.getContext().getSource();
        if (source.hasPermission(2) && parse.getReader().getString().contains("ygvar_crystal")) {
            commandFreeUntil = source.getServer().getTickCount() + 1;
        }
    }

    static void addCredit(ServerPlayer player, int amount) {
        CREDIT.merge(player.getUUID(), amount, Integer::sum);
    }

    // ===== O que conta como armazenamento =====

    private static boolean isTemporary(AbstractContainerMenu menu) {
        if (TEMPORARY_MENUS.contains(menu.getClass())) {
            return true;
        }
        ResourceLocation type = menuType(menu);
        return type != null && YgvarConfig.ignoredMenus().contains(type.toString());
    }

    // As telas em que o cristal pode entrar à vontade (ygvarMenusPermitidos: o corpo do Corpse)
    private static boolean isAllowed(AbstractContainerMenu menu) {
        ResourceLocation type = menuType(menu);
        return type != null && YgvarConfig.allowedMenus().contains(type.toString());
    }

    // own: os stacks do inventário do jogador (pela identidade do objeto), para reconhecer os slots dele mesmo quando
    // um mod os embrulha de um jeito desconhecido
    private static boolean isPlayerSlot(Slot slot, Set<ItemStack> own) {
        Container container = slot.container;
        if (container instanceof Inventory) {
            return true;
        }
        if (container instanceof BlockEntity) {
            return false;
        }
        if (slot.getClass().getName().startsWith("top.theillusivec4.curios")) {
            return true;
        }
        if (slot instanceof SlotItemHandler handlerSlot && isPlayerHandler(handlerSlot.getItemHandler(), 0)) {
            return true;
        }
        ItemStack item = SafeSlots.item(slot);
        return !item.isEmpty() && own.contains(item);
    }

    private static boolean isStorage(Slot slot, Set<ItemStack> own) {
        if (isPlayerSlot(slot, own)) {
            return false;
        }
        Container container = slot.container;
        // Um block entity guarda o que tem dentro, mesmo sendo uma grade de crafting (o Crafter)
        if (container instanceof BlockEntity) {
            return true;
        }
        return !(container instanceof CraftingContainer || container instanceof ResultContainer);
    }

    private static boolean isPlayerHandler(IItemHandler handler, int depth) {
        if (handler instanceof PlayerInvWrapper || handler instanceof PlayerMainInvWrapper
                || handler instanceof PlayerArmorInvWrapper || handler instanceof PlayerOffhandInvWrapper) {
            return true;
        }
        if (handler instanceof InvWrapper wrapper) {
            return wrapper.getInv() instanceof Inventory;
        }
        if (handler instanceof CombinedInvWrapper combined && depth < 4) {
            for (IItemHandler part : combinedParts(combined)) {
                if (isPlayerHandler(part, depth + 1)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static IItemHandler[] combinedParts(CombinedInvWrapper combined) {
        if (!combinedHandlersLooked) {
            combinedHandlersLooked = true;
            try {
                combinedHandlers = CombinedInvWrapper.class.getDeclaredField("itemHandler");
                combinedHandlers.setAccessible(true);
            } catch (ReflectiveOperationException | RuntimeException e) {
                MeguSMPOrigins.LOGGER.warn("[YgvarCrystal] não deu para ler o CombinedInvWrapper", e);
            }
        }
        if (combinedHandlers != null) {
            try {
                return (IItemHandler[]) combinedHandlers.get(combined);
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
        }
        return new IItemHandler[0];
    }

    private static Set<ItemStack> ownStacks(ServerPlayer player) {
        Set<ItemStack> own = Collections.newSetFromMap(new IdentityHashMap<>());
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty()) {
                own.add(stack);
            }
        }
        return own;
    }

    // ===== Tirar e devolver =====

    // Tira o stack inteiro do slot e devolve o que saiu
    private static ItemStack take(Slot slot) {
        return take(slot, SafeSlots.item(slot).getCount());
    }

    // Tira até amount do slot e devolve o que saiu
    private static ItemStack take(Slot slot, int amount) {
        ItemStack stack = SafeSlots.item(slot);
        int n = Math.min(amount, stack.getCount());
        if (!canSet(slot)) {
            return slot.remove(n);
        }
        ItemStack taken = stack.copyWithCount(n);
        slot.set(n >= stack.getCount() ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - n));
        slot.setChanged();
        return taken;
    }

    // O SlotItemHandler só aceita set com um handler modificável
    private static boolean canSet(Slot slot) {
        return !(slot instanceof SlotItemHandler handlerSlot) || handlerSlot.getItemHandler() instanceof IItemHandlerModifiable;
    }

    // A devolução da checagem de uso: o que entrou no inventário vira crédito na regra de chegada
    private static void give(ServerPlayer player, ItemStack stack) {
        int before = stack.getCount();
        player.getInventory().add(stack);
        addCredit(player, before - stack.getCount());
        if (!stack.isEmpty()) {
            player.drop(stack, false);
        }
    }

    private static void warnRemoved(ServerPlayer player, int count) {
        player.sendSystemMessage(Component.literal(YgvarConfig.removedMessage(count)).withStyle(ChatFormatting.RED));
    }

    // ===== Dentro dos itens =====

    private static boolean mayHoldItems(ItemStack stack) {
        return stack.has(DataComponents.CONTAINER) || stack.getCapability(Capabilities.ItemHandler.ITEM) != null;
    }

    // Apaga os cristais dentro do item (o componente de container, como a shulker em item, e a capability de itens,
    // como as mochilas), descendo até MAX_DEPTH níveis. Anota em removed por origem; true se mexeu no item
    private static boolean scanInside(ItemStack stack, int depth, String origin, Map<String, Integer> removed) {
        boolean changed = false;
        String here = itemId(stack) + " dentro de " + origin;
        ItemContainerContents contents = stack.get(DataComponents.CONTAINER);
        if (contents != null && contents.getSlots() > 0) {
            NonNullList<ItemStack> items = NonNullList.withSize(contents.getSlots(), ItemStack.EMPTY);
            contents.copyInto(items);
            boolean inner = false;
            for (int i = 0; i < items.size(); i++) {
                ItemStack item = items.get(i);
                if (isCrystal(item)) {
                    removed.merge(here, item.getCount(), Integer::sum);
                    items.set(i, ItemStack.EMPTY);
                    inner = true;
                } else if (!item.isEmpty() && depth < MAX_DEPTH && scanInside(item, depth + 1, here, removed)) {
                    inner = true;
                }
            }
            if (inner) {
                stack.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(items));
                changed = true;
            }
        }
        IItemHandler handler = stack.getCapability(Capabilities.ItemHandler.ITEM);
        if (handler != null) {
            for (int i = 0; i < handler.getSlots(); i++) {
                ItemStack item = handler.getStackInSlot(i);
                if (item.isEmpty()) {
                    continue;
                }
                if (isCrystal(item)) {
                    ItemStack out = handler.extractItem(i, item.getCount(), false);
                    if (!out.isEmpty()) {
                        removed.merge(here, out.getCount(), Integer::sum);
                        changed = true;
                    }
                } else if (depth < MAX_DEPTH && handler instanceof IItemHandlerModifiable modifiable
                        && mayHoldItems(item)) {
                    ItemStack work = item.copy();
                    if (scanInside(work, depth + 1, here, removed)) {
                        modifiable.setStackInSlot(i, work);
                        changed = true;
                    }
                }
            }
        }
        return changed;
    }

    // ===== Login =====

    // A limpeza da ender chest e de dentro dos itens; depois dela, a quantidade inicial da regra de chegada
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!exempt(player)) {
            cleanOnLogin(player);
        }
        HELD.put(player.getUUID(), held(player));
    }

    private static void cleanOnLogin(ServerPlayer player) {
        Map<String, Integer> removed = new LinkedHashMap<>();
        String name = player.getGameProfile().getName();
        String enderOrigin = "ender_chest de " + name;
        PlayerEnderChestContainer ender = player.getEnderChestInventory();
        for (int i = 0; i < ender.getContainerSize(); i++) {
            ItemStack stack = ender.getItem(i);
            if (isCrystal(stack)) {
                removed.merge(enderOrigin, stack.getCount(), Integer::sum);
                ender.setItem(i, ItemStack.EMPTY);
            } else if (!stack.isEmpty() && mayHoldItems(stack)) {
                ItemStack work = stack.copy();
                if (scanInside(work, 1, enderOrigin, removed)) {
                    ender.setItem(i, work);
                }
            }
        }
        // Soltos no inventário os cristais ficam; só os de dentro dos itens saem
        String inventoryOrigin = "inventário de " + name;
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty() && !isCrystal(stack) && mayHoldItems(stack)) {
                ItemStack work = stack.copy();
                if (scanInside(work, 1, inventoryOrigin, removed)) {
                    inventory.setItem(i, work);
                }
            }
        }
        removed.forEach((origin, count) -> YgvarLog.record(player, count, origin));
    }

    // ===== De onde saíram =====

    private static String originOf(ServerPlayer player, AbstractContainerMenu menu, Slot slot) {
        Container container = slot.container;
        if (container instanceof PlayerEnderChestContainer) {
            return "ender_chest de " + player.getGameProfile().getName();
        }
        if (container instanceof CompoundContainer compound) {
            Container half = half(compound, slot.getContainerSlot());
            if (half != null) {
                container = half;
            }
        }
        if (container instanceof BlockEntity blockEntity && blockEntity.getLevel() != null) {
            return blockDescription(blockEntity.getLevel(), blockEntity.getBlockPos());
        }
        if (container instanceof Entity entity) {
            return entityDescription(entity);
        }
        if (menu instanceof HorseInventoryMenu && field(menu, HorseInventoryMenu.class, "horse") instanceof Entity horse) {
            return entityDescription(horse);
        }
        // Telas de mods (SlotItemHandler): o bloco em que ele acabou de clicar, se ele tiver um block entity
        Click click = LAST_CLICK.get(player.getUUID());
        if (click != null && click.dimension() == player.level().dimension()
                && player.server.getTickCount() - click.tick() <= CLICK_TICKS
                && player.level().getBlockEntity(click.pos()) != null) {
            return blockDescription(player.level(), click.pos());
        }
        BlockPos pos = player.blockPosition();
        return menuName(menu) + " em " + pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    @Nullable
    private static Container half(CompoundContainer compound, int slot) {
        if (!(field(compound, CompoundContainer.class, "container1") instanceof Container first)) {
            return null;
        }
        return slot < first.getContainerSize() ? first
                : field(compound, CompoundContainer.class, "container2") instanceof Container second ? second : null;
    }

    @Nullable
    private static Object field(Object owner, Class<?> type, String name) {
        try {
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(owner);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private static String blockDescription(Level level, BlockPos pos) {
        return BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()) + " em " + pos.getX() + " " + pos.getY()
                + " " + pos.getZ();
    }

    private static String entityDescription(Entity entity) {
        BlockPos pos = entity.blockPosition();
        return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()) + " em " + pos.getX() + " " + pos.getY() + " "
                + pos.getZ();
    }

    private static String itemId(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    // O inventário e outras telas sem tipo registrado lançam exceção em getType()
    @Nullable
    private static ResourceLocation menuType(AbstractContainerMenu menu) {
        try {
            return BuiltInRegistries.MENU.getKey(menu.getType());
        } catch (UnsupportedOperationException e) {
            return null;
        }
    }

    private static String menuName(AbstractContainerMenu menu) {
        ResourceLocation type = menuType(menu);
        return type != null ? type.toString() : menu.getClass().getSimpleName();
    }

    // ===== Item frame, armor stand, allay e decorated pot =====

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (blocksPlacing(event.getEntity(), event.getItemStack(), event.getTarget())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    @SubscribeEvent
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (blocksPlacing(event.getEntity(), event.getItemStack(), event.getTarget())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    private static boolean blocksPlacing(Player player, ItemStack stack, Entity target) {
        return player instanceof ServerPlayer serverPlayer && isCrystal(stack)
                && (target instanceof ItemFrame || target instanceof ArmorStand || target instanceof Allay)
                && !exempt(serverPlayer);
    }

    // Só o decorated pot: os outros blocos (um baú, por exemplo) abrem normalmente com o cristal na mão. Também anota o
    // bloco clicado, para saber de onde vêm os cristais de uma tela de mod que abrir logo depois
    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ServerLevel level = player.serverLevel();
        LAST_CLICK.put(player.getUUID(), new Click(level.dimension(), event.getPos(), player.server.getTickCount()));
        if (isCrystal(event.getItemStack()) && level.getBlockState(event.getPos()).is(Blocks.DECORATED_POT)
                && !exempt(player)) {
            event.setUseItem(TriState.FALSE);
            event.setUseBlock(TriState.FALSE);
        }
    }

    // ===== Saída e desligamento =====

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        LAST_MENU.remove(id);
        GUARDS.remove(id);
        LAST_CLICK.remove(id);
        HELD.remove(id);
        CREDIT.remove(id);
        FREE_UNTIL.remove(id);
    }

    // O relógio do servidor recomeça num mundo novo (jogo sozinho)
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        LAST_MENU.clear();
        GUARDS.clear();
        LAST_CLICK.clear();
        HELD.clear();
        CREDIT.clear();
        FREE_UNTIL.clear();
        commandFreeUntil = Integer.MIN_VALUE;
    }
}
