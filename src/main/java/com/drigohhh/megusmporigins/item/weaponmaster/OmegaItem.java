package com.drigohhh.megusmporigins.item.weaponmaster;

import com.drigohhh.megusmporigins.util.WeaponStash;
import com.drigohhh.megusmporigins.weaponmaster.Omega;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.Unbreakable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.ItemAbility;

import java.util.List;

// Ômega, a maça do ódio: os cacos das cinco armas do Arsenal numa só, na forma do Magnum Opus: Rendezvous (Weapon Master
// Evoluído). 15 de dano, a recarga de ataque da maça do vanilla e o golpe em área de uma espada; o que ela faz ao acertar
// está em Omega. Não é uma MaceItem: o golpe não cresce com a queda.
// Só existe no espaço da hotbar em que surgiu, enquanto a forma durar: em qualquer outro lugar ela some (Omega.keep a põe
// de volta). Não quebra, não pode ser largada, ir para baú, mochila ou bundle, nem ser pega com o mouse.
public class OmegaItem extends Item {
    private static final double DAMAGE = 15.0;
    // O mesmo número da maça (MaceItem.createAttributes): 0,6 golpe por segundo
    private static final double VANILLA_MACE_SPEED = -3.4F;

    public OmegaItem(Properties properties) {
        super(properties.stacksTo(1).fireResistant()
                .component(DataComponents.UNBREAKABLE, new Unbreakable(false))
                .component(DataComponents.TOOL, SwordItem.createToolProperties())
                // O dano de um jogador sem nada é 1, por isso a conta
                .attributes(ItemAttributeModifiers.builder()
                        .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_ID, DAMAGE - 1.0,
                                AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                        .add(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_ID, VANILLA_MACE_SPEED,
                                AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                        .build()));
    }

    @Override
    public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) {
        return !player.isCreative();
    }

    // O golpe em área de uma espada
    @Override
    public boolean canPerformAction(ItemStack stack, ItemAbility itemAbility) {
        return itemAbility == ItemAbilities.SWORD_SWEEP;
    }

    // ===== Só no espaço dela =====

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!level.isClientSide && entity instanceof ServerPlayer player && !Omega.isValidHere(player, stack, slot)) {
            stack.setCount(0);
        }
    }

    @Override
    public boolean onEntityItemUpdate(ItemStack stack, ItemEntity entity) {
        if (!entity.level().isClientSide) {
            entity.discard();
        }
        return true;
    }

    // O Q não a solta. O cliente já a tirou da mão por conta própria: o espaço é reenviado para ela voltar a aparecer
    @Override
    public boolean onDroppedByPlayer(ItemStack item, Player player) {
        if (player instanceof ServerPlayer serverPlayer) {
            WeaponStash.resyncSelected(serverPlayer);
        }
        return false;
    }

    @Override
    public boolean canFitInsideContainerItems() {
        return false;
    }

    @Override
    public boolean overrideOtherStackedOnMe(ItemStack stack, ItemStack other, Slot slot, ClickAction action, Player player,
                                            SlotAccess access) {
        return true;
    }

    // Dura um minuto: não recebe encantamentos
    @Override
    public boolean isEnchantable(ItemStack stack) {
        return false;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.megusmp_origins.omega.desc").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.megusmp_origins.omega.desc_self").withStyle(ChatFormatting.GRAY));
    }
}
