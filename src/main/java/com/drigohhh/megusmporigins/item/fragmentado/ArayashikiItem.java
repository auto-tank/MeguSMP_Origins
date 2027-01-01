package com.drigohhh.megusmporigins.item.fragmentado;

import com.drigohhh.megusmporigins.fragmentado.Arayashiki;
import com.drigohhh.megusmporigins.fragmentado.ErasingSlash;
import com.drigohhh.megusmporigins.registry.fragmentado.FragmentadoRegistry;
import com.drigohhh.megusmporigins.util.WeaponUpgrades;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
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
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.Unbreakable;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.ItemAbility;

import java.util.List;

// Arayashiki, a lâmina do Fragmentado Evoluído: "uma espada que nunca deveria ser desembainhada". Modelo 3D próprio (a
// katana na bainha branca com as amarrações vermelhas e os kanji roxos; só a lâmina quando desembainhada; e a bainha
// vazia para a cintura), curva e longa como nas artes dela: quase do tamanho do jogador. Não quebra.
// - Selada (na bainha afiada): 9 de dano, velocidade 1,6 e bloqueia como um escudo (segurar o clique direito).
// - Desembainhada (componente megusmp_origins:arayashiki_unsheathed na pilha; ver Arayashiki): 12 de dano, velocidade
//   2,0, sem bloqueio; o clique direito solta o Erasing me Erasing you (ErasingSlash).
// Como a Yamato, só existe como item na mão do dono, no espaço da hotbar em que foi sacada: em qualquer outro lugar ela
// some e volta para o espaço exclusivo (ver Arayashiki). Não pode ser largada, ir para baú, mochila ou bundle, nem ser
// pega com o mouse (só com uma bigorna ou pedra de amolar aberta, onde recebe ou perde os encantamentos de espada).
public class ArayashikiItem extends Item {
    public static final double SEALED_DAMAGE = 9.0;
    public static final double SEALED_SPEED = 1.6;
    public static final double UNSHEATHED_DAMAGE = 12.0;
    public static final double UNSHEATHED_SPEED = 2.0;

    public ArayashikiItem(Properties properties) {
        super(properties.stacksTo(1)
                .component(DataComponents.UNBREAKABLE, new Unbreakable(false))
                .component(DataComponents.TOOL, SwordItem.createToolProperties())
                .attributes(attributes(false)));
    }

    // Dano e velocidade de ataque na mão principal (os de um jogador sem nada são 1 de dano e 4 de velocidade)
    public static ItemAttributeModifiers attributes(boolean unsheathed) {
        double damage = unsheathed ? UNSHEATHED_DAMAGE : SEALED_DAMAGE;
        double speed = unsheathed ? UNSHEATHED_SPEED : SEALED_SPEED;
        return ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_ID, damage - 1.0,
                        AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_ID, speed - 4.0,
                        AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .build();
    }

    public static boolean isUnsheathed(ItemStack stack) {
        return stack.getOrDefault(FragmentadoRegistry.UNSHEATHED_BLADE.get(), false);
    }

    @Override
    public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) {
        return !player.isCreative();
    }

    // O golpe em área de uma espada; selada, também o bloqueio de um escudo
    @Override
    public boolean canPerformAction(ItemStack stack, ItemAbility itemAbility) {
        return itemAbility == ItemAbilities.SWORD_SWEEP
                || (itemAbility == ItemAbilities.SHIELD_BLOCK && !isUnsheathed(stack));
    }

    // ===== Selada: bloqueia; desembainhada: o Erasing =====

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return isUnsheathed(stack) ? UseAnim.NONE : UseAnim.BLOCK;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return isUnsheathed(stack) ? 0 : 72000;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResultHolder.pass(stack);
        }
        if (isUnsheathed(stack)) {
            if (player instanceof ServerPlayer serverPlayer) {
                ErasingSlash.use(serverPlayer);
            }
            return InteractionResultHolder.success(stack);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    // ===== Só na mão do dono =====

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!level.isClientSide && entity instanceof ServerPlayer player && !Arayashiki.isValidHere(player, stack, slot)) {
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
            Arayashiki.resyncSelected(serverPlayer);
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
        return !Arayashiki.canMoveWithMouse(player);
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

    // Mudar de selada para desembainhada não refaz a animação de sacar
    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || !newStack.is(this);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.megusmp_origins.arayashiki.desc").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(isUnsheathed(stack) ? "item.megusmp_origins.arayashiki.unsheathed"
                : "item.megusmp_origins.arayashiki.sealed").withStyle(ChatFormatting.DARK_AQUA));
    }
}
