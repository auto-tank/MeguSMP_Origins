package com.drigohhh.megusmporigins.item.oraculo;

import com.drigohhh.megusmporigins.oraculo.CaduceusWeapon;
import com.drigohhh.megusmporigins.util.WeaponUpgrades;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.ItemAbility;

import java.util.List;

// O Caduceus moldado em foice: lenta e pesada, com golpe de varredura, e também é uma enxada de netherite (ara a terra,
// colhe folhas e plantações rápido)
public class CaduceusScytheItem extends HoeItem implements CaduceusPiece {
    public CaduceusScytheItem(Item.Properties properties) {
        super(Tiers.NETHERITE, CaduceusPiece.properties(properties).attributes(CaduceusWeapon.SCYTHE.attributes()));
    }

    @Override
    public CaduceusWeapon weapon() {
        return CaduceusWeapon.SCYTHE;
    }

    // As da enxada e a varredura da espada
    @Override
    public boolean canPerformAction(ItemStack stack, ItemAbility itemAbility) {
        return ItemAbilities.DEFAULT_HOE_ACTIONS.contains(itemAbility) || itemAbility == ItemAbilities.SWORD_SWEEP;
    }

    @Override
    public Component getName(ItemStack stack) {
        return CaduceusPiece.name(super.getName(stack));
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        CaduceusPiece.tooltip(getDescriptionId(), tooltip);
    }

    // Os encantamentos de espada e os de enxada, só por livro na bigorna (a pedra de amolar os tira)
    @Override
    public boolean supportsEnchantment(ItemStack stack, Holder<Enchantment> enchantment) {
        return WeaponUpgrades.supportsEnchantment(stack, enchantment, Items.NETHERITE_SWORD, Items.NETHERITE_HOE);
    }

    // A mesa de encantamentos não a aceita
    @Override
    public boolean isPrimaryItemFor(ItemStack stack, Holder<Enchantment> enchantment) {
        return false;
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
