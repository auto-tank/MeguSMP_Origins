package com.drigohhh.megusmporigins.item.itens;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

// Cristal de Ygvar: item exclusivo, só pelo criativo ou /give
public class YgvarCrystalItem extends Item {

    public YgvarCrystalItem(Properties properties) {
        super(properties);
    }

    // Caído no chão, resiste a explosões (o fogo já é coberto por fireResistant nas propriedades)
    @Override
    public boolean canBeHurtBy(ItemStack stack, DamageSource source) {
        return !source.is(DamageTypeTags.IS_EXPLOSION) && super.canBeHurtBy(stack, source);
    }

    // Só pode ficar no inventário do jogador (ygvar/YgvarRestriction): shulker, bundle e vários mods recusam pela regra
    @Override
    public boolean canFitInsideContainerItems() {
        return false;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.megusmp_origins.ygvar_crystal.desc")
                .withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC));
    }
}
