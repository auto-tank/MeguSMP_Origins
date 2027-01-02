package com.drigohhh.megusmporigins.item.superiorum;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.registry.darkslayer.DarkSlayerRegistry;
import com.drigohhh.megusmporigins.superiorum.EnvySword;
import com.drigohhh.megusmporigins.util.WeaponUpgrades;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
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
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.Unbreakable;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.ItemAbility;

import java.util.List;

// Espada da Inveja, a katana do Superior Um. Desembainhada, ela fica na mão direita, no espaço da hotbar em que foi sacada,
// e bate como uma espada: 12 de dano (6 corações), velocidade 1,6, golpe em área e +2 blocos de alcance (criaturas e
// blocos). Todo golpe cega o alvo por 1s. Não quebra. Recebe os encantamentos de espada só por livro na bigorna (como a
// Yamato, ver EnvySword).
// De dia é a katana vermelha de olhos amarelos; à noite ganha as duas lâminas enormes cheias de olhos (só o modelo muda,
// ver EnvySwordClient).
// Só existe como item nesse espaço: em qualquer outro lugar ela some e volta para a bainha, no espaço exclusivo. Não pode
// ser largada, ir para baú, mochila ou bundle, nem ser pega com o mouse (só com uma bigorna ou pedra de amolar aberta).
public class EnvySwordItem extends Item {
    public static final double BASE_DAMAGE = 12.0;
    public static final double ATTACK_SPEED = 1.6;
    public static final double EXTRA_REACH = 2.0;
    private static final int BLIND_TICKS = 20;
    private static final ResourceLocation ENTITY_REACH_ID =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "envy_sword_entity_reach");
    private static final ResourceLocation BLOCK_REACH_ID =
            ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "envy_sword_block_reach");

    public EnvySwordItem(Properties properties) {
        super(properties.stacksTo(1)
                .component(DataComponents.UNBREAKABLE, new Unbreakable(false))
                .component(DataComponents.TOOL, SwordItem.createToolProperties())
                .attributes(attributes()));
    }

    // Dano, velocidade de ataque e alcance na mão principal (os de um jogador sem nada são 1 de dano e 4 de velocidade)
    public static ItemAttributeModifiers attributes() {
        return ItemAttributeModifiers.builder()
                .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(BASE_ATTACK_DAMAGE_ID, BASE_DAMAGE - 1.0,
                        AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ATTACK_SPEED, new AttributeModifier(BASE_ATTACK_SPEED_ID, ATTACK_SPEED - 4.0,
                        AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.ENTITY_INTERACTION_RANGE, new AttributeModifier(ENTITY_REACH_ID, EXTRA_REACH,
                        AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .add(Attributes.BLOCK_INTERACTION_RANGE, new AttributeModifier(BLOCK_REACH_ID, EXTRA_REACH,
                        AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                .build();
    }

    public static boolean isSheathed(ItemStack stack) {
        return stack.getOrDefault(DarkSlayerRegistry.SHEATHED.get(), false);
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

    // Os olhos da lâmina: quem é cortado fica cego por um instante
    @Override
    public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
        if (!target.level().isClientSide) {
            blind(target, attacker);
        }
        return true;
    }

    // Também no Ouroboros feito com ela
    public static void blind(LivingEntity target, LivingEntity attacker) {
        target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, BLIND_TICKS, 0, false, true, true), attacker);
    }

    // ===== Só na mão do dono =====

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!level.isClientSide && entity instanceof ServerPlayer player && !EnvySword.isValidHere(player, stack, slot)) {
            stack.setCount(0);
        }
    }

    // Caída no chão ela nunca fica: a bainha já a tem de volta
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
            EnvySword.resyncSelected(serverPlayer);
        }
        return false;
    }

    // Nada de bundle nem caixa de shulker
    @Override
    public boolean canFitInsideContainerItems() {
        return false;
    }

    // Clicar nela com o mouse não a pega (nem com outro item no cursor): só com uma bigorna ou pedra de amolar aberta
    @Override
    public boolean overrideOtherStackedOnMe(ItemStack stack, ItemStack other, Slot slot, ClickAction action, Player player,
                                            SlotAccess access) {
        return !EnvySword.canMoveWithMouse(player);
    }

    // ===== Encantamentos: os de espada, só por livro na bigorna (a pedra de amolar os tira) =====

    @Override
    public boolean supportsEnchantment(ItemStack stack, Holder<Enchantment> enchantment) {
        return WeaponUpgrades.supportsEnchantment(stack, enchantment, Items.NETHERITE_SWORD);
    }

    // A mesa de encantamentos não a aceita
    @Override
    public boolean isPrimaryItemFor(ItemStack stack, Holder<Enchantment> enchantment) {
        return false;
    }

    // O clique direito não faz nada com ela
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return InteractionResultHolder.pass(player.getItemInHand(hand));
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || !newStack.is(this);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.megusmp_origins.envy_sword.desc").withStyle(ChatFormatting.DARK_RED));
        tooltip.add(Component.translatable("item.megusmp_origins.envy_sword.blind").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable(isSheathed(stack) ? "item.megusmp_origins.envy_sword.draw"
                : "item.megusmp_origins.envy_sword.drawn").withStyle(ChatFormatting.GRAY));
    }
}
