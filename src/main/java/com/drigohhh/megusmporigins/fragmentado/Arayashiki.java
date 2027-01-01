package com.drigohhh.megusmporigins.fragmentado;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.combat.InCombat;
import com.drigohhh.megusmporigins.item.fragmentado.ArayashikiItem;
import com.drigohhh.megusmporigins.network.ArayashikiSyncPayload;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.phantomfantasia.GhostlyComposition;
import com.drigohhh.megusmporigins.phantomfantasia.Poltergeist;
import com.drigohhh.megusmporigins.registry.fragmentado.FragmentadoRegistry;
import com.drigohhh.megusmporigins.registry.phantomfantasia.PhantomFantasiaRegistry;
import com.drigohhh.megusmporigins.util.WeaponUpgrades;
import com.drigohhh.megusmporigins.ygvar.YgvarRestriction;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DecoratedPotBlock;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.AnvilRepairEvent;
import net.neoforged.neoforge.event.GrindstoneEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingSwapItemsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Arayashiki, a lâmina do Fragmentado Evoluído (marca megusmp_origins:fragmentado_evolved). Só existe num corpo tomado
// pela Errante (versão física ou de mob): na forma espectral ela fica guardada, só à vista na cintura (ArayashikiHipLayer).
// - Espaço exclusivo, no mesmo esquema da Yamato: ela fica num espaço virtual (ao lado da hotbar e na tela do inventário,
//   ArayashikiClient) e só existe como item na mão. Sacar/guardar: a tecla 2 (/megusmp_origins_arayashiki) ou o clique
//   no espaço. Guardar também ao trocar de espaço na hotbar, abrir um baú ou outro menu, sair do corpo, morrer ou sair do
//   jogo. Bigorna e pedra de amolar como na Yamato (encantamentos de espada).
// - Desembainhar/embainhar: a tecla 3 (/megusmp_origins_arayashiki_unsheathe); saca a espada se ela estiver guardada.
//   Desembainhada (o Além do Limite, agora integrado a ela, sem destruir o corpo): 12 de dano e velocidade 2,0, sem
//   bloqueio, com Força II e Resistência II. O clique direito solta o Erasing me Erasing you (ErasingSlash). Os golpes
//   dela ignoram o Totem da Imortalidade e o ficar caído do PlayerRevive (Fragmentation).
// - Muga (無我), a ausência de eu (atributo megusmp_origins:muga, de 0 a 100; barra em MugaBarHud): desembainhada ela sobe
//   de 0 a 100 em 7min30; cada Erasing soma 15 e cada golpe de Julgamento, 1 por nível (ver GhostlyComposition). Cada
//   kill com a Arayashiki (selada ou não) tira 2 (mob) ou 25 (jogador), no lugar da cura do Remendo de Alma (SoulMend).
//   Só desembainha abaixo de 100. Zera ao morrer de verdade.
// - Muga em 100 desembainhada: em combate, ele é apagado (morre de vez, GhostlyComposition.erase); fora de combate, a
//   espada se fecha e ele recebe todos os debuffs não letais em nível III por 2min30.
// - Embainhar antes (pela tecla, guardando a espada ou saindo do corpo): em combate, Fraqueza II e Lentidão II por 2min;
//   fora de combate, Fraqueza I e Lentidão I por 2min30.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class Arayashiki {
    private static final int SYNC_TICKS = 10;
    private static final int BUFF_REFRESH_TICKS = 20;
    private static final int BUFF_TICKS = 40;
    private static final int BUFF_AMPLIFIER = 1;
    // Desembainhada, a Muga vai de 0 a 100 em 7min30 (o tempo do Além do Limite II)
    private static final double DRAIN_PER_TICK = FragmentadoRegistry.MAX_MUGA / (7.5 * 60 * 20);
    public static final double MOB_KILL_MUGA = -2.0;
    public static final double PLAYER_KILL_MUGA = -25.0;
    // As punições
    private static final int EARLY_COMBAT_TICKS = 2 * 60 * 20;
    private static final int EARLY_CALM_TICKS = 150 * 20;
    private static final int OVERFLOW_TICKS = 150 * 20;
    private static final int OVERFLOW_AMPLIFIER = 2;
    // Todos os debuffs do vanilla que não ferem (sem Náusea, Veneno, Wither, Levitação nem Presságio Ruim)
    private static final List<Holder<MobEffect>> OVERFLOW_DEBUFFS = List.of(MobEffects.MOVEMENT_SLOWDOWN,
            MobEffects.DIG_SLOWDOWN, MobEffects.WEAKNESS, MobEffects.HUNGER, MobEffects.BLINDNESS, MobEffects.DARKNESS,
            MobEffects.UNLUCK, MobEffects.GLOWING);

    private static final ResourceLocation UNSHEATHED_ID =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "arayashiki_unsheathed");

    private enum End { EARLY, OVERFLOW, SILENT }

    // Só no servidor: o espaço da hotbar em que ela foi sacada, quem está com ela desembainhada, quem abriu uma bigorna
    // ou pedra de amolar com ela na mão e a última espada mandada ao cliente
    private static final Map<UUID, Integer> DRAWN = new HashMap<>();
    private static final Set<UUID> UNSHEATHED = new HashSet<>();
    private static final Set<UUID> UPGRADING = new HashSet<>();
    private static final Map<UUID, ItemStack> SYNCED = new HashMap<>();
    private static final Map<UUID, Integer> LAST_DRAW_PRESS = new HashMap<>();
    private static final Map<UUID, Integer> LAST_UNSHEATHE_PRESS = new HashMap<>();

    private Arayashiki() {}

    // ===== API =====

    // Vale nos dois lados (atributos sincronizados)
    public static boolean isEvolved(Player player) {
        return player.getAttributes().hasAttribute(FragmentadoRegistry.FRAGMENTADO_EVOLVED)
                && player.getAttributeValue(FragmentadoRegistry.FRAGMENTADO_EVOLVED) > 0;
    }

    // Num corpo tomado pela Errante (a espada só existe nele)
    public static boolean inBody(Player player) {
        return isEvolved(player) && SpectralForm.isFantasma(player)
                && Poltergeist.body(player) == PhantomFantasiaRegistry.BODY_MOB;
    }

    // Vale nos dois lados: o estado vai pelo atributo sincronizado
    public static boolean isUnsheathed(Player player) {
        return player.getAttributes().hasAttribute(FragmentadoRegistry.UNSHEATHED)
                && player.getAttributeValue(FragmentadoRegistry.UNSHEATHED) > 0;
    }

    public static boolean isDrawn(Player player) {
        return player.getMainHandItem().getItem() instanceof ArayashikiItem;
    }

    public static double muga(Player player) {
        return player.getAttributes().hasAttribute(FragmentadoRegistry.MUGA)
                ? player.getAttributeBaseValue(FragmentadoRegistry.MUGA) : 0.0;
    }

    public static void addMuga(Player player, double amount) {
        setMuga(player, muga(player) + amount);
    }

    private static void setMuga(Player player, double value) {
        AttributeInstance instance = player.getAttribute(FragmentadoRegistry.MUGA);
        if (instance != null) {
            instance.setBaseValue(Mth.clamp(value, 0.0, FragmentadoRegistry.MAX_MUGA));
        }
    }

    // Uma kill com a Arayashiki (chamado pelo SoulMend, no lugar da cura): recupera parte de si
    public static void onKill(ServerPlayer killer, boolean player) {
        addMuga(killer, player ? PLAYER_KILL_MUGA : MOB_KILL_MUGA);
    }

    // Um golpe de Julgamento com ela desembainhada (chamado pelo GhostlyComposition, no lugar do dano no espírito)
    public static void onSmiteHit(ServerPlayer player, int level) {
        addMuga(player, Math.max(1, level));
    }

    // Só existe na mão do dono, no espaço em que foi sacada (ou em qualquer lugar com a bigorna ou a pedra de amolar)
    public static boolean isValidHere(ServerPlayer player, ItemStack stack, int slot) {
        if (UPGRADING.contains(player.getUUID()) && isEvolved(player)) {
            return true;
        }
        Integer drawnSlot = DRAWN.get(player.getUUID());
        Inventory inventory = player.getInventory();
        return drawnSlot != null && drawnSlot == slot && inBody(player)
                && slot < inventory.items.size() && inventory.items.get(slot) == stack;
    }

    public static boolean canMoveWithMouse(Player player) {
        return WeaponUpgrades.isUpgradeMenu(player.containerMenu);
    }

    // A Arayashiki do dono como ela está (a da bigorna, ou a nova), selada ou desembainhada
    public static ItemStack createBlade(Player player, boolean unsheathed) {
        ItemStack template = player.getData(FragmentadoRegistry.TEMPLATE);
        ItemStack blade = template.isEmpty() ? new ItemStack(FragmentadoRegistry.ARAYASHIKI.get()) : template.copyWithCount(1);
        setState(blade, unsheathed);
        return blade;
    }

    private static void setState(ItemStack blade, boolean unsheathed) {
        blade.set(DataComponents.ATTRIBUTE_MODIFIERS, ArayashikiItem.attributes(unsheathed));
        if (unsheathed) {
            blade.set(FragmentadoRegistry.UNSHEATHED_BLADE.get(), true);
        } else {
            blade.remove(FragmentadoRegistry.UNSHEATHED_BLADE.get());
        }
    }

    // ===== As teclas =====

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_arayashiki")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    if (fresh(player, LAST_DRAW_PRESS)) {
                        toggle(player);
                    }
                    return 1;
                }));
        event.getDispatcher().register(Commands.literal("megusmp_origins_arayashiki_unsheathe")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    if (fresh(player, LAST_UNSHEATHE_PRESS)) {
                        toggleUnsheathe(player);
                    }
                    return 1;
                }));
    }

    // Segurar a tecla não repete
    private static boolean fresh(ServerPlayer player, Map<UUID, Integer> last) {
        int presses = SkillKeyPayload.presses(player);
        Integer before = last.put(player.getUUID(), presses);
        return before == null || presses > before;
    }

    // A tecla 2, ou o clique no espaço exclusivo na tela do inventário: saca ou guarda
    public static void toggle(ServerPlayer player) {
        if (!isEvolved(player)) {
            return;
        }
        if (DRAWN.containsKey(player.getUUID())) {
            store(player, true);
        } else if (!inBody(player)) {
            player.displayClientMessage(Component.literal("A lâmina só existe num corpo").withStyle(ChatFormatting.GRAY), true);
        } else {
            draw(player);
        }
    }

    // A tecla 3: desembainha (sacando antes, se preciso) ou embainha
    private static void toggleUnsheathe(ServerPlayer player) {
        if (!isEvolved(player)) {
            return;
        }
        if (UNSHEATHED.contains(player.getUUID())) {
            end(player, End.EARLY);
            return;
        }
        if (!inBody(player)) {
            player.displayClientMessage(Component.literal("A lâmina só existe num corpo").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (muga(player) >= FragmentadoRegistry.MAX_MUGA) {
            player.displayClientMessage(Component.literal("Não resta nada de você").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (!DRAWN.containsKey(player.getUUID())) {
            draw(player);
            if (!DRAWN.containsKey(player.getUUID())) {
                return;
            }
        }
        start(player);
    }

    // ===== Sacar e guardar =====

    private static void draw(ServerPlayer player) {
        if (player.isSpectator() || player.isDeadOrDying() || player.containerMenu != player.inventoryMenu) {
            return;
        }
        giveBackStash(player, -1);
        Inventory inventory = player.getInventory();
        int slot = inventory.selected;
        player.setData(FragmentadoRegistry.STASH, inventory.getItem(slot));
        inventory.setItem(slot, createBlade(player, UNSHEATHED.contains(player.getUUID())));
        DRAWN.put(player.getUUID(), slot);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ARMOR_EQUIP_NETHERITE.value(), SoundSource.PLAYERS, 1.0f, 0.7f);
    }

    // Tira a espada de onde estiver e devolve o item guardado ao espaço dela. Desembainhada, guardá-la a embainha antes
    private static void store(ServerPlayer player, boolean withSound) {
        if (UNSHEATHED.contains(player.getUUID())) {
            end(player, End.EARLY);
        }
        if (UPGRADING.remove(player.getUUID())) {
            adoptFromInventory(player);
        }
        Integer slot = DRAWN.remove(player.getUUID());
        removeCopies(player);
        giveBackStash(player, slot == null ? -1 : slot);
        if (withSound) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ARMOR_EQUIP_GENERIC.value(), SoundSource.PLAYERS, 0.8f, 0.8f);
        }
    }

    private static void giveBackStash(ServerPlayer player, int slot) {
        ItemStack stash = player.getData(FragmentadoRegistry.STASH);
        if (stash.isEmpty()) {
            return;
        }
        player.setData(FragmentadoRegistry.STASH, ItemStack.EMPTY);
        // Volta o que era dele: não conta como chegada proibida do Cristal de Ygvar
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
            if (inventory.getItem(i).getItem() instanceof ArayashikiItem) {
                inventory.setItem(i, ItemStack.EMPTY);
            }
        }
        if (player.containerMenu.getCarried().getItem() instanceof ArayashikiItem) {
            player.containerMenu.setCarried(ItemStack.EMPTY);
        }
    }

    // O cliente tira o item da mão sozinho ao apertar Q: o espaço é marcado como diferente para ser reenviado
    public static void resyncSelected(ServerPlayer player) {
        Inventory inventory = player.getInventory();
        player.containerMenu.findSlot(inventory, inventory.selected)
                .ifPresent(index -> player.containerMenu.setRemoteSlot(index, ItemStack.EMPTY));
    }

    // ===== Desembainhar e embainhar =====

    private static void start(ServerPlayer player) {
        UNSHEATHED.add(player.getUUID());
        AttributeInstance state = player.getAttribute(FragmentadoRegistry.UNSHEATHED);
        if (state != null) {
            state.addOrUpdateTransientModifier(new AttributeModifier(UNSHEATHED_ID, 1.0, AttributeModifier.Operation.ADD_VALUE));
        }
        refreshHeld(player);
        applyBuffs(player);
        ServerLevel level = player.serverLevel();
        double y = player.getY() + player.getBbHeight() * 0.6;
        // Como o Além do Limite: a fumaça escura saindo do corpo, agora com o brilho frio da lâmina
        level.sendParticles(ParticleTypes.LARGE_SMOKE, player.getX(), y, player.getZ(), 25, 0.4, 0.5, 0.4, 0.03);
        level.sendParticles(ParticleTypes.END_ROD, player.getX(), y, player.getZ(), 20, 0.4, 0.6, 0.4, 0.08);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_SONIC_CHARGE,
                SoundSource.PLAYERS, 1.0f, 1.6f);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WITHER_SHOOT,
                SoundSource.PLAYERS, 0.6f, 0.6f);
        player.displayClientMessage(Component.literal("Arayashiki desembainhada").withStyle(ChatFormatting.DARK_AQUA), true);
    }

    private static void end(ServerPlayer player, End reason) {
        if (!UNSHEATHED.remove(player.getUUID())) {
            return;
        }
        AttributeInstance state = player.getAttribute(FragmentadoRegistry.UNSHEATHED);
        if (state != null) {
            state.removeModifier(UNSHEATHED_ID);
        }
        refreshHeld(player);
        removeBuffs(player);
        switch (reason) {
            case EARLY -> {
                boolean combat = InCombat.isInCombat(player);
                int ticks = combat ? EARLY_COMBAT_TICKS : EARLY_CALM_TICKS;
                int amplifier = combat ? 1 : 0;
                player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, ticks, amplifier));
                player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, amplifier));
                player.displayClientMessage(Component.literal("Arayashiki embainhada").withStyle(ChatFormatting.GRAY), true);
            }
            case OVERFLOW -> {
                for (Holder<MobEffect> debuff : OVERFLOW_DEBUFFS) {
                    player.addEffect(new MobEffectInstance(debuff, OVERFLOW_TICKS, OVERFLOW_AMPLIFIER));
                }
                player.displayClientMessage(Component.literal("Quase nada resta de você...")
                        .withStyle(ChatFormatting.DARK_GRAY), true);
            }
            case SILENT -> {
            }
        }
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.PLAYERS, 0.6f, 0.6f);
    }

    // A espada da mão acompanha o estado (dano, velocidade, bloqueio)
    private static void refreshHeld(ServerPlayer player) {
        Integer slot = DRAWN.get(player.getUUID());
        if (slot == null) {
            return;
        }
        ItemStack held = player.getInventory().getItem(slot);
        if (held.getItem() instanceof ArayashikiItem
                && ArayashikiItem.isUnsheathed(held) != UNSHEATHED.contains(player.getUUID())) {
            setState(held, UNSHEATHED.contains(player.getUUID()));
        }
    }

    // O Além do Limite integrado: Força II e Resistência II enquanto ela estiver desembainhada
    private static void applyBuffs(ServerPlayer player) {
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, BUFF_TICKS, BUFF_AMPLIFIER, false, false, true));
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, BUFF_TICKS, BUFF_AMPLIFIER, false, false, true));
    }

    // Só tira os dela (mesmo nível e curtos): uma poção mais forte ou mais longa fica
    private static void removeBuffs(ServerPlayer player) {
        for (Holder<MobEffect> buff : List.of(MobEffects.DAMAGE_BOOST, MobEffects.DAMAGE_RESISTANCE)) {
            MobEffectInstance current = player.getEffect(buff);
            if (current != null && current.getAmplifier() == BUFF_AMPLIFIER && current.getDuration() <= BUFF_TICKS) {
                player.removeEffect(buff);
            }
        }
    }

    // Os buffs da própria espada (o Defragmentation em si mesmo não os tira)
    public static boolean isOwnBuff(ServerPlayer player, MobEffectInstance effect) {
        return UNSHEATHED.contains(player.getUUID()) && effect.getAmplifier() == BUFF_AMPLIFIER
                && effect.getDuration() <= BUFF_TICKS
                && (effect.getEffect().value() == MobEffects.DAMAGE_BOOST.value()
                || effect.getEffect().value() == MobEffects.DAMAGE_RESISTANCE.value());
    }

    // ===== A cada tick =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        UUID id = player.getUUID();
        if (isEvolved(player)) {
            sync(player);
        } else if (SYNCED.remove(id) != null) {
            ArayashikiSyncPayload.send(player, ItemStack.EMPTY);
        }
        ErasingSlash.syncClock(player);

        if (UNSHEATHED.contains(id)) {
            tickUnsheathed(player);
        }

        Integer slot = DRAWN.get(id);
        if (slot == null) {
            return;
        }
        if (UPGRADING.contains(id)) {
            if (!WeaponUpgrades.isUpgradeMenu(player.containerMenu)) {
                store(player, false);
            } else {
                adoptFromInventory(player);
            }
            return;
        }
        // Saiu do corpo, deixou de ser Evoluído, trocou de espaço na hotbar ou a espada saiu da mão
        if (!inBody(player)) {
            store(player, false);
        } else if (player.getInventory().selected != slot || !isDrawn(player)) {
            store(player, true);
        } else if (player.tickCount % SYNC_TICKS == 0) {
            refreshHeld(player);
        }
    }

    private static void tickUnsheathed(ServerPlayer player) {
        if (!inBody(player) || !player.isAlive()) {
            end(player, player.isAlive() ? End.EARLY : End.SILENT);
            return;
        }
        addMuga(player, DRAIN_PER_TICK);
        if (player.tickCount % BUFF_REFRESH_TICKS == 0) {
            applyBuffs(player);
        }
        if (muga(player) < FragmentadoRegistry.MAX_MUGA) {
            return;
        }
        if (InCombat.isInCombat(player)) {
            end(player, End.SILENT);
            GhostlyComposition.erase(player);
        } else {
            end(player, End.OVERFLOW);
        }
    }

    // O espaço exclusivo do cliente: a espada como ela está (encantamentos, nome, estado), conferida de tempos em tempos
    private static void sync(ServerPlayer player) {
        ItemStack last = SYNCED.get(player.getUUID());
        if (last != null && player.tickCount % SYNC_TICKS != 0) {
            return;
        }
        ItemStack now = createBlade(player, UNSHEATHED.contains(player.getUUID()));
        if (last == null || !ItemStack.matches(now, last)) {
            SYNCED.put(player.getUUID(), now);
            ArayashikiSyncPayload.send(player, now);
        }
    }

    // ===== Bigorna e pedra de amolar (como a Yamato) =====

    @SubscribeEvent
    public static void onContainerOpen(PlayerContainerEvent.Open event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !DRAWN.containsKey(player.getUUID())) {
            return;
        }
        if (WeaponUpgrades.isUpgradeMenu(event.getContainer()) && !UNSHEATHED.contains(player.getUUID())) {
            UPGRADING.add(player.getUUID());
        } else if (!(event.getContainer() instanceof InventoryMenu)) {
            store(player, true);
        }
    }

    @SubscribeEvent
    public static void onContainerClose(PlayerContainerEvent.Close event) {
        if (event.getEntity() instanceof ServerPlayer player && UPGRADING.contains(player.getUUID())) {
            store(player, true);
        }
    }

    @SubscribeEvent
    public static void onAnvilRepair(AnvilRepairEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getLeft().getItem() instanceof ArayashikiItem
                && event.getOutput().getItem() instanceof ArayashikiItem && isEvolved(player)) {
            saveTemplate(player, event.getOutput());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onGrindstoneTake(GrindstoneEvent.OnTakeItem event) {
        if (!(event.getPlayer() instanceof ServerPlayer player) || !isEvolved(player)) {
            return;
        }
        ItemStack input = event.getTopItem().getItem() instanceof ArayashikiItem ? event.getTopItem() : event.getBottomItem();
        if (input.getItem() instanceof ArayashikiItem) {
            saveTemplate(player, WeaponUpgrades.disenchanted(input));
        }
    }

    private static void adoptFromInventory(ServerPlayer player) {
        ItemStack blade = WeaponUpgrades.findInInventory(player, stack -> stack.getItem() instanceof ArayashikiItem);
        if (!blade.isEmpty() && isEvolved(player)) {
            saveTemplate(player, blade);
        }
    }

    // A espada salva: encantamentos e nome, sempre selada (o estado vem de createBlade)
    private static void saveTemplate(ServerPlayer player, ItemStack blade) {
        ItemStack template = blade.copyWithCount(1);
        setState(template, false);
        if (!ItemStack.matches(template, player.getData(FragmentadoRegistry.TEMPLATE))) {
            player.setData(FragmentadoRegistry.TEMPLATE, template);
        }
    }

    // ===== O que mexeria nela =====

    @SubscribeEvent
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (event.getItemStack().getItem() instanceof ArayashikiItem) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getItemStack().getItem() instanceof ArayashikiItem) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getItemStack().getItem() instanceof ArayashikiItem
                && event.getLevel().getBlockState(event.getPos()).getBlock() instanceof DecoratedPotBlock) {
            event.setUseBlock(TriState.FALSE);
        }
    }

    @SubscribeEvent
    public static void onSwapHands(LivingSwapItemsEvent.Hands event) {
        if (event.getEntity() instanceof ServerPlayer player && DRAWN.containsKey(player.getUUID())) {
            event.setCanceled(true);
        }
    }

    // A morte (do corpo tomado ou a de verdade) a guarda antes dos drops. Desembainhada, conta como embainhar antes: o
    // corpo morrer é sair dele (na morte de verdade os efeitos somem de qualquer jeito)
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && DRAWN.containsKey(player.getUUID())) {
            store(player, false);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDrops(LivingDropsEvent event) {
        event.getDrops().removeIf(drop -> drop.getItem().getItem() instanceof ArayashikiItem);
    }

    // Um novo começo: a Muga zera
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (event.isWasDeath()) {
            setMuga(event.getEntity(), 0.0);
        } else {
            setMuga(event.getEntity(), muga(event.getOriginal()));
        }
    }

    // Sair do jogo com ela desembainhada conta como embainhar antes (a punição vai com ele)
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            SYNCED.remove(player.getUUID());
            end(player, End.EARLY);
            if (DRAWN.containsKey(player.getUUID())) {
                store(player, false);
            }
            LAST_DRAW_PRESS.remove(player.getUUID());
            LAST_UNSHEATHE_PRESS.remove(player.getUUID());
        }
    }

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
        UNSHEATHED.clear();
        UPGRADING.clear();
        SYNCED.clear();
        LAST_DRAW_PRESS.clear();
        LAST_UNSHEATHE_PRESS.clear();
    }
}
