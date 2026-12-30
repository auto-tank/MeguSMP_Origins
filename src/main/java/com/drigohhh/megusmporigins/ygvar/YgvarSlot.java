package com.drigohhh.megusmporigins.ygvar;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.anjo.Angels;
import com.drigohhh.megusmporigins.corrompido.Corrupted;
import com.drigohhh.megusmporigins.network.YgvarSlotSyncPayload;
import com.drigohhh.megusmporigins.registry.itens.ItensRegistry;
import com.drigohhh.megusmporigins.registry.ygvar.YgvarRegistry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// O espaço do Cristal de Ygvar: um espaço a mais no inventário, só para o cristal (até 64), de quem tem origin (o
// atributo megusmp_origins:ygvar_slot, do power oculto que está em todas as origins; ver YgvarRegistry). Como o espaço
// da Ignidraco, é virtual: o servidor guarda só a contagem e o cliente o desenha na tela do inventário, abaixo do
// espaço da Ignidraco (ygvar/client/YgvarSlotClient). Fora da hotbar.
// - Todo cristal vai para o espaço: pego do chão, ganho por /give, devolvido por mecânica do mod ou tirado do corpo do
//   Corpse. Um que aparecer no inventário, no cursor ou nas grades temporárias passa para o espaço no mesmo tick. Com
//   o espaço cheio, o que sobra cai no chão (e cristal no chão não é pego).
// - Clique no espaço (tela do inventário): solta 1 cristal no chão; Shift + clique solta todos (YgvarSlotClickPayload).
// - Os Anjos e quem está no criativo com OP (com ygvarIgnorarCriativoOp ligada) podem segurar o cristal como item normal:
//   os soltos não são puxados para o espaço e pegar do chão vai para o inventário. O que já está no espaço fica lá.
// - Os Corrompidos também (os cristais fazem parte do corpo deles, ver Corrupted), mas o espaço deles fica trancado
//   (preto, no cliente): o que estiver nele vai para o inventário.
// - Morte: os cristais caem como o resto do inventário (vão para o corpo do Corpse); com keepInventory ficam no espaço.
// - Perdeu a origin: depois de 5s sem o atributo, o que estava no espaço vai para o inventário (ou cai no chão).
// - A regra de chegada (YgvarRestriction) conta o espaço junto com o resto do que o jogador tem.
// API para scripts (KubeJS), só no servidor, com o jogador (ServerPlayer): count, get, set, add, remove e hasSlot.
// Ela mexe só no espaço; o que set/add derem acima de 64 cai no chão aos pés do jogador.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class YgvarSlot {
    public static final int MAX = 64;
    // Tempo seguido sem o atributo até esvaziar o espaço. A folga cobre o login, antes de o NeoOrigins aplicar o atributo
    private static final int LOST_SLOT_TICKS = 5 * 20;

    // Só no servidor: há quantos ticks cada um está sem o atributo (com cristais no espaço) e a última contagem enviada
    // ao cliente dele
    private static final Map<UUID, Integer> NO_SLOT_TICKS = new HashMap<>();
    private static final Map<UUID, Integer> SENT = new HashMap<>();

    private YgvarSlot() {}

    // ===== API =====

    // Se o jogador tem o espaço (tem origin)
    public static boolean hasSlot(Player player) {
        return player.getAttributeValue(YgvarRegistry.YGVAR_SLOT) > 0;
    }

    // Quantos cristais estão no espaço
    public static int count(Player player) {
        return player.getData(YgvarRegistry.SLOT_COUNT);
    }

    // Uma cópia do que está no espaço (vazio = nenhum cristal)
    public static ItemStack get(Player player) {
        int count = count(player);
        return count <= 0 ? ItemStack.EMPTY : crystals(count);
    }

    // Troca o que está no espaço: vazio ou Cristal de Ygvar (outro item lança IllegalArgumentException). Acima de 64,
    // o excesso cai no chão
    public static void set(Player player, ItemStack stack) {
        if (!stack.isEmpty() && !isCrystal(stack)) {
            throw new IllegalArgumentException("O espaço do Cristal de Ygvar só aceita Cristal de Ygvar: " + stack);
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        int wanted = stack.isEmpty() ? 0 : stack.getCount();
        int kept = Math.min(wanted, MAX);
        int before = count(serverPlayer);
        store(serverPlayer, kept);
        if (kept > before) {
            YgvarRestriction.addCredit(serverPlayer, kept - before);
        }
        dropAtFeet(serverPlayer, wanted - kept);
    }

    // Põe cristais no espaço; devolve quantos entraram (o resto cai no chão)
    public static int add(Player player, int amount) {
        if (!(player instanceof ServerPlayer serverPlayer) || amount <= 0) {
            return 0;
        }
        int before = count(serverPlayer);
        int added = Math.min(amount, MAX - before);
        if (added > 0) {
            store(serverPlayer, before + added);
            YgvarRestriction.addCredit(serverPlayer, added);
        }
        dropAtFeet(serverPlayer, amount - Math.max(added, 0));
        return Math.max(added, 0);
    }

    // Tira até amount cristais do espaço (apagados); devolve quantos saíram
    public static int remove(Player player, int amount) {
        if (!(player instanceof ServerPlayer serverPlayer) || amount <= 0) {
            return 0;
        }
        int before = count(serverPlayer);
        int removed = Math.min(amount, before);
        if (removed > 0) {
            store(serverPlayer, before - removed);
        }
        return removed;
    }

    // Pode segurar o cristal como item normal (os soltos não vão para o espaço): Anjos, Corrompidos e criativo de OP
    public static boolean canHoldLoose(ServerPlayer player) {
        return Angels.isAngel(player) || Corrupted.isCorrupted(player)
                || (YgvarConfig.ignoreCreativeOp() && player.isCreative() && player.hasPermissions(2));
    }

    // ===== Por dentro =====

    static boolean isCrystal(ItemStack stack) {
        return stack.is(ItensRegistry.YGVAR_CRYSTAL.get());
    }

    private static ItemStack crystals(int count) {
        return new ItemStack(ItensRegistry.YGVAR_CRYSTAL.get(), count);
    }

    private static void store(ServerPlayer player, int count) {
        player.setData(YgvarRegistry.SLOT_COUNT, Math.max(0, Math.min(count, MAX)));
        sync(player);
    }

    private static void sync(ServerPlayer player) {
        int count = count(player);
        Integer sent = SENT.put(player.getUUID(), count);
        if (sent == null || sent != count) {
            YgvarSlotSyncPayload.send(player, count);
        }
    }

    // Em stacks de 64, aos pés do jogador
    private static void dropAtFeet(ServerPlayer player, int amount) {
        while (amount > 0) {
            int n = Math.min(amount, MAX);
            player.drop(crystals(n), false, false);
            amount -= n;
        }
    }

    // Chamado pela YgvarRestriction todo tick, logo depois da regra de chegada (o que já passou por ela é legítimo)
    static void tick(ServerPlayer player) {
        UUID id = player.getUUID();
        if (hasSlot(player)) {
            NO_SLOT_TICKS.remove(id);
            if (Corrupted.isCorrupted(player) && count(player) > 0) {
                // O espaço do Corrompido é trancado: o que estiver nele vai para o inventário (o que não couber espera
                // espaço, sem cair no chão)
                int count = count(player);
                store(player, 0);
                Corrupted.giveBack(player, count);
            } else if (!canHoldLoose(player)) {
                absorb(player);
            }
        } else if (count(player) <= 0) {
            NO_SLOT_TICKS.remove(id);
        } else if (NO_SLOT_TICKS.merge(id, 1, Integer::sum) >= LOST_SLOT_TICKS) {
            // Perdeu a origin: o que estava no espaço vai para o inventário (sem crédito: o total não muda)
            NO_SLOT_TICKS.remove(id);
            ItemStack stack = crystals(count(player));
            store(player, 0);
            player.getInventory().add(stack);
            if (!stack.isEmpty()) {
                player.drop(stack, false, false);
            }
        }
        sync(player);
    }

    // Os cristais soltos (inventário, cursor, grades temporárias) passam para o espaço; o que não couber cai no chão
    private static void absorb(ServerPlayer player) {
        int loose = YgvarRestriction.held(player) - count(player);
        if (loose <= 0) {
            return;
        }
        int taken = YgvarRestriction.deleteHeld(player, loose);
        if (taken <= 0) {
            return;
        }
        int before = count(player);
        int added = Math.min(taken, MAX - before);
        store(player, before + added);
        dropAtFeet(player, taken - added);
        player.containerMenu.broadcastChanges();
    }

    // O clique no espaço: solta 1 cristal (ou todos) no chão, como o Q
    public static void dropFromSlot(ServerPlayer player, boolean all) {
        int count = count(player);
        if (count <= 0 || !hasSlot(player) || Corrupted.isCorrupted(player)) {
            return;
        }
        int n = all ? count : 1;
        store(player, count - n);
        player.drop(crystals(n), false, true);
    }

    // ===== Pegar do chão =====

    // Direto para o espaço, sem passar pelo inventário. Com o espaço cheio o cristal fica no chão. Segue as regras do
    // vanilla (tempo para pegar e item reservado a outro jogador)
    @SubscribeEvent
    public static void onPickup(ItemEntityPickupEvent.Pre event) {
        if (!(event.getPlayer() instanceof ServerPlayer player) || !hasSlot(player) || canHoldLoose(player)) {
            return;
        }
        ItemEntity item = event.getItemEntity();
        ItemStack stack = item.getItem();
        if (!isCrystal(stack)) {
            return;
        }
        event.setCanPickup(TriState.FALSE);
        if (item.hasPickUpDelay() || (item.getTarget() != null && !item.getTarget().equals(player.getUUID()))) {
            return;
        }
        int before = count(player);
        int n = Math.min(stack.getCount(), MAX - before);
        if (n <= 0) {
            return;
        }
        store(player, before + n);
        YgvarRestriction.addCredit(player, n);
        player.take(item, n);
        player.awardStat(Stats.ITEM_PICKED_UP.get(stack.getItem()), n);
        stack.shrink(n);
        if (stack.isEmpty()) {
            item.discard();
        } else {
            item.setItem(stack.copy());
        }
    }

    // ===== Morte =====

    // Antes do Corpse (LOWEST), que leva os drops para o corpo. Com keepInventory, ficam no espaço
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onDrops(LivingDropsEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        int count = count(player);
        if (count <= 0 || player.serverLevel().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) {
            return;
        }
        player.setData(YgvarRegistry.SLOT_COUNT, 0);
        ItemEntity item = new ItemEntity(player.level(), player.getX(), player.getEyeY() - 0.3, player.getZ(), crystals(count));
        item.setDefaultPickUpDelay();
        event.getDrops().add(item);
    }

    // O que ficou no espaço passa para o corpo novo: keepInventory, voltar do End, ou uma morte em que os drops não
    // aconteceram (o que caiu já zerou o espaço)
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        int count = count(event.getOriginal());
        if (count > 0) {
            event.getEntity().setData(YgvarRegistry.SLOT_COUNT, count);
        }
        if (!event.isWasDeath()) {
            keepSlotAttribute(event.getOriginal(), event.getEntity());
        }
    }

    // Voltar do End (créditos) troca o corpo sem morte, e o vanilla só copia os valores base dos atributos, não os
    // modificadores: o corpo novo nascia sem o modificador do espaço (que vem do power do NeoOrigins) até um relog ou
    // uma troca de dimensão, e nesse meio tempo o jogador pegava cristais no inventário. Aqui o modificador passa para o
    // corpo novo junto; o NeoOrigins vê que ele já está lá e não aplica de novo
    private static void keepSlotAttribute(Player original, Player clone) {
        AttributeInstance from = original.getAttribute(YgvarRegistry.YGVAR_SLOT);
        AttributeInstance to = clone.getAttribute(YgvarRegistry.YGVAR_SLOT);
        if (from == null || to == null) {
            return;
        }
        for (AttributeModifier modifier : from.getModifiers()) {
            if (to.getModifier(modifier.id()) == null) {
                to.addPermanentModifier(modifier);
            }
        }
    }

    // ===== Sincronia =====

    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        SENT.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        SENT.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        SENT.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        SENT.remove(event.getEntity().getUUID());
        NO_SLOT_TICKS.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        SENT.clear();
        NO_SLOT_TICKS.clear();
    }
}
