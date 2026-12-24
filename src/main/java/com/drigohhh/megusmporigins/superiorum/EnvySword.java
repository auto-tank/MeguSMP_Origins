package com.drigohhh.megusmporigins.superiorum;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.darkslayer.DarkSlayer;
import com.drigohhh.megusmporigins.item.superiorum.EnvySwordItem;
import com.drigohhh.megusmporigins.network.EnvySwordSyncPayload;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.registry.darkslayer.DarkSlayerRegistry;
import com.drigohhh.megusmporigins.registry.superiorum.SuperiorUmRegistry;
import com.drigohhh.megusmporigins.util.WeaponUpgrades;
import com.drigohhh.megusmporigins.ygvar.YgvarRestriction;
import net.minecraft.commands.Commands;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DecoratedPotBlock;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.GrindstoneEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingSwapItemsEvent;
import net.neoforged.neoforge.event.entity.player.AnvilRepairEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Espada da Inveja, a katana do Superior Um (a tecla 5 do NeoOrigins só roda /megusmp_origins_envy_sword), no mesmo esquema
// da Yamato do Dark Slayer (o código é uma cópia adaptada, cada uma com o seu estado):
// - Espaço exclusivo: na bainha ela não ocupa espaço no inventário. Ela fica num espaço virtual, desenhado ao lado da
//   hotbar e na tela do inventário (EnvySwordClient), e só existe como item enquanto está desembainhada.
// - Sacar (tecla ou clique no espaço, na tela do inventário): ela vai para o espaço selecionado da hotbar (a mão direita),
//   e o que estava ali fica guardado (STASH) e volta para o mesmo espaço quando ela volta para a bainha. Embainhar: a
//   tecla de novo, trocar de espaço na hotbar, abrir um baú ou outro menu, morrer, sair do jogo ou deixar de ser
//   Superior Um. Se ela for parar em qualquer outro lugar, ela some de lá e volta para a bainha (EnvySwordItem).
// - Bigorna: com ela na mão ao abrir uma bigorna, ela pode ir para a bigorna (só lá ela pode ser pega com o mouse) e
//   receber livros de encantamento de espada. O que sai da bigorna vira a espada dali em diante (TEMPLATE). Ao fechar a
//   bigorna, ela volta para a bainha. A pedra de amolar funciona do mesmo jeito (tira os encantamentos e devolve XP).
// - Na mão, quando a noite chega, as lâminas crescem (o som e o sangue; o modelo troca sozinho no cliente) e, quando o
//   dia volta, se recolhem.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class EnvySword {
    // Só no servidor: o espaço da hotbar em que a espada foi sacada, de quem está com ela fora da bainha
    private static final Map<UUID, Integer> DRAWN = new HashMap<>();
    private static final Map<UUID, Integer> LAST_PRESS = new HashMap<>();
    // Quem abriu uma bigorna ou pedra de amolar com ela na mão (ela pode estar em qualquer lugar até o menu fechar)
    private static final Set<UUID> UPGRADING = new HashSet<>();
    // A última espada mandada ao cliente de cada um (o espaço exclusivo)
    private static final Map<UUID, ItemStack> SYNCED = new HashMap<>();
    // Se era noite no último tick de quem está com ela na mão (para o som das lâminas crescendo ou se recolhendo)
    private static final Map<UUID, Boolean> NIGHT_FORM = new HashMap<>();
    private static final int SYNC_TICKS = 10;

    private EnvySword() {}

    // Nos dois lados: desembainhada, ela está na mão direita (e só lá, como item)
    public static boolean isDrawn(Player player) {
        return player.getMainHandItem().getItem() instanceof EnvySwordItem;
    }

    // A espada só existe na mão da dona, no espaço em que foi sacada (ou em qualquer lugar com a bigorna ou a pedra de
    // amolar aberta)
    public static boolean isValidHere(ServerPlayer player, ItemStack stack, int slot) {
        if (UPGRADING.contains(player.getUUID()) && SuperiorUm.isSuperiorUm(player)) {
            return true;
        }
        Integer drawnSlot = DRAWN.get(player.getUUID());
        Inventory inventory = player.getInventory();
        return drawnSlot != null && drawnSlot == slot && SuperiorUm.isSuperiorUm(player)
                && slot < inventory.items.size() && inventory.items.get(slot) == stack;
    }

    // Nos dois lados: com a bigorna ou a pedra de amolar aberta ela pode ser pega com o mouse
    public static boolean canMoveWithMouse(Player player) {
        return WeaponUpgrades.isUpgradeMenu(player.containerMenu);
    }

    // A espada da dona como ela está (a da bigorna, ou a nova)
    public static ItemStack createSword(Player player, boolean sheathed) {
        ItemStack template = player.getData(SuperiorUmRegistry.TEMPLATE);
        ItemStack sword = template.isEmpty() ? createSword(false) : template.copyWithCount(1);
        // O dano, a velocidade e o alcance são sempre os dela
        sword.set(DataComponents.ATTRIBUTE_MODIFIERS, EnvySwordItem.attributes());
        if (sheathed) {
            sword.set(DarkSlayerRegistry.SHEATHED.get(), true);
        } else {
            sword.remove(DarkSlayerRegistry.SHEATHED.get());
        }
        return sword;
    }

    public static ItemStack createSword(boolean sheathed) {
        ItemStack sword = new ItemStack(SuperiorUmRegistry.ENVY_SWORD.get());
        if (sheathed) {
            sword.set(DarkSlayerRegistry.SHEATHED.get(), true);
        }
        return sword;
    }

    // ===== A tecla =====

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_envy_sword")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    press(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    // Contagem de apertos de tecla de habilidade no último uso: segurar a tecla não repete
    private static boolean freshPress(ServerPlayer player) {
        int presses = SkillKeyPayload.presses(player);
        Integer last = LAST_PRESS.put(player.getUUID(), presses);
        return last == null || presses > last;
    }

    private static void press(ServerPlayer player) {
        if (SuperiorUm.isSuperiorUm(player) && freshPress(player)) {
            toggle(player);
        }
    }

    // A tecla, ou o clique no espaço exclusivo na tela do inventário: saca ou embainha
    public static void toggle(ServerPlayer player) {
        if (!SuperiorUm.isSuperiorUm(player)) {
            return;
        }
        if (DRAWN.containsKey(player.getUUID())) {
            sheathe(player, true);
        } else {
            draw(player);
        }
    }

    // ===== Sacar e embainhar =====

    private static void draw(ServerPlayer player) {
        if (player.isSpectator() || player.isDeadOrDying() || player.containerMenu != player.inventoryMenu) {
            return;
        }
        // Sobra de antes (não deveria existir): volta para o inventário antes de guardar outro
        giveBackStash(player, -1);
        Inventory inventory = player.getInventory();
        int slot = inventory.selected;
        player.setData(SuperiorUmRegistry.STASH, inventory.getItem(slot));
        inventory.setItem(slot, createSword(player, false));
        DRAWN.put(player.getUUID(), slot);
        boolean night = SuperiorUm.isNight(player.level());
        NIGHT_FORM.put(player.getUUID(), night);

        // A katana sai da bainha: o deslizar do metal, os olhos da lâmina se abrindo e um golpe rápido no ar
        ServerLevel level = player.serverLevel();
        Vec3 hand = handPosition(player);
        SuperiorUm.sound(level, player.position(), SoundEvents.ARMOR_EQUIP_NETHERITE.value(), 1.0f, 0.8f);
        SuperiorUm.sound(level, player.position(), SoundEvents.TRIDENT_RETURN, 0.6f, 0.7f);
        level.sendParticles(SuperiorUm.CRIMSON_DUST, hand.x, hand.y, hand.z, 10, 0.25, 0.25, 0.25, 0.0);
        level.sendParticles(SuperiorUm.GOLD_DUST, hand.x, hand.y, hand.z, 4, 0.2, 0.2, 0.2, 0.0);
        if (night) {
            grow(player);
        }
        DarkSlayer.swingYamato(player);
    }

    // Tira a espada de onde estiver e devolve o item guardado ao espaço dela
    private static void sheathe(ServerPlayer player, boolean withSound) {
        if (UPGRADING.remove(player.getUUID())) {
            // Saindo da bigorna ou da pedra de amolar: a espada que estiver com ela (a que saiu de lá) vira a dela
            adoptFromInventory(player);
        }
        Integer slot = DRAWN.remove(player.getUUID());
        NIGHT_FORM.remove(player.getUUID());
        removeCopies(player);
        giveBackStash(player, slot == null ? -1 : slot);
        if (withSound) {
            // A tsuba encostando na bainha
            SuperiorUm.sound(player.serverLevel(), player.position(), SoundEvents.ARMOR_EQUIP_GENERIC.value(), 0.8f, 1.0f);
            SuperiorUm.sound(player.serverLevel(), player.position(), SoundEvents.IRON_TRAPDOOR_CLOSE, 0.5f, 1.6f);
        }
    }

    // As lâminas crescendo (a noite chegou, ou ela sacou à noite): carne se abrindo e sangue
    private static void grow(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Vec3 hand = handPosition(player);
        SuperiorUm.sound(level, hand, SoundEvents.SCULK_BLOCK_SPREAD, 1.2f, 0.6f);
        SuperiorUm.sound(level, hand, SoundEvents.SLIME_SQUISH, 0.8f, 0.5f);
        SuperiorUm.sound(level, hand, SoundEvents.WARDEN_TENDRIL_CLICKS, 0.8f, 0.7f);
        level.sendParticles(SuperiorUm.BLOOD_DUST, hand.x, hand.y + 0.6, hand.z, 24, 0.5, 0.7, 0.5, 0.0);
        level.sendParticles(ParticleTypes.CRIMSON_SPORE, hand.x, hand.y + 0.6, hand.z, 16, 0.6, 0.8, 0.6, 0.02);
    }

    // As lâminas se recolhendo (o dia voltou)
    private static void retract(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Vec3 hand = handPosition(player);
        SuperiorUm.sound(level, hand, SoundEvents.SCULK_VEIN_BREAK, 1.0f, 0.6f);
        SuperiorUm.sound(level, hand, SoundEvents.SLIME_SQUISH_SMALL, 0.8f, 0.8f);
        level.sendParticles(SuperiorUm.BLOOD_DUST, hand.x, hand.y + 0.5, hand.z, 12, 0.4, 0.5, 0.4, 0.0);
    }

    // O item guardado volta para o espaço (se ele estiver vazio) ou para onde couber no inventário
    private static void giveBackStash(ServerPlayer player, int slot) {
        ItemStack stash = player.getData(SuperiorUmRegistry.STASH);
        if (stash.isEmpty()) {
            return;
        }
        player.setData(SuperiorUmRegistry.STASH, ItemStack.EMPTY);
        // Volta o que era dela: não conta como chegada proibida do Cristal de Ygvar
        YgvarRestriction.allowArrivals(player);
        Inventory inventory = player.getInventory();
        if (slot >= 0 && slot < Inventory.getSelectionSize() && inventory.getItem(slot).isEmpty()) {
            inventory.setItem(slot, stash);
        } else {
            inventory.placeItemBackInInventory(stash);
        }
    }

    private static void removeCopies(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (inventory.getItem(i).getItem() instanceof EnvySwordItem) {
                inventory.setItem(i, ItemStack.EMPTY);
            }
        }
        if (player.containerMenu.getCarried().getItem() instanceof EnvySwordItem) {
            player.containerMenu.setCarried(ItemStack.EMPTY);
        }
    }

    // O cliente tira o item da mão sozinho ao apertar Q: o espaço é marcado como diferente para ser reenviado
    public static void resyncSelected(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        player.containerMenu.findSlot(inventory, inventory.selected)
                .ifPresent(index -> player.containerMenu.setRemoteSlot(index, ItemStack.EMPTY));
    }

    // Onde fica a mão direita (para os efeitos de sacar e das lâminas)
    public static Vec3 handPosition(ServerPlayer player) {
        double yaw = Math.toRadians(player.yBodyRot);
        Vec3 right = new Vec3(-Math.cos(yaw), 0.0, -Math.sin(yaw));
        Vec3 forward = new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
        return player.position().add(0.0, player.getBbHeight() * 0.55, 0.0).add(right.scale(0.4)).add(forward.scale(0.3));
    }

    // ===== A cada tick =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (SuperiorUm.isSuperiorUm(player)) {
            sync(player);
        } else if (SYNCED.remove(player.getUUID()) != null) {
            EnvySwordSyncPayload.send(player, ItemStack.EMPTY);
        }
        Integer slot = DRAWN.get(player.getUUID());
        if (slot == null) {
            return;
        }
        if (UPGRADING.contains(player.getUUID())) {
            // O menu fechou sem o evento (desconexão do menu, por exemplo): volta para a bainha
            if (!WeaponUpgrades.isUpgradeMenu(player.containerMenu)) {
                sheathe(player, false);
            } else {
                adoptFromInventory(player);
            }
            return;
        }
        // Deixou de ser Superior Um, trocou de espaço na hotbar ou a espada saiu da mão (já apagada pelo EnvySwordItem)
        if (!SuperiorUm.isSuperiorUm(player)) {
            sheathe(player, false);
            return;
        } else if (player.getInventory().selected != slot || !isDrawn(player)) {
            sheathe(player, true);
            return;
        }
        // A noite chegou (as lâminas crescem) ou foi embora (elas se recolhem) com ela na mão
        boolean night = SuperiorUm.isNight(player.level());
        Boolean before = NIGHT_FORM.put(player.getUUID(), night);
        if (before != null && before != night) {
            if (night) {
                grow(player);
            } else {
                retract(player);
            }
        }
    }

    // ===== O que mexeria na espada =====

    // O espaço exclusivo do cliente: a espada como ela está (encantamentos, nome), conferida de tempos em tempos
    private static void sync(ServerPlayer player) {
        ItemStack last = SYNCED.get(player.getUUID());
        if (last != null && player.tickCount % SYNC_TICKS != 0) {
            return;
        }
        ItemStack now = createSword(player, true);
        if (last == null || !ItemStack.matches(now, last)) {
            SYNCED.put(player.getUUID(), now);
            EnvySwordSyncPayload.send(player, now);
        }
    }

    // ===== Bigorna e pedra de amolar =====

    // Um desses menus aberto com ela na mão: ela pode ir para lá. Qualquer outro menu (baú, mochila...) a embainha.
    @SubscribeEvent
    public static void onContainerOpen(PlayerContainerEvent.Open event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !DRAWN.containsKey(player.getUUID())) {
            return;
        }
        if (WeaponUpgrades.isUpgradeMenu(event.getContainer())) {
            UPGRADING.add(player.getUUID());
        } else if (!(event.getContainer() instanceof InventoryMenu)) {
            sheathe(player, true);
        }
    }

    // O menu já devolveu o que estava nele (para o inventário ou para o chão): ela volta para a bainha
    @SubscribeEvent
    public static void onContainerClose(PlayerContainerEvent.Close event) {
        if (event.getEntity() instanceof ServerPlayer player && UPGRADING.contains(player.getUUID())) {
            sheathe(player, true);
        }
    }

    // O resultado da bigorna (com os livros) vira a espada da dona dali em diante
    @SubscribeEvent
    public static void onAnvilRepair(AnvilRepairEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getLeft().getItem() instanceof EnvySwordItem
                && event.getOutput().getItem() instanceof EnvySwordItem && SuperiorUm.isSuperiorUm(player)) {
            saveTemplate(player, event.getOutput());
        }
    }

    // Pegou o resultado da pedra de amolar: ela já fica sem os encantamentos aqui, junto com o XP (ver WeaponUpgrades).
    // LOWEST: depois dos mods que cancelam o evento
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onGrindstoneTake(GrindstoneEvent.OnTakeItem event) {
        if (!(event.getPlayer() instanceof ServerPlayer player) || !SuperiorUm.isSuperiorUm(player)) {
            return;
        }
        ItemStack input = event.getTopItem().getItem() instanceof EnvySwordItem ? event.getTopItem() : event.getBottomItem();
        if (input.getItem() instanceof EnvySwordItem) {
            saveTemplate(player, WeaponUpgrades.disenchanted(input));
        }
    }

    // Com o menu aberto e ao fechá-lo (o evento da bigorna não traz o resultado pego com shift+clique): a espada que
    // estiver no inventário ou no cursor é a que ela quer manter
    private static void adoptFromInventory(ServerPlayer player) {
        ItemStack sword = WeaponUpgrades.findInInventory(player, stack -> stack.getItem() instanceof EnvySwordItem);
        if (!sword.isEmpty() && SuperiorUm.isSuperiorUm(player)) {
            saveTemplate(player, sword);
        }
    }

    // A espada salva: com os encantamentos e o nome, sem a marca de "na bainha" e com os atributos padrão
    private static void saveTemplate(ServerPlayer player, ItemStack sword) {
        ItemStack template = sword.copyWithCount(1);
        template.remove(DarkSlayerRegistry.SHEATHED.get());
        template.set(DataComponents.ATTRIBUTE_MODIFIERS, EnvySwordItem.attributes());
        if (!ItemStack.matches(template, player.getData(SuperiorUmRegistry.TEMPLATE))) {
            player.setData(SuperiorUmRegistry.TEMPLATE, template);
        }
    }

    // Nada de entregar a espada: suporte de armadura, moldura e allay pegariam o item da mão. Nos dois lados, para o
    // cliente nem tentar.
    @SubscribeEvent
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (event.getItemStack().getItem() instanceof EnvySwordItem) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getItemStack().getItem() instanceof EnvySwordItem) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    // O vaso decorado guarda o item da mão: com a espada, o clique não chega nele
    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getItemStack().getItem() instanceof EnvySwordItem
                && event.getLevel().getBlockState(event.getPos()).getBlock() instanceof DecoratedPotBlock) {
            event.setUseBlock(TriState.FALSE);
        }
    }

    // O F (trocar de mão) não a leva para a outra mão
    @SubscribeEvent
    public static void onSwapHands(LivingSwapItemsEvent.Hands event) {
        if (event.getEntity() instanceof ServerPlayer player && DRAWN.containsKey(player.getUUID())) {
            event.setCanceled(true);
        }
    }

    // Morrer a embainha antes dos drops, para o item guardado cair (ou ficar, com keepInventory) no lugar dela.
    // HIGHEST: antes dos mods de túmulo que copiam o inventário na morte
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && DRAWN.containsKey(player.getUUID())) {
            sheathe(player, false);
        }
    }

    // Na morte ela nunca cai (nem vai para o corpo do Corpse)
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDrops(LivingDropsEvent event) {
        event.getDrops().removeIf(drop -> drop.getItem().getItem() instanceof EnvySwordItem);
    }

    // Sai do jogo com ela embainhada (ainda na lista de jogadores, o inventário é salvo depois)
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            SYNCED.remove(player.getUUID());
            if (DRAWN.containsKey(player.getUUID())) {
                sheathe(player, false);
            }
            LAST_PRESS.remove(player.getUUID());
            NIGHT_FORM.remove(player.getUUID());
        }
    }

    // O servidor caiu com ela na mão: o item guardado volta para o inventário
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            removeCopies(player);
            giveBackStash(player, -1);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        DRAWN.clear();
        LAST_PRESS.clear();
        UPGRADING.clear();
        SYNCED.clear();
        NIGHT_FORM.clear();
    }
}
