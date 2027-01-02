package com.drigohhh.megusmporigins.item.monarca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.monarca.Mimicry;
import com.drigohhh.megusmporigins.util.WeaponUpgrades;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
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
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.Unbreakable;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.ItemAbility;

import java.util.List;

// Mimicry, a espada do Spectral Mist do Monarca Evoluído: a lâmina viva, preta com o azul da armadura, com os dois
// olhos, as três pontas de osso nas costas e o fio cinza serrilhado, quase do tamanho do jogador (modelo 3D próprio,
// models/item/mimicry.json, nos moldes das imagens que o jogador mandou). 11 de dano, velocidade 1,4, 1 bloco a mais de
// alcance e o golpe em área de uma espada. Não quebra.
// Só existe como item na mão do dono, na forma e no espaço da hotbar em que foi sacada: em qualquer outro lugar ela some
// (ver Mimicry). Não pode ser largada, ir para baú, mochila ou bundle, nem ser pega com o mouse (só com uma bigorna ou
// pedra de amolar aberta, onde recebe ou perde os encantamentos de espada).
public class MimicryItem extends Item {
    private static final double DAMAGE = 11.0;
    private static final double ATTACK_SPEED = 1.4;
    private static final double REACH_BONUS = 1.0;
    private static final ResourceLocation REACH_ID = MeguSMPOrigins.id("mimicry_reach");

    public MimicryItem(Properties properties) {
        super(properties.stacksTo(1)
                .component(DataComponents.UNBREAKABLE, new Unbreakable(false))
                .component(DataComponents.TOOL, SwordItem.createToolProperties())
                // Os de um jogador sem nada são 1 de dano e 4 de velocidade
                .attributes(ItemAttributeModifiers.builder()
                        .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_ID, DAMAGE - 1.0,
                                AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                        .add(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_ID, ATTACK_SPEED - 4.0,
                                AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                        .add(Attributes.ENTITY_INTERACTION_RANGE, new AttributeModifier(REACH_ID, REACH_BONUS,
                                AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                        .build()));
    }

    @Override
    public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) {
        return !player.isCreative();
    }

    @Override
    public boolean canPerformAction(ItemStack stack, ItemAbility itemAbility) {
        return itemAbility == ItemAbilities.SWORD_SWEEP;
    }

    // ===== Só na mão do dono =====

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!level.isClientSide && entity instanceof ServerPlayer player && !Mimicry.isValidHere(player, stack, slot)) {
            stack.setCount(0);
        }
    }

    // Caída no chão ela nunca fica: o espaço exclusivo já a tem de volta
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
            Mimicry.resyncSelected(serverPlayer);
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
        return !Mimicry.canMoveWithMouse(player);
    }

    // ===== Encantamentos: os de espada, só por livro na bigorna (a pedra de amolar os tira) =====

    @Override
    public boolean supportsEnchantment(ItemStack stack, Holder<Enchantment> enchantment) {
        return WeaponUpgrades.supportsEnchantment(stack, enchantment, Items.NETHERITE_SWORD);
    }

    @Override
    public boolean isPrimaryItemFor(ItemStack stack, Holder<Enchantment> enchantment) {
        return false;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.megusmp_origins.mimicry.desc").withStyle(ChatFormatting.GRAY));
    }
}
