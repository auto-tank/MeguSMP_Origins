package com.drigohhh.megusmporigins.elderdragon;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.anjo.Angels;
import com.drigohhh.megusmporigins.entity.elderdragon.ThrownIgnidracoEntity;
import com.drigohhh.megusmporigins.item.elderdragon.IgnidracoItem;
import com.drigohhh.megusmporigins.network.IgnidracoSyncPayload;
import com.drigohhh.megusmporigins.registry.elderdragon.ElderDragonRegistry;
import com.drigohhh.megusmporigins.skillclock.KeyPress;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import com.drigohhh.megusmporigins.util.Soulbound;
import com.drigohhh.megusmporigins.util.WeaponStash;
import com.drigohhh.megusmporigins.util.WeaponUpgrades;
import net.minecraft.commands.Commands;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.block.DecoratedPotBlock;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.GrindstoneEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingSwapItemsEvent;
import net.neoforged.neoforge.event.entity.player.AnvilRepairEvent;
import net.neoforged.neoforge.event.entity.player.CriticalHitEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// Ignidraco, a lança do Chooser of the Elder Dragon (a tecla do NeoOrigins só roda /megusmp_origins_ignidraco).
// - Espaço exclusivo: a lança não ocupa espaço no inventário. Ela fica num espaço virtual, desenhado ao lado da hotbar e
//   na tela do inventário (IgnidracoClient), e só existe como item enquanto está na mão.
// - Sacar (tecla ou clique no espaço, na tela do inventário): a lança vai para o espaço selecionado da hotbar, e o que
//   estava ali fica guardado (STASH) e volta para o mesmo espaço quando ela sai da mão. Guardar: a tecla de novo, trocar
//   de espaço na hotbar, abrir um baú ou outro menu, morrer, sair do jogo ou deixar de ser Chooser. Se a lança for parar
//   em qualquer outro lugar, ela some de lá e volta para o espaço exclusivo (IgnidracoItem).
// - Arremesso (segurar o clique direito e soltar): a mão fica vazia esperando a volta. Se ao voltar você ainda estiver
//   no mesmo espaço, com ele vazio, ela volta para a mão; senão, para o espaço exclusivo (e o item guardado volta assim
//   que você troca de espaço). Com a lança cravada, a tecla puxa você até ela (ThrownIgnidracoEntity).
// - Bigorna: com a lança na mão ao abrir uma bigorna, ela pode ir para a bigorna (só lá ela pode ser pega com o mouse)
//   e receber livros de encantamento de espada. O que sai da bigorna vira a lança dali em diante (SPEAR). Ao fechar a
//   bigorna, ela volta para o espaço exclusivo.
// - Pedra de amolar: do mesmo jeito, ela pode ir para lá e perder os encantamentos, devolvendo XP como uma espada.
// - Passiva: com a lança na mão, imune a fogo e lava.
// - Contra Anjos: no máximo 20 de dano por acerto (golpe ou arremesso); o crítico aumenta esse teto normalmente.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Ignidraco {
    private static final float THROW_VELOCITY = 2.8f;
    private static final int DAMAGE_REFRESH_TICKS = 10;
    private static final int STACK_SYNC_TICKS = 10;

    // Só no servidor: onde está a lança de cada Chooser
    private static final class Holster {
        // Espaço da hotbar onde a lança está (na mão) ou estava (arremessada, com a mão esperando a volta); -1 = nenhum
        int slot = -1;
        boolean inHand;
        @Nullable
        ThrownIgnidracoEntity thrown;
        // Com uma bigorna ou pedra de amolar aberta (ela pode estar em qualquer lugar até o menu fechar)
        boolean upgrading;
        // O último estado mandado ao cliente (o espaço virtual)
        byte syncedState = -1;
        long syncedStuckUntil;
        @Nullable
        ItemStack syncedStack;
    }

    private static final Map<UUID, Holster> HOLSTERS = new HashMap<>();
    private static final KeyPress KEY = new KeyPress();

    // Dano máximo de um acerto da lança num Anjo, antes do crítico
    private static final float ANGEL_DAMAGE_CAP = 20.0f;

    // O crítico do golpe em andamento num Anjo (o alvo e o tick, para valer só para aquele acerto)
    private record AngelCrit(int targetId, long gameTime, float multiplier) {}

    private static final Map<UUID, AngelCrit> ANGEL_CRITS = PlayerMemory.untilLogout();

    private Ignidraco() {}

    // Vale nos dois lados: o atributo é sincronizado
    public static boolean isChooser(Player player) {
        return player.getAttributeValue(ElderDragonRegistry.ELDER_DRAGON) > 0;
    }

    private static Holster holster(ServerPlayer player) {
        return HOLSTERS.computeIfAbsent(player.getUUID(), id -> new Holster());
    }

    // A lança só existe na mão do dono, no espaço em que foi sacada (ou em qualquer lugar com a bigorna ou a
    // pedra de amolar aberta)
    public static boolean isValidHere(ServerPlayer player, ItemStack stack, int slot) {
        Holster holster = HOLSTERS.get(player.getUUID());
        if (holster == null || !isChooser(player)) {
            return false;
        }
        if (holster.upgrading) {
            return true;
        }
        Inventory inventory = player.getInventory();
        return holster.inHand && slot == holster.slot && slot < inventory.items.size() && inventory.items.get(slot) == stack;
    }

    // Nos dois lados: com a bigorna ou a pedra de amolar aberta a lança pode ser pega com o mouse
    public static boolean canMoveWithMouse(Player player) {
        return WeaponUpgrades.isUpgradeMenu(player.containerMenu);
    }

    public static boolean isHoldingSpear(ServerPlayer player) {
        Holster holster = HOLSTERS.get(player.getUUID());
        return holster != null && holster.inHand && player.getMainHandItem().getItem() instanceof IgnidracoItem;
    }

    // A lança como ela está agora: a da bigorna (ou a nova) com o dano do nível atual
    public static ItemStack createSpear(Player player) {
        ItemStack template = player.getData(ElderDragonRegistry.SPEAR);
        ItemStack spear = template.isEmpty() ? new ItemStack(ElderDragonRegistry.IGNIDRACO.get()) : template.copyWithCount(1);
        spear.set(DataComponents.ATTRIBUTE_MODIFIERS, IgnidracoItem.attributes(IgnidracoItem.damageBonus(player.experienceLevel)));
        return spear;
    }

    // ===== A tecla =====

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_ignidraco")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    press(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static void press(ServerPlayer player) {
        if (!isChooser(player) || !KEY.isFresh(player)) {
            return;
        }
        Holster holster = holster(player);
        if (holster.thrown != null) {
            String problem = holster.thrown.startPull(player);
            if (problem != null) {
                player.displayClientMessage(Component.literal(problem), true);
            }
            return;
        }
        toggle(player);
    }

    // A tecla sem lança arremessada, ou o clique no espaço exclusivo na tela do inventário: saca ou guarda
    public static void toggle(ServerPlayer player) {
        if (!isChooser(player)) {
            return;
        }
        Holster holster = holster(player);
        if (holster.thrown != null || holster.upgrading) {
            return;
        }
        if (holster.inHand) {
            store(player, holster);
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ARMOR_EQUIP_GENERIC.value(), SoundSource.PLAYERS, 0.8f, 0.8f);
        } else {
            draw(player, holster);
        }
    }

    // ===== Sacar e guardar =====

    private static void draw(ServerPlayer player, Holster holster) {
        if (player.isSpectator() || player.isDeadOrDying() || player.containerMenu != player.inventoryMenu) {
            return;
        }
        // Sobra de antes (não deveria existir): volta para o inventário antes de guardar outro
        WeaponStash.giveBack(player, ElderDragonRegistry.STASH, -1);
        Inventory inventory = player.getInventory();
        int slot = inventory.selected;
        player.setData(ElderDragonRegistry.STASH, inventory.getItem(slot));
        inventory.setItem(slot, createSpear(player));
        holster.slot = slot;
        holster.inHand = true;
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ARMOR_EQUIP_NETHERITE.value(), SoundSource.PLAYERS, 1.0f, 0.8f);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.4f, 1.4f);
    }

    // Tira a lança de onde estiver e devolve o item guardado ao espaço dela
    private static void store(ServerPlayer player, Holster holster) {
        if (holster.upgrading) {
            // Saindo da bigorna ou da pedra de amolar: a lança que estiver com ele (a que saiu de lá) vira a dele
            holster.upgrading = false;
            adoptFromInventory(player);
        }
        removeCopies(player);
        holster.inHand = false;
        WeaponStash.giveBack(player, ElderDragonRegistry.STASH, holster.slot);
        holster.slot = -1;
    }

    private static void removeCopies(ServerPlayer player) {
        Soulbound.removeAll(player, stack -> stack.getItem() instanceof IgnidracoItem);
    }

    // O cliente tira o item da mão sozinho ao apertar Q: o espaço é marcado como diferente para ser reenviado
    public static void resyncSelected(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        player.containerMenu.findSlot(inventory, inventory.selected)
                .ifPresent(index -> player.containerMenu.setRemoteSlot(index, ItemStack.EMPTY));
    }

    // ===== Arremesso e volta =====

    public static void throwSpear(ServerPlayer player) {
        Holster holster = HOLSTERS.get(player.getUUID());
        ItemStack held = player.getMainHandItem();
        if (holster == null || !holster.inHand || holster.upgrading || holster.thrown != null
                || !(held.getItem() instanceof IgnidracoItem)) {
            return;
        }
        // O dano completo do golpe com a lança na mão (Força, bônus de nível...); os encantamentos entram no acerto
        float damage = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
        ItemStack weapon = held.copy();
        removeCopies(player);
        holster.inHand = false;
        ThrownIgnidracoEntity thrown = new ThrownIgnidracoEntity(player.serverLevel(), player, weapon, damage);
        thrown.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0f, THROW_VELOCITY, 1.0f);
        player.serverLevel().addFreshEntity(thrown);
        holster.thrown = thrown;
        player.awardStat(Stats.ITEM_USED.get(weapon.getItem()));
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, 1.0f, 0.8f);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.5f, 1.2f);
    }

    // A lança chegou ao dono: volta para a mão se ele ainda está no mesmo espaço, vazio; senão, para o espaço exclusivo
    public static void caught(ServerPlayer player, ThrownIgnidracoEntity spear) {
        Holster holster = HOLSTERS.get(player.getUUID());
        if (holster == null || holster.thrown != spear) {
            return;
        }
        holster.thrown = null;
        Inventory inventory = player.getInventory();
        boolean backToHand = holster.slot >= 0 && inventory.selected == holster.slot && inventory.getItem(holster.slot).isEmpty()
                && player.containerMenu == player.inventoryMenu && isChooser(player) && player.isAlive();
        if (backToHand) {
            inventory.setItem(holster.slot, createSpear(player));
            holster.inHand = true;
        } else {
            WeaponStash.giveBack(player, ElderDragonRegistry.STASH, holster.slot);
            holster.slot = -1;
        }
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 1.0f, 1.2f);
    }

    // A lança arremessada sumiu sem chegar ao dono: ela já está de volta no espaço exclusivo
    public static void thrownGone(@Nullable MinecraftServer server, UUID owner, ThrownIgnidracoEntity spear) {
        Holster holster = HOLSTERS.get(owner);
        if (holster == null || holster.thrown != spear) {
            return;
        }
        holster.thrown = null;
        ServerPlayer player = server == null ? null : server.getPlayerList().getPlayer(owner);
        if (player != null) {
            WeaponStash.giveBack(player, ElderDragonRegistry.STASH, holster.slot);
        }
        holster.slot = -1;
    }

    // ===== A cada tick =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Holster holster = HOLSTERS.get(player.getUUID());
        if (!isChooser(player)) {
            if (holster != null) {
                release(player, holster);
                HOLSTERS.remove(player.getUUID());
                IgnidracoSyncPayload.send(player, ItemStack.EMPTY, IgnidracoSyncPayload.HOME, 0L);
            }
            return;
        }
        if (holster == null) {
            holster = holster(player);
        }
        Inventory inventory = player.getInventory();
        if (holster.upgrading) {
            if (WeaponUpgrades.isUpgradeMenu(player.containerMenu)) {
                adoptFromInventory(player);
            } else {
                store(player, holster);
            }
        } else if (holster.inHand) {
            // Saiu da mão (outro espaço da hotbar, outra mão, cursor...): volta para o espaço exclusivo
            ItemStack held = inventory.getItem(holster.slot);
            if (inventory.selected != holster.slot || !(held.getItem() instanceof IgnidracoItem)) {
                store(player, holster);
            } else if (player.tickCount % DAMAGE_REFRESH_TICKS == 0) {
                refreshDamage(player, held);
            }
        } else if (holster.thrown != null && holster.slot >= 0
                && (inventory.selected != holster.slot || !inventory.getItem(holster.slot).isEmpty())) {
            // Arremessada e ele foi para outro espaço (ou algo caiu no espaço vazio): a lança volta para o espaço
            // exclusivo, e o item guardado já volta agora
            WeaponStash.giveBack(player, ElderDragonRegistry.STASH, holster.slot);
            holster.slot = -1;
        }
        if (holster.thrown != null && holster.thrown.isRemoved()) {
            thrownGone(player.server, player.getUUID(), holster.thrown);
        }
        if (holster.inHand && player.getRemainingFireTicks() > 0) {
            player.clearFire();
        }
        sync(player, holster);
    }

    // Ancient Knowledge: o dano da lança na mão acompanha o nível
    private static void refreshDamage(ServerPlayer player, ItemStack held) {
        ItemAttributeModifiers wanted = IgnidracoItem.attributes(IgnidracoItem.damageBonus(player.experienceLevel));
        if (!wanted.equals(held.get(DataComponents.ATTRIBUTE_MODIFIERS))) {
            held.set(DataComponents.ATTRIBUTE_MODIFIERS, wanted);
        }
    }

    // O espaço virtual do cliente: o estado vai na hora, a lança (encantamentos, dano) é conferida de tempos em tempos
    private static void sync(ServerPlayer player, Holster holster) {
        byte state;
        long stuckUntil = 0L;
        if (holster.inHand || holster.upgrading) {
            state = IgnidracoSyncPayload.IN_HAND;
        } else if (holster.thrown != null) {
            state = holster.thrown.isStuck() ? IgnidracoSyncPayload.STUCK : IgnidracoSyncPayload.THROWN;
            if (state == IgnidracoSyncPayload.STUCK) {
                stuckUntil = holster.syncedState == IgnidracoSyncPayload.STUCK
                        ? holster.syncedStuckUntil
                        : player.level().getGameTime() + ThrownIgnidracoEntity.STUCK_TICKS;
            }
        } else {
            state = IgnidracoSyncPayload.HOME;
        }
        boolean stateChanged = state != holster.syncedState || stuckUntil != holster.syncedStuckUntil;
        ItemStack stack = holster.syncedStack;
        if (stack == null || stateChanged || player.tickCount % STACK_SYNC_TICKS == 0) {
            stack = createSpear(player);
        }
        if (stateChanged || holster.syncedStack == null || !ItemStack.matches(stack, holster.syncedStack)) {
            holster.syncedState = state;
            holster.syncedStuckUntil = stuckUntil;
            holster.syncedStack = stack;
            IgnidracoSyncPayload.send(player, stack, state, stuckUntil);
        }
    }

    // Guarda tudo: a da mão volta, a arremessada some (e volta) e o item guardado é devolvido
    private static void release(ServerPlayer player, Holster holster) {
        if (holster.inHand) {
            store(player, holster);
        }
        holster.upgrading = false;
        if (holster.thrown != null) {
            ThrownIgnidracoEntity thrown = holster.thrown;
            holster.thrown = null;
            thrown.discard();
        }
        WeaponStash.giveBack(player, ElderDragonRegistry.STASH, holster.slot);
        holster.slot = -1;
    }

    // ===== Bigorna e pedra de amolar =====

    // Um desses menus aberto com a lança na mão: ela pode ir para lá. Qualquer outro menu (baú, mochila...) a guarda.
    @SubscribeEvent
    public static void onContainerOpen(PlayerContainerEvent.Open event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Holster holster = HOLSTERS.get(player.getUUID());
        if (holster == null || !holster.inHand) {
            return;
        }
        if (WeaponUpgrades.isUpgradeMenu(event.getContainer())) {
            holster.upgrading = true;
        } else if (!(event.getContainer() instanceof InventoryMenu)) {
            store(player, holster);
        }
    }

    // O menu já devolveu o que estava nele (para o inventário ou para o chão): a lança volta para o espaço exclusivo
    @SubscribeEvent
    public static void onContainerClose(PlayerContainerEvent.Close event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Holster holster = HOLSTERS.get(player.getUUID());
            if (holster != null && holster.upgrading) {
                store(player, holster);
            }
        }
    }

    // O resultado da bigorna (com os livros) vira a lança do dono dali em diante
    @SubscribeEvent
    public static void onAnvilRepair(AnvilRepairEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getOutput().getItem() instanceof IgnidracoItem
                && isChooser(player)) {
            saveSpear(player, event.getOutput());
        }
    }

    // Pegou o resultado da pedra de amolar: a lança já fica sem os encantamentos aqui, junto com o XP (ver
    // WeaponUpgrades). LOWEST: depois dos mods que cancelam o evento
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onGrindstoneTake(GrindstoneEvent.OnTakeItem event) {
        if (!(event.getPlayer() instanceof ServerPlayer player) || !isChooser(player)) {
            return;
        }
        ItemStack input = event.getTopItem().getItem() instanceof IgnidracoItem ? event.getTopItem() : event.getBottomItem();
        if (input.getItem() instanceof IgnidracoItem) {
            saveSpear(player, WeaponUpgrades.disenchanted(input));
        }
    }

    // Com o menu aberto e ao fechá-lo (o evento da bigorna não traz o resultado pego com shift+clique): a lança que
    // estiver no inventário ou no cursor é a que ele quer manter
    private static void adoptFromInventory(ServerPlayer player) {
        ItemStack spear = WeaponUpgrades.findInInventory(player, stack -> stack.getItem() instanceof IgnidracoItem);
        if (!spear.isEmpty() && isChooser(player)) {
            saveSpear(player, spear);
        }
    }

    // A lança salva, com os encantamentos e o nome; o dano do nível é posto por createSpear
    private static void saveSpear(ServerPlayer player, ItemStack spear) {
        ItemStack template = spear.copyWithCount(1);
        template.remove(DataComponents.ATTRIBUTE_MODIFIERS);
        if (!ItemStack.matches(template, player.getData(ElderDragonRegistry.SPEAR))) {
            player.setData(ElderDragonRegistry.SPEAR, template);
        }
    }

    // ===== Imunidade a fogo =====

    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getSource().is(DamageTypeTags.IS_FIRE)
                && isChooser(player) && isHoldingSpear(player)) {
            event.setCanceled(true);
            player.clearFire();
        }
    }

    // ===== Teto contra Anjos =====

    // O crítico de um golpe com a lança num Anjo, para o teto crescer junto (LOWEST: com o multiplicador final). Só no
    // servidor; o acerto vem logo depois, no mesmo tick
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onCriticalHit(CriticalHitEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (event.isCriticalHit() && event.getTarget() instanceof Player target && Angels.isAngel(target)
                && player.getMainHandItem().getItem() instanceof IgnidracoItem) {
            ANGEL_CRITS.put(player.getUUID(), new AngelCrit(target.getId(), player.level().getGameTime(),
                    event.getDamageMultiplier()));
        } else {
            ANGEL_CRITS.remove(player.getUUID());
        }
    }

    // No máximo 20 de dano por acerto num Anjo, golpe ou arremesso (com nível baixo a lança já dá menos que isso). O
    // crítico multiplica o teto como multiplicaria o dano (30 com o 1,5 do vanilla). HIGHEST: o teto é no dano da
    // lança, e as defesas do Anjo (armadura, Resistência, as das origens dele) ainda reduzem depois
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onHitAngel(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer target) || !Angels.isAngel(target)) {
            return;
        }
        DamageSource source = event.getSource();
        float cap;
        if (source.getDirectEntity() instanceof ThrownIgnidracoEntity) {
            cap = ANGEL_DAMAGE_CAP;
        } else if (source.is(DamageTypes.PLAYER_ATTACK) && source.getDirectEntity() instanceof ServerPlayer attacker
                && attacker.getMainHandItem().getItem() instanceof IgnidracoItem) {
            AngelCrit crit = ANGEL_CRITS.remove(attacker.getUUID());
            boolean thisHit = crit != null && crit.targetId() == target.getId()
                    && crit.gameTime() == attacker.level().getGameTime();
            cap = ANGEL_DAMAGE_CAP * (thisHit ? crit.multiplier() : 1.0f);
        } else {
            return;
        }
        if (event.getAmount() > cap) {
            event.setAmount(cap);
        }
    }

    // ===== O que guarda a lança =====

    // Nada de entregar a lança: suporte de armadura, moldura e allay pegariam o item da mão (nos dois lados, para o
    // cliente nem tentar)
    @SubscribeEvent
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (event.getItemStack().getItem() instanceof IgnidracoItem && Soulbound.takesItems(event.getTarget())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getItemStack().getItem() instanceof IgnidracoItem && Soulbound.takesItems(event.getTarget())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    // O vaso decorado guarda o item da mão: com a lança, o clique não chega nele
    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getItemStack().getItem() instanceof IgnidracoItem
                && event.getLevel().getBlockState(event.getPos()).getBlock() instanceof DecoratedPotBlock) {
            event.setUseBlock(TriState.FALSE);
        }
    }

    // O F (trocar de mão) não a leva para a outra mão
    @SubscribeEvent
    public static void onSwapHands(LivingSwapItemsEvent.Hands event) {
        if (event.getEntity() instanceof ServerPlayer player && isHoldingSpear(player)) {
            event.setCanceled(true);
        }
    }

    // Morrer guarda a lança antes dos drops, para o item guardado cair (ou ficar, com keepInventory) no lugar dele.
    // HIGHEST: antes dos mods de túmulo que copiam o inventário na morte
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Holster holster = HOLSTERS.get(player.getUUID());
            if (holster != null) {
                release(player, holster);
            }
        }
    }

    // Na morte ela nunca cai (nem vai para o corpo do Corpse): HIGHEST, antes dos outros mods pegarem os drops
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDrops(LivingDropsEvent event) {
        event.getDrops().removeIf(drop -> drop.getItem().getItem() instanceof IgnidracoItem);
    }

    // Sai do jogo com ela guardada (ainda na lista de jogadores, o inventário é salvo depois)
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Holster holster = HOLSTERS.remove(player.getUUID());
            if (holster != null) {
                release(player, holster);
            }
        }
    }

    // O servidor caiu com a lança na mão: o item guardado volta para o inventário
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            removeCopies(player);
            WeaponStash.giveBack(player, ElderDragonRegistry.STASH, -1);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        HOLSTERS.clear();
    }
}
