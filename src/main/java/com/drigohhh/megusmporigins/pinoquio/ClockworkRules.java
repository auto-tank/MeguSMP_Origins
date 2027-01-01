package com.drigohhh.megusmporigins.pinoquio;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.abysswalker.HollowBreak;
import com.drigohhh.megusmporigins.util.SafeSlots;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

// Posso me mexer! Posso falar!: as regras do corpo de corda (o estado vem de ClockworkBody).
// - Sempre: sem fome (a barra some pelo hide_hud_bar do NeoOrigins; a fome fica cheia com um pouco de saturação, então
//   a regeneração natural cura meio coração a cada 2s, como a de quem acabou de comer, mas sem acabar).
// - Petrificado: nada o machuca nem o cura, não age, não pega itens, não passa por portais e os mobs o ignoram.
// - Forma de coração: hitbox e olhos de 1 bloco (o desenho fica do tamanho do modelo), nada o machuca nem o empurra, os
//   socos empurram mas não ferem, quebra blocos como uma picareta de ferro e os mobs o ignoram. Tem um espaço de
//   inventário só (o primeiro da barra, sempre selecionado): pega itens do chão que caibam nele, mexe em baús e usa o
//   que estiver segurando.
// Só o vazio, o /kill e a perda do Órgão P passam pela proteção (dano com a tag bypasses_invulnerability).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class ClockworkRules {
    private static final int MAX_FOOD = 20;
    // Com a fome cheia e saturação, o vanilla cura saturação/6 de vida a cada 10 ticks: 1,5 dá meio coração a cada 2s
    // (3 daria meio coração por segundo; 6, o máximo vanilla, um coração por segundo). A saturação nunca acaba: é
    // reposta todo tick.
    private static final float REGEN_SATURATION = 1.5f;
    // O espaço do coração: o primeiro da barra
    private static final int HEART_SLOT = 0;

    private ClockworkRules() {}

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Pre event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !ClockworkBody.isClockwork(player)) {
            return;
        }
        FoodData food = player.getFoodData();
        food.setFoodLevel(MAX_FOOD);
        food.setSaturation(REGEN_SATURATION);
        food.setExhaustion(0.0f);
    }

    // Forma de coração: só o tamanho de jogo cai para 1 bloco (hitbox, olhos e câmera), sem mexer no desenho: o modelo
    // do coração no CPM já foi feito no tamanho certo. Degrau e alcances proporcionais ficam em ClockworkBody.
    // Vale nos dois lados. O evento também dispara no construtor, quando os atributos ainda não existem (isAddedToLevel).
    @SubscribeEvent
    public static void onSize(EntityEvent.Size event) {
        // Com o Pym, quem encolhe é ele (o Pehkui por baixo): aqui encolheria de novo
        if (event.getEntity() instanceof Player player && player.isAddedToLevel() && ClockworkBody.isHeartForm(player)
                && !ClockworkBody.heartUsesPym()) {
            event.setNewSize(event.getNewSize().scale(1.0f, ClockworkBody.HEART_HEIGHT_FACTOR));
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof Player player && ClockworkBody.state(player) != ClockworkBody.NORMAL
                && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setCanceled(true);
        }
    }

    // O golpe da forma de coração (soco, arma, flecha...) empurra, mas não tira vida
    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Pre event) {
        if (event.getSource().getEntity() instanceof Player attacker && ClockworkBody.isHeartForm(attacker)) {
            event.setNewDamage(0.0f);
        }
    }

    // Petrificado não se cura: a vida fica no mínimo até ele voltar
    @SubscribeEvent
    public static void onHeal(LivingHealEvent event) {
        if (event.getEntity() instanceof Player player && ClockworkBody.isPetrified(player)) {
            event.setCanceled(true);
        }
    }

    // Os mobs não miram em uma estátua nem no coração (os que já miravam esquecem; ver ClockworkBody)
    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        if (event.getNewAboutToBeSetTarget() instanceof Player player && ClockworkBody.state(player) != ClockworkBody.NORMAL) {
            event.setCanceled(true);
        }
    }

    // Petrificado não pega nada; o coração só pega o que couber no espaço dele
    @SubscribeEvent
    public static void onPickup(ItemEntityPickupEvent.Pre event) {
        Player player = event.getPlayer();
        if (ClockworkBody.isPetrified(player)
                || (ClockworkBody.isHeartForm(player) && !fitsInHeartSlot(player, event.getItemEntity().getItem()))) {
            event.setCanPickup(TriState.FALSE);
        }
    }

    private static boolean fitsInHeartSlot(Player player, ItemStack stack) {
        ItemStack held = player.getInventory().getItem(HEART_SLOT);
        return held.isEmpty() || (ItemStack.isSameItemSameComponents(held, stack) && held.getCount() < held.getMaxStackSize());
    }

    @SubscribeEvent
    public static void onTravel(EntityTravelToDimensionEvent event) {
        // O fim do Hollow Break devolve todo mundo de onde veio, até as estátuas
        if (event.getEntity() instanceof Player player && ClockworkBody.isPetrified(player) && !HollowBreak.isReturning()) {
            event.setCanceled(true);
        }
    }

    // ===== Petrificado não age (nos dois lados, para o cliente nem tentar) =====

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        cancelIfPetrified(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        cancelIfPetrified(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        cancelIfPetrified(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        cancelIfPetrified(event.getPlayer(), event);
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        cancelIfPetrified(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getEntity() instanceof Player player) {
            cancelIfPetrified(player, event);
        }
    }

    // A devolução do Órgão P (ClockworkBody) é de quem está normal, não passa por aqui
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        cancelIfPetrified(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        cancelIfPetrified(event.getEntity(), event);
    }

    private static void cancelIfPetrified(Player player, ICancellableEvent event) {
        if (player != null && ClockworkBody.isPetrified(player)) {
            event.setCanceled(true);
        }
    }

    // ===== Forma de coração: um espaço de inventário só =====

    // Sempre com o espaço do coração na mão. Fora de uma tela, o que estiver em qualquer outro espaço (vindo de um
    // comando, por exemplo) cai no chão; com um baú aberto os itens podem passar por eles (ver onContainerClose).
    @SubscribeEvent
    public static void onPlayerTickPost(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !ClockworkBody.isHeartForm(player)) {
            return;
        }
        // De pé, ou agachado com o shift (a animação de agachar do modelo); nunca rastejando (ver ClockworkBody)
        player.setForcedPose(player.isShiftKeyDown() ? Pose.CROUCHING : Pose.STANDING);
        Inventory inventory = player.getInventory();
        inventory.selected = HEART_SLOT;
        if (player.containerMenu != player.inventoryMenu) {
            return;
        }
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (i != HEART_SLOT && !inventory.getItem(i).isEmpty()) {
                player.drop(inventory.removeItemNoUpdate(i), false, false);
            }
        }
    }

    // Ao fechar um baú (barril, carrinho com baú, baú do End...), o que ficou nos outros espaços volta para ele; o que
    // não couber cai no chão no tick seguinte (onPlayerTickPost)
    @SubscribeEvent
    public static void onContainerClose(PlayerContainerEvent.Close event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !ClockworkBody.isHeartForm(player)) {
            return;
        }
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack extra = inventory.getItem(i);
            if (i == HEART_SLOT || extra.isEmpty()) {
                continue;
            }
            for (Slot slot : event.getContainer().slots) {
                if (extra.isEmpty()) {
                    break;
                }
                // Slot quebrado de outro mod (ver SafeSlots) fica de fora
                if (keepsItems(slot.container) && SafeSlots.readable(slot) && slot.mayPlace(extra)) {
                    extra = slot.safeInsert(extra);
                }
            }
            inventory.setItem(i, extra);
        }
    }

    // Containers que guardam os itens depois que a tela fecha (a grade de craft, a bigorna e afins devolvem tudo)
    private static boolean keepsItems(Container container) {
        return container instanceof BlockEntity || container instanceof CompoundContainer || container instanceof Entity
                || container instanceof PlayerEnderChestContainer;
    }

    // ===== Forma de coração: sem ferramenta, a mão vale uma picareta de ferro (velocidade e drops), nos dois lados =====

    @SubscribeEvent
    public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        Player player = event.getEntity();
        // Com uma ferramenta de verdade no espaço do coração, vale a ferramenta
        if (!ClockworkBody.isHeartForm(player) || player.getMainHandItem().getDestroySpeed(event.getState()) > 1.0f) {
            return;
        }
        float speed = Items.IRON_PICKAXE.getDefaultInstance().getDestroySpeed(event.getState());
        if (speed > 1.0f) {
            event.setNewSpeed(event.getNewSpeed() * speed);
        }
    }

    @SubscribeEvent
    public static void onHarvestCheck(PlayerEvent.HarvestCheck event) {
        if (ClockworkBody.isHeartForm(event.getEntity())) {
            ItemStack pickaxe = Items.IRON_PICKAXE.getDefaultInstance();
            if (pickaxe.isCorrectToolForDrops(event.getTargetBlock())) {
                event.setCanHarvest(true);
            }
        }
    }
}
