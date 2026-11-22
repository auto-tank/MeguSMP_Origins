package com.drigohhh.drismp.item.weaponmaster;

import com.drigohhh.drismp.weaponmaster.Arsenal;
import com.drigohhh.drismp.weaponmaster.BladeDomain;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.Level;

import java.util.List;

// Uma das cinco armas do Non-ending Arsenal (Weapon Master). Só existe na mão de quem a sacou do Blade Domain: em
// qualquer outro lugar (outro espaço do inventário, outra mão, o chão, outro jogador) ela some e volta para o Domain
// (BladeDomain). Não quebra e não pode ser largada.
public class ArsenalWeaponItem extends Item {
    private final Arsenal weapon;

    public ArsenalWeaponItem(Arsenal weapon, Item.Properties properties) {
        super(properties.stacksTo(1).fireResistant().attributes(attributes(weapon)));
        this.weapon = weapon;
    }

    public Arsenal weapon() {
        return weapon;
    }

    // O dano e a velocidade de ataque da arma (os de um jogador são 1 e 4, por isso as contas)
    private static ItemAttributeModifiers attributes(Arsenal weapon) {
        return ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_ID, weapon.damage - 1.0,
                        AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_ID, weapon.attackSpeed - 4.0,
                        AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .build();
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!level.isClientSide && entity instanceof ServerPlayer player && !BladeDomain.isDrawnHere(player, weapon, stack, selected)) {
            stack.setCount(0);
        }
    }

    // Caída no chão (não arremessada) ela nunca fica: o Domain já a tem de volta
    @Override
    public boolean onEntityItemUpdate(ItemStack stack, ItemEntity entity) {
        if (!entity.level().isClientSide) {
            entity.discard();
        }
        return true;
    }

    @Override
    public boolean onDroppedByPlayer(ItemStack item, Player player) {
        return false;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.drismp." + weapon.id + ".desc").withStyle(ChatFormatting.GRAY));
    }
}
