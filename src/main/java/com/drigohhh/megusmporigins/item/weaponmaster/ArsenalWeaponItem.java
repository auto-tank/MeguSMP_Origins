package com.drigohhh.megusmporigins.item.weaponmaster;

import com.drigohhh.megusmporigins.util.WeaponUpgrades;
import com.drigohhh.megusmporigins.weaponmaster.Arsenal;
import com.drigohhh.megusmporigins.weaponmaster.BladeDomain;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.ItemAbility;

import java.util.List;

// Uma das cinco armas do Non-ending Arsenal (Weapon Master). Só existe na mão de quem a sacou do Blade Domain: em
// qualquer outro lugar (outro espaço do inventário, outra mão, o chão, outro jogador) ela some e volta para o Domain
// (BladeDomain). Corta teia e tem o golpe em área de uma espada (sem o efeito da arma em quem está em volta, ver Sweep). Não quebra e não pode ser largada. Recebe os encantamentos de espada por livro na bigorna, e a pedra de
// amolar os tira: só com um desses menus abertos ela pode sair da mão.
public class ArsenalWeaponItem extends Item {
    private final Arsenal weapon;

    public ArsenalWeaponItem(Arsenal weapon, Item.Properties properties) {
        super(properties.stacksTo(1).fireResistant()
                .component(DataComponents.TOOL, SwordItem.createToolProperties())
                .attributes(attributes(weapon)));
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

    // Em bloco também é uma espada: não quebra nada no criativo (a teia e as plantas vêm do componente TOOL)
    @Override
    public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) {
        return !player.isCreative();
    }

    // O golpe em área de uma espada
    @Override
    public boolean canPerformAction(ItemStack stack, ItemAbility itemAbility) {
        return itemAbility == ItemAbilities.SWORD_SWEEP;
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

    // ===== Encantamentos: os de espada, só por livro na bigorna =====

    @Override
    public boolean supportsEnchantment(ItemStack stack, Holder<Enchantment> enchantment) {
        return WeaponUpgrades.supportsEnchantment(stack, enchantment, Items.NETHERITE_SWORD);
    }

    // A mesa de encantamentos não aceita as armas
    @Override
    public boolean isPrimaryItemFor(ItemStack stack, Holder<Enchantment> enchantment) {
        return false;
    }

    // Sem o brilho de encantamento, mesmo encantadas (os encantamentos continuam valendo). O componente
    // enchantment_glint_override ainda manda: o menu do Blade Domain o usa para marcar a arma que está na mão
    @Override
    public boolean isFoil(ItemStack stack) {
        return false;
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.megusmp_origins." + weapon.id + ".desc").withStyle(ChatFormatting.GRAY));
    }
}
