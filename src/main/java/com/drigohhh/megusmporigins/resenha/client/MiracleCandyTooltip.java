package com.drigohhh.megusmporigins.resenha.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.resenha.MiracleCandy;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

// A recarga dos doces do Doce Milagroso (ver MiracleCandy): além da sombra na hotbar, aparece no tooltip do doce e num
// aviso na barra de ação ao tentar comê-lo (o vanilla recusa o clique direito em recarga antes de qualquer evento).
// Fora da recarga nada aparece: a passiva é secreta.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class MiracleCandyTooltip {
    private MiracleCandyTooltip() {}

    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent event) {
        Player player = event.getEntity();
        ItemStack stack = event.getItemStack();
        if (player == null || !onCooldown(player, stack)) {
            return;
        }
        event.getToolTip().add(Math.min(1, event.getToolTip().size()), MiracleCandy.cooldownMessage());
    }

    @SubscribeEvent
    public static void onUseKey(InputEvent.InteractionKeyMappingTriggered event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (event.isUseItem() && player != null && onCooldown(player, player.getItemInHand(event.getHand()))) {
            player.displayClientMessage(MiracleCandy.cooldownMessage(), true);
        }
    }

    private static boolean onCooldown(Player player, ItemStack stack) {
        return MiracleCandy.isSweet(stack) && MiracleCandy.hasSweetTooth(player)
                && player.getCooldowns().isOnCooldown(stack.getItem());
    }
}
