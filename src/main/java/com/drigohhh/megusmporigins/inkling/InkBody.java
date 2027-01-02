package com.drigohhh.megusmporigins.inkling;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.item.oath.DivineAppleItem;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.CandleCakeBlock;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;

// Corpo de Tinta (a passiva dos Inklings):
// - leva 5x o dano de fogo e de lava; depois de cair fundido (InkFusion), 2x o de tudo (nunca os dois juntos: fogo
//   continua 5x);
// - molhado (água, chuva, bolhas), não usa skills (Inkling.canUse);
// - só come bolsas de tinta (a comum e a brilhante). Elas não são comida para mais ninguém: como o guano (GuanoEating), a
//   comida é posta na pilha quando ele começa a comer e sai ao terminar. Qualquer outra comida e o bolo são recusados;
//   poções e as Maçãs Divinas continuam liberadas;
// - em cima da própria área de tinta, cansa metade (a fome cai na metade da velocidade).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class InkBody {
    private static final float FIRE_HURT = 5.0f;
    // Depois de cair fundido (InkFusion)
    private static final float WEAK_HURT = 2.0f;
    private static final float TIRED_ON_INK = 0.5f;
    private static final FoodProperties INK = new FoodProperties.Builder().nutrition(6).saturationModifier(0.6f).build();
    private static final FoodProperties GLOW_INK = new FoodProperties.Builder().nutrition(8).saturationModifier(0.8f).build();

    // O cansaço dele no último tick, em cima da tinta
    private static final Map<UUID, Float> EXHAUSTION = PlayerMemory.untilLogout();

    private InkBody() {}

    // ===== Dano =====

    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !Inkling.isInkling(player)
                || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        // Fogo fraco continua 5x: fica o maior dos dois, não os dois juntos
        float factor = event.getSource().is(DamageTypeTags.IS_FIRE) ? FIRE_HURT : 1.0f;
        if (InkFusion.isWeak(player)) {
            factor = Math.max(factor, WEAK_HURT);
        }
        if (factor > 1.0f) {
            event.setAmount(event.getAmount() * factor);
        }
    }

    // ===== Comida =====

    // Nos dois lados, para quem chama do tooltip também
    @Nullable
    public static FoodProperties ink(ItemStack stack) {
        return stack.is(Items.INK_SAC) ? INK : stack.is(Items.GLOW_INK_SAC) ? GLOW_INK : null;
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        Player player = event.getEntity();
        ItemStack stack = event.getItemStack();
        FoodProperties food = ink(stack);
        if (food == null || !Inkling.isInkling(player) || !player.canEat(false)) {
            return;
        }
        stack.set(DataComponents.FOOD, food);
        player.startUsingItem(event.getHand());
        if (!player.isUsingItem()) {
            // Outro mod cancelou o comer
            stack.remove(DataComponents.FOOD);
            return;
        }
        event.setCancellationResult(InteractionResult.CONSUME);
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onStartEating(LivingEntityUseItemEvent.Start event) {
        if (!(event.getEntity() instanceof Player player) || !Inkling.isInkling(player)) {
            return;
        }
        ItemStack stack = event.getItem();
        FoodProperties food = stack.getFoodProperties(player);
        if (food == null || food.nutrition() <= 0 || ink(stack) != null || stack.getItem() instanceof DivineAppleItem) {
            return;
        }
        event.setCanceled(true);
        refuse(player);
    }

    @SubscribeEvent
    public static void onFinishEating(LivingEntityUseItemEvent.Finish event) {
        if (event.getEntity() instanceof Player && ink(event.getItem()) != null) {
            stripFood(event.getResultStack());
            if (event.getEntity() instanceof ServerPlayer player) {
                player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.INK_SAC_USE,
                        SoundSource.PLAYERS, 0.8f, 0.7f);
            }
        }
    }

    @SubscribeEvent
    public static void onStopEating(LivingEntityUseItemEvent.Stop event) {
        stripFood(event.getItem());
    }

    @SubscribeEvent
    public static void onToss(ItemTossEvent event) {
        stripFood(event.getEntity().getItem());
    }

    private static void stripFood(ItemStack stack) {
        FoodProperties food = ink(stack);
        // Só a que foi posta aqui
        if (food != null && food.equals(stack.get(DataComponents.FOOD))) {
            stack.remove(DataComponents.FOOD);
        }
    }

    // O bolo é comido com o clique no bloco
    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (!Inkling.isInkling(player) || !player.canEat(false)) {
            return;
        }
        Block block = player.level().getBlockState(event.getPos()).getBlock();
        if (block instanceof CakeBlock || block instanceof CandleCakeBlock) {
            event.setUseBlock(TriState.FALSE);
            refuse(player);
        }
    }

    private static void refuse(Player player) {
        if (player instanceof ServerPlayer server) {
            Inkling.notice(server, "diet");
        }
    }

    // ===== A cada tick =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        // A comida fora da boca (trocou de espaço no meio, perdeu a origem): a bolsa volta ao normal
        if (player.tickCount % 5 == 0) {
            ItemStack eating = player.isUsingItem() ? player.getUseItem() : ItemStack.EMPTY;
            Inventory inventory = player.getInventory();
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                ItemStack stack = inventory.getItem(i);
                if (stack != eating) {
                    stripFood(stack);
                }
            }
            stripFood(player.containerMenu.getCarried());
        }
        if (!Inkling.isInkling(player) || !InkZones.isOnOwnInk(player)) {
            EXHAUSTION.remove(player.getUUID());
            return;
        }
        FoodData food = player.getFoodData();
        Float last = EXHAUSTION.get(player.getUUID());
        float now = food.getExhaustionLevel();
        if (last != null && now > last) {
            now = last + (now - last) * TIRED_ON_INK;
            food.setExhaustion(now);
        }
        EXHAUSTION.put(player.getUUID(), now);
    }
}
