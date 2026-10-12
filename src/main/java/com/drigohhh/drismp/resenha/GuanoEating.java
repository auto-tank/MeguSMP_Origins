package com.drigohhh.drismp.resenha;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.registry.resenha.GuanoRegistry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

// O guano é um item de arremessar do Alex's Caves. Quem tem o Banquete de Guano come em vez de arremessar,
// do mesmo jeito que o vanilla faz com comida: começa a usar o item nos dois lados (cliente e servidor).
@EventBusSubscriber(modid = DriSMP.MODID)
public final class GuanoEating {

    private GuanoEating() {}

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        Player player = event.getEntity();
        ItemStack stack = event.getItemStack();
        FoodProperties food = stack.get(DataComponents.FOOD);
        if (food == null || !isGuano(stack) || !canEatGuano(player) || !player.canEat(food.canAlwaysEat())) {
            return;
        }
        player.startUsingItem(event.getHand());
        event.setCancellationResult(InteractionResult.CONSUME);
        event.setCanceled(true);
    }

    private static boolean isGuano(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(GuanoRegistry.GUANO);
    }

    private static boolean canEatGuano(Player player) {
        return player.getAttributeValue(GuanoRegistry.GUANO_EATER) > 0;
    }
}
