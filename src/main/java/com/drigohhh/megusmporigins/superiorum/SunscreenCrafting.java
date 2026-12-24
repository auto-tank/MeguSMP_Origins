package com.drigohhh.megusmporigins.superiorum;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.superiorum.SuperiorUmRegistry;
import com.drigohhh.megusmporigins.util.SafeSlots;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

// Trava do craft do Protetor Solar, no mesmo esquema da Void Key (abysswalker/VoidKeyCrafting). A receita
// (data/megusmp_origins/recipe/sunscreen.json) é vanilla comum; a exclusividade fica aqui, para qualquer menu (mesa
// vanilla, crafting do inventário ou mesas de outros mods):
// - se quem não é Superior Um tiver o Protetor Solar no espaço de resultado de um crafting, o resultado é apagado;
// - se mesmo assim ele conseguir pegar antes (dois cliques no mesmo tick), o que foi craftado some.
// Quem não é Superior Um continua podendo receber o Protetor Solar de outro jogador e bebê-lo.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class SunscreenCrafting {
    private SunscreenCrafting() {}

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || SuperiorUm.isSuperiorUm(player)) {
            return;
        }
        AbstractContainerMenu menu = player.containerMenu;
        boolean cleared = false;
        for (Slot slot : menu.slots) {
            if ((slot instanceof ResultSlot || slot.container instanceof ResultContainer)
                    && SafeSlots.item(slot).is(SuperiorUmRegistry.SUNSCREEN.get())) {
                slot.set(ItemStack.EMPTY);
                cleared = true;
            }
        }
        if (cleared) {
            menu.broadcastChanges();
        }
    }

    @SubscribeEvent
    public static void onCrafted(PlayerEvent.ItemCraftedEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !SuperiorUm.isSuperiorUm(player)
                && event.getCrafting().is(SuperiorUmRegistry.SUNSCREEN.get())) {
            event.getCrafting().setCount(0);
        }
    }
}
