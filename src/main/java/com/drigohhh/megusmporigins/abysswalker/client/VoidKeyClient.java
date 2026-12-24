package com.drigohhh.megusmporigins.abysswalker.client;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.abysswalker.VoidKeyCrafting;
import com.drigohhh.megusmporigins.registry.abysswalker.AbysswalkerRegistry;
import com.drigohhh.megusmporigins.util.SafeSlots;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

// Lado do cliente da trava da Void Key (VoidKeyCrafting): a mesa vanilla manda o resultado do crafting para a tela na
// hora, antes de o servidor apagá-lo no tick seguinte. Para quem não é Abysswalker (a marca é sincronizada com o próprio
// jogador), a chave é tirada do espaço de resultado antes de cada quadro ser desenhado, então nunca chega a aparecer.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID, value = Dist.CLIENT)
public final class VoidKeyClient {
    private VoidKeyClient() {}

    @SubscribeEvent
    public static void onScreenRender(ScreenEvent.Render.Pre event) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (!(event.getScreen() instanceof AbstractContainerScreen<?> screen) || me == null
                || VoidKeyCrafting.isAbysswalker(me)) {
            return;
        }
        for (Slot slot : screen.getMenu().slots) {
            if ((slot instanceof ResultSlot || slot.container instanceof ResultContainer)
                    && SafeSlots.item(slot).is(AbysswalkerRegistry.VOID_KEY.get())) {
                slot.set(ItemStack.EMPTY);
            }
        }
    }
}
