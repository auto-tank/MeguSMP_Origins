package com.drigohhh.drismp.item.elderdragon;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.elderdragon.Ignidraco;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.Unbreakable;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;

import java.util.List;

// Ignidraco, a lança do Chooser of the Elder Dragon. Funciona como uma espada (golpe em área, teia, encantamentos de
// espada pela bigorna), com o alcance de uma lança e o dano crescendo com o nível (Ancient Knowledge). Segurar o clique
// direito e soltar a arremessa (como o tridente). Não quebra.
// Só existe na mão do dono, sacada do espaço exclusivo (Ignidraco): em qualquer outro lugar (outro espaço, a outra mão,
// o chão, outro jogador) ela some e volta para o espaço dela. Não pode ser largada, ir para baú, mochila ou bundle, nem
// ser pega com o mouse (só com uma bigorna aberta, para receber livros).
public class IgnidracoItem extends SwordItem {
    public static final double BASE_DAMAGE = 5.0;
    public static final double ATTACK_SPEED = 1.6;
    // O alcance da lança do vanilla (4,5 blocos, 1,5 a mais que o normal)
    public static final double REACH_BONUS = 1.5;
    public static final int LEVELS_PER_BONUS = 10;
    // Tempo segurando o clique direito para o arremesso sair (o mesmo do tridente)
    public static final int CHARGE_TICKS = 10;
    private static final ResourceLocation REACH_ID = ResourceLocation.fromNamespaceAndPath(DriSMP.MODID, "ignidraco_reach");

    public IgnidracoItem(Properties properties) {
        super(Tiers.NETHERITE, properties.stacksTo(1)
                .component(DataComponents.UNBREAKABLE, new Unbreakable(false))
                .attributes(attributes(0)));
    }

    // Ancient Knowledge: +1 de dano a cada 10 níveis
    public static int damageBonus(int experienceLevel) {
        return Math.max(0, experienceLevel) / LEVELS_PER_BONUS;
    }

    // Dano, velocidade e alcance na mão principal (os de um jogador sem nada são 1 de dano e 4 de velocidade)
    public static ItemAttributeModifiers attributes(int bonus) {
        return ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_ID, BASE_DAMAGE + bonus - 1.0,
                        AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_ID, ATTACK_SPEED - 4.0,
                        AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ENTITY_INTERACTION_RANGE, new AttributeModifier(REACH_ID, REACH_BONUS,
                        AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .build();
    }

    // ===== Só na mão do dono =====

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!level.isClientSide && entity instanceof ServerPlayer player && !Ignidraco.isValidHere(player, stack, slot)) {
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
            Ignidraco.resyncSelected(serverPlayer);
        }
        return false;
    }

    // Nada de bundle nem caixa de shulker
    @Override
    public boolean canFitInsideContainerItems() {
        return false;
    }

    // Clicar nela com o mouse não a pega (nem com outro item no cursor): só com uma bigorna aberta
    @Override
    public boolean overrideOtherStackedOnMe(ItemStack stack, ItemStack other, Slot slot, ClickAction action, Player player,
                                            SlotAccess access) {
        return !Ignidraco.canMoveWithMouse(player);
    }

    // ===== Arremesso =====

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.SPEAR;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return 72000;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResultHolder.fail(stack);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity entity, int timeLeft) {
        if (entity instanceof ServerPlayer player && getUseDuration(stack, entity) - timeLeft >= CHARGE_TICKS) {
            Ignidraco.throwSpear(player);
        }
    }

    // Trocar o dano pelo nível (ou os encantamentos) não refaz a animação de sacar
    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || !newStack.is(this);
    }

    // ===== Encantamentos: os de espada, só por livro na bigorna =====

    // Inquebrável: Inquebrável e Remendo não fazem nada nela, e maldições ficam de fora
    @Override
    public boolean supportsEnchantment(ItemStack stack, Holder<Enchantment> enchantment) {
        if (enchantment.is(EnchantmentTags.CURSE) || enchantment.is(Enchantments.UNBREAKING) || enchantment.is(Enchantments.MENDING)) {
            return false;
        }
        return enchantment.value().isSupportedItem(new ItemStack(Items.NETHERITE_SWORD));
    }

    // A mesa de encantamentos não aceita a lança (o dono nem pode usar a mesa: Ancient Knowledge)
    @Override
    public boolean isPrimaryItemFor(ItemStack stack, Holder<Enchantment> enchantment) {
        return false;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.drismp.ignidraco.desc").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.drismp.ignidraco.throw").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.drismp.ignidraco.fire").withStyle(ChatFormatting.GOLD));
    }
}
