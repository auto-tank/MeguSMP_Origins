package com.drigohhh.megusmporigins.elderdragon;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.level.block.EnchantingTableBlock;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

// Ancient Knowledge: pelo ego do Dragão Ancestral, o Chooser não usa a mesa de encantamentos (a dos mods que estendem a
// do vanilla também). O bônus de dano por nível fica na própria lança (IgnidracoItem.damageBonus).
// Clicar na mesa não abre o menu, mas ainda dá para pôr blocos nela; se o menu abrir por outro caminho, ele é fechado.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class AncientKnowledge {
    private static final Component REFUSAL = Component.literal("O orgulho do Dragão Ancestral não aceita a mesa de encantamentos")
            .withStyle(ChatFormatting.DARK_RED);

    private AncientKnowledge() {}

    // Nos dois lados (o atributo é sincronizado), para o cliente nem tentar abrir
    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        Player player = event.getEntity();
        if (!Ignidraco.isChooser(player) || !(event.getLevel().getBlockState(event.getPos()).getBlock() instanceof EnchantingTableBlock)) {
            return;
        }
        event.setUseBlock(TriState.FALSE);
        if (player instanceof ServerPlayer && event.getHand() == InteractionHand.MAIN_HAND && !player.isSecondaryUseActive()) {
            player.displayClientMessage(REFUSAL, true);
        }
    }

    @SubscribeEvent
    public static void onContainerOpen(PlayerContainerEvent.Open event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getContainer() instanceof EnchantmentMenu
                && Ignidraco.isChooser(player)) {
            player.closeContainer();
            player.displayClientMessage(REFUSAL, true);
        }
    }
}
