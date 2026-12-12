package com.drigohhh.drismp.item.oraculo;

import com.drigohhh.drismp.oraculo.CaduceusWeapon;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

// O Caduceus moldado em rapieira: rápida, e também é uma espada (corta teias, golpe de varredura)
public class CaduceusRapierItem extends SwordItem implements CaduceusPiece {
    public CaduceusRapierItem(Item.Properties properties) {
        super(Tiers.NETHERITE, CaduceusPiece.properties(properties).attributes(CaduceusWeapon.RAPIER.attributes()));
    }

    @Override
    public CaduceusWeapon weapon() {
        return CaduceusWeapon.RAPIER;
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
