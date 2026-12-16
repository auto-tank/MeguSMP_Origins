package com.drigohhh.megusmporigins.icarus;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.icarus.IcarusRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ElytraItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

// As asas de metal ocupam as costas da Réplica de Ícarus:
// - Sem capa: o servidor desliga a parte "Capa" do skin dela (o mesmo byte que a opção Partes do Skin manda), então
//   ninguém vê a capa, só as asas (client/MetalWingsLayer). Se ela mudar as opções, a capa é tirada de novo no tick
//   seguinte. Deixando de ser a Réplica, a capa volta (se estava ligada quando foi tirada).
// - Sem outra elytra: uma elytra no peito (vanilla ou de mod, se for um ElytraItem) volta na hora para o inventário,
//   ou cai no chão se não houver espaço.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class IcarusWings {
    private static final byte CAPE_MASK = (byte) PlayerModelPart.CAPE.getMask();

    // Quem estava com a capa ligada quando ela foi tirada (só no servidor), para devolver ao perder a origem
    private static final Set<UUID> CAPE_HIDDEN = new HashSet<>();

    private IcarusWings() {}

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        boolean replica = player.getAttributeValue(IcarusRegistry.METAL_WINGS) >= 1;
        byte parts = player.getEntityData().get(Player.DATA_PLAYER_MODE_CUSTOMISATION);
        if (replica) {
            if ((parts & CAPE_MASK) != 0) {
                CAPE_HIDDEN.add(player.getUUID());
                player.getEntityData().set(Player.DATA_PLAYER_MODE_CUSTOMISATION, (byte) (parts & ~CAPE_MASK));
            }
            rejectElytra(player);
        } else if (CAPE_HIDDEN.remove(player.getUUID())) {
            player.getEntityData().set(Player.DATA_PLAYER_MODE_CUSTOMISATION, (byte) (parts | CAPE_MASK));
        }
    }

    private static void rejectElytra(ServerPlayer player) {
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        if (!(chest.getItem() instanceof ElytraItem) && !chest.is(Items.ELYTRA)) {
            return;
        }
        player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        if (!player.getInventory().add(chest)) {
            player.drop(chest, false);
        }
        player.displayClientMessage(Component.literal("Suas asas de metal não deixam espaço para outra elytra")
                .withStyle(ChatFormatting.GOLD), true);
    }

    // Ao entrar o cliente manda as opções de novo (com a capa, se estiver ligada nelas)
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        CAPE_HIDDEN.remove(event.getEntity().getUUID());
    }
}
