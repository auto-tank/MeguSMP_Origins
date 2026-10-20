package com.drigohhh.drismp.pinoquio;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.entity.pinoquio.PinocchioStatueEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
// - Sempre: sem fome (a barra some pelo hide_hud_bar do NeoOrigins; a fome fica cheia e sem saturação, então a
//   regeneração natural segue o ritmo normal, meio coração a cada 4s).
// - Petrificado: nada o machuca nem o cura, não age, não pega itens, não passa por portais e os mobs o ignoram.
// - Forma de coração: hitbox e olhos de 1 bloco (o desenho fica do tamanho do modelo), nada o machuca nem o empurra, os
//   socos empurram mas não ferem, não tem inventário (não pega itens nem abre telas), quebra blocos como uma picareta
//   de ferro e os mobs o ignoram.
// Só o vazio, o /kill e a perda do Órgão P passam pela proteção (dano com a tag bypasses_invulnerability).
@EventBusSubscriber(modid = DriSMP.MODID)
public final class ClockworkRules {
    private static final int MAX_FOOD = 20;

    private ClockworkRules() {}

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Pre event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !ClockworkBody.isClockwork(player)) {
            return;
        }
        FoodData food = player.getFoodData();
        food.setFoodLevel(MAX_FOOD);
        food.setSaturation(0.0f);
        food.setExhaustion(0.0f);
    }

    // Forma de coração: só o tamanho de jogo cai para 1 bloco (hitbox, olhos e câmera), sem mexer no desenho: o modelo
    // do coração no CPM já foi feito no tamanho certo. Degrau, pulo e alcances proporcionais ficam em ClockworkBody.
    // Vale nos dois lados. O evento também dispara no construtor, quando os atributos ainda não existem (isAddedToLevel).
    @SubscribeEvent
    public static void onSize(EntityEvent.Size event) {
        if (event.getEntity() instanceof Player player && player.isAddedToLevel() && ClockworkBody.isHeartForm(player)) {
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

    // O soco da forma de coração empurra, mas não tira vida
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

    @SubscribeEvent
    public static void onPickup(ItemEntityPickupEvent.Pre event) {
        if (ClockworkBody.state(event.getPlayer()) != ClockworkBody.NORMAL) {
            event.setCanPickup(TriState.FALSE);
        }
    }

    @SubscribeEvent
    public static void onTravel(EntityTravelToDimensionEvent event) {
        if (event.getEntity() instanceof Player player && ClockworkBody.isPetrified(player)) {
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

    private static void cancelIfPetrified(Player player, ICancellableEvent event) {
        if (player != null && ClockworkBody.isPetrified(player)) {
            event.setCanceled(true);
        }
    }

    // ===== Petrificado ou coração: nada de itens nem de mexer em entidades (a não ser na própria estátua) =====

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        cancelIfNotNormal(event.getEntity(), event);
    }

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getEntity() instanceof Player player) {
            cancelIfNotNormal(player, event);
        }
    }

    // A estátua (PinocchioStatueEntity.interact) e a devolução do Órgão P (ClockworkBody) não passam por aqui:
    // quem está nessas situações não é barrado
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (ClockworkBody.isPetrified(event.getEntity())
                || (ClockworkBody.isHeartForm(event.getEntity()) && !isOwnStatue(event.getEntity(), event.getTarget()))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        cancelIfNotNormal(event.getEntity(), event);
    }

    private static boolean isOwnStatue(Player player, Entity target) {
        return target instanceof PinocchioStatueEntity statue && player.getUUID().equals(statue.getOwnerUUID());
    }

    private static void cancelIfNotNormal(Player player, ICancellableEvent event) {
        if (player != null && ClockworkBody.state(player) != ClockworkBody.NORMAL) {
            event.setCanceled(true);
        }
    }

    // O coração não tem inventário: qualquer tela de container (baú, fornalha, cavalo, aldeão...) fecha na hora
    @SubscribeEvent
    public static void onContainerOpen(PlayerContainerEvent.Open event) {
        if (event.getEntity() instanceof ServerPlayer player && ClockworkBody.isHeartForm(player)) {
            player.closeContainer();
        }
    }

    // ===== Forma de coração: a mão vale uma picareta de ferro (velocidade e drops), nos dois lados =====

    @SubscribeEvent
    public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        if (!ClockworkBody.isHeartForm(event.getEntity())) {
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
