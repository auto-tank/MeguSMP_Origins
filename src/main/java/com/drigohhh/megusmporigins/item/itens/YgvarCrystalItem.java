package com.drigohhh.megusmporigins.item.itens;

import com.drigohhh.megusmporigins.corrompido.Corrupted;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

import java.util.List;

// Cristal de Ygvar: item exclusivo, só pelo criativo ou /give. Só os Corrompidos comem (ver Corrupted): para os outros,
// o clique com ele na mão não faz nada, como antes
public class YgvarCrystalItem extends Item {
    private static final int EAT_TICKS = 32;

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

    // Nos dois lados (o atributo é sincronizado): o cliente decide sozinho se anima, como o servidor
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!Corrupted.isCorrupted(player)) {
            return InteractionResultHolder.pass(stack);
        }
        if (!Corrupted.canStartEating(player)) {
            return InteractionResultHolder.fail(stack);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.EAT;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return EAT_TICKS;
    }

    @Override
    public SoundEvent getEatingSound() {
        return SoundEvents.AMETHYST_BLOCK_RESONATE;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (entity instanceof ServerPlayer player && Corrupted.isCorrupted(player)) {
            Corrupted.eat(player);
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
        }
        return stack;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.megusmp_origins.ygvar_crystal.desc")
                .withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC));
    }
}
