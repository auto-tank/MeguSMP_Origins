package com.drigohhh.drismp.item.oraculo;

import com.drigohhh.drismp.oraculo.CaduceusWeapon;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

// O Caduceus moldado em escudo: bloqueia como o escudo vanilla (em qualquer mão) e também bate. Desenhado com o modelo
// do escudo vanilla (CaduceusClient)
public class CaduceusShieldItem extends ShieldItem implements CaduceusPiece {
    public CaduceusShieldItem(Item.Properties properties) {
        super(CaduceusPiece.properties(properties).attributes(CaduceusWeapon.SHIELD.attributes()));
    }

    @Override
    public CaduceusWeapon weapon() {
        return CaduceusWeapon.SHIELD;
    }

    @Override
    public Component getName(ItemStack stack) {
        return CaduceusPiece.name(super.getName(stack));
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        CaduceusPiece.tooltip(getDescriptionId(), tooltip);
    }

    @Override
    public boolean isValidRepairItem(ItemStack toRepair, ItemStack repair) {
        return false;
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        CaduceusPiece.inventoryTick(stack, level, entity);
    }

    @Override
    public boolean onEntityItemUpdate(ItemStack stack, ItemEntity entity) {
        return CaduceusPiece.onEntityItemUpdate(entity);
    }

    @Override
    public boolean onDroppedByPlayer(ItemStack item, Player player) {
        return false;
    }
}
