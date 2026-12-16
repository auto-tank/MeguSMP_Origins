package com.drigohhh.megusmporigins.resenha.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.resenha.GuanoEating;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

// O guano não é comida no item (ver GuanoEating): só quem tem o Banquete de Guano vê no tooltip que dá para comer.
// Na recarga o vanilla recusa o clique direito antes de qualquer evento (nem come nem arremessa), então ela aparece
// no tooltip e num aviso na barra de ação ao tentar usar, além da sombra na hotbar.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class GuanoTooltip {
    private GuanoTooltip() {}

    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent event) {
        Player player = event.getEntity();
        ItemStack stack = event.getItemStack();
        if (player == null || !GuanoEating.isGuano(stack) || !GuanoEating.canEatGuano(player)) {
            return;
        }
        int at = Math.min(1, event.getToolTip().size());
        event.getToolTip().add(at, Component.translatable("item.megusmp_origins.guano.edible").withStyle(ChatFormatting.GREEN));
        Component how = player.getCooldowns().isOnCooldown(stack.getItem())
                ? Component.translatable("item.megusmp_origins.guano.cooldown").withStyle(ChatFormatting.RED)
                : Component.translatable("item.megusmp_origins.guano.edible.how").withStyle(ChatFormatting.GRAY);
        event.getToolTip().add(at + 1, how);
    }

    @SubscribeEvent
    public static void onUseKey(InputEvent.InteractionKeyMappingTriggered event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (!event.isUseItem() || player == null) {
            return;
        }
        ItemStack stack = player.getItemInHand(event.getHand());
        if (GuanoEating.isGuano(stack) && GuanoEating.canEatGuano(player)
                && player.getCooldowns().isOnCooldown(stack.getItem())) {
            player.displayClientMessage(Component.translatable("item.megusmp_origins.guano.cooldown")
                    .withStyle(ChatFormatting.RED), true);
        }
    }
}
