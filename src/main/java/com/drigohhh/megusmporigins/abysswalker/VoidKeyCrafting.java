package com.drigohhh.megusmporigins.abysswalker;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.abysswalker.AbysswalkerRegistry;
import com.drigohhh.megusmporigins.util.SafeSlots;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

// Trava do craft da Void Key. A receita (data/megusmp_origins/recipe/void_key.json) é vanilla comum; a exclusividade fica aqui.
// Não dá para usar a receita travada do NeoOrigins (neoorigins:origin_gated_crafting): ela precisa saber quem está
// craftando, e o Polymorph substitui a busca de receitas da mesa, então ela nunca combinava para ninguém.
// Aqui, para qualquer menu (mesa vanilla, crafting do inventário ou mesas de outros mods):
// - se quem não é Abysswalker tiver a Void Key no espaço de resultado de um crafting, o resultado é apagado;
// - se mesmo assim ele conseguir pegar antes (dois cliques no mesmo tick), a chave craftada some.
// Quem não é Abysswalker continua podendo receber a chave de outro jogador e usá-la normalmente.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class VoidKeyCrafting {
    private VoidKeyCrafting() {}

    public static boolean isAbysswalker(Player player) {
        return player.getAttributeValue(AbysswalkerRegistry.ABYSSWALKER) > 0;
    }

    public static boolean isEvolved(Player player) {
        return player.getAttributeValue(AbysswalkerRegistry.ABYSSWALKER_EVOLVED) > 0;
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || isAbysswalker(player)) {
            return;
        }
        AbstractContainerMenu menu = player.containerMenu;
        boolean cleared = false;
        for (Slot slot : menu.slots) {
            if ((slot instanceof ResultSlot || slot.container instanceof ResultContainer)
                    && SafeSlots.item(slot).is(AbysswalkerRegistry.VOID_KEY.get())) {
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
        if (event.getEntity() instanceof ServerPlayer player && !isAbysswalker(player)
                && event.getCrafting().is(AbysswalkerRegistry.VOID_KEY.get())) {
            event.getCrafting().setCount(0);
        }
    }
}
